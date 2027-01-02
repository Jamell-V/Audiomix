package com.music.bitchord.data

import android.content.Context
import android.content.SharedPreferences
import com.music.bitchord.data.model.isMatchMissing
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.sources.TrackMatcher
import com.music.bitchord.data.spotify.LocalPlaylistStore
import com.music.bitchord.data.spotify.SpotifyLibrary
import com.music.bitchord.data.spotify.SpotifyMirror
import com.music.bitchord.data.spotify.SpotifyTrack
import com.music.bitchord.ui.home.Loved
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.cancelAndJoin
import java.util.concurrent.atomic.AtomicInteger
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import com.music.bitchord.data.spotify.LocalPlaylist
import com.music.bitchord.data.model.isMatchPending
import com.music.bitchord.data.model.isUnresolvedSpotify
import com.music.bitchord.data.model.SPOTIFY_PENDING_PREFIX
import com.music.bitchord.data.model.SPOTIFY_MISSING_PREFIX
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.Lifecycle
import com.music.bitchord.data.spotify.SpotifyPlaylist
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Audiomix: Spotify kept in step by itself, after the manner of the Meld app.
 * Liked Songs, playlists and saved albums, both ways: what changes on Spotify
 * follows here, and what is liked, saved or made here follows there.
 */
object SpotifySync {
    private const val PREFS = "audiomix_spotify_sync"
    private const val AUTO = "auto"
    private const val ACCOUNT = "account"
    private const val MATCHES = "matches"
    private const val LIKED_SEEN = "liked_seen"
    private const val PENDING = "pending"
    private const val PLAYLIST_PREFIX = "spotify_"
    private const val LINKS = "links"
    private const val OPS = "ops"
    private const val ALBUMS = "albums"
    private const val BASELINE = "baseline"
    private const val SHOWS = "shows"
    private const val LIKED_HEAD = "liked_head"
    private const val LIBRARY_SEEN = "library_seen"
    /** How often the app looks for changes made on Spotify, and how often at every song of every playlist. */
    private const val QUICK_MS = 20_000L
    private const val FULL_MS = 10 * 60_000L
    /** Between the full looks, this many playlists are checked at each quick one, in turn. */
    private const val TURN = 4
    private const val REVS = "revisions"
    /** Albums and podcasts change rarely; they are looked at this often. */
    private const val EXTRAS_MS = 30_000L
    /**
     * Songs searched for at the same time. The app has 16 connections to YouTube Music
     * in all, playback's among them, so this stays well under that: a tapped song must
     * never wait behind the syncing.
     */
    private const val SEARCHES = 1
    /**
     * The least time between two of the sync's searches. Google blocks a network that
     * searches in bulk, which stops the music as well as the syncing.
     */
    private const val SEARCH_GAP_MS = 1_200L
    private const val RETRY_MS = 30_000L
    private const val MAX_RETRY_MS = 5 * 60_000L

    /** While the app is on screen the search is slower still, so that pages and songs have the network. */
    private const val ON_SCREEN_GAP_MS = 5_000L
    /** So many searches failing in a row is no connection. */
    private const val GIVE_UP = 12
    /** Spotify can be a few seconds behind its own changes; a list read in that time is not trusted. */
    private const val SETTLE_MS = 8_000L
    private const val AWAY_MS = 30_000L
    /** How long Spotify is left alone after it asks. */
    private const val BUSY_MS = 5 * 60_000L
    /** Track ids of the likes made lately in either app, newest first. */
    private const val FRESH_LIKES = "fresh_likes"
    /** How many of the newest Spotify likes are kept playable at the top of Liked Songs. */
    private const val NEWEST = 30
    private const val LIKES_MS = 5_000L
    private const val LIKES_AWAY_MS = 20_000L
    private const val LIKED_ORDER = "liked_order"

    private lateinit var prefs: SharedPreferences
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncing = Mutex()
    private val matching = Mutex()
    private val rating = Mutex()
    private lateinit var appContext: Context
    private val sending = Mutex()

    /** Spotify track id to the YouTube song it plays as. */
    private val matches = HashMap<String, Song>()
    /** The same, the other way round: YouTube video id to Spotify track id. */
    private val tracksByVideo = HashMap<String, String>()
    /** When each playlist was last written to from here. */
    private val pushedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val passing = Mutex()
    /** One look at the newest likes at a time. */
    private val liking = Mutex()
    /** Held while a playlist copy and its record are rewritten; never across a wait. */
    private val writing = Any()
    /** Likes just brought here, so that a list read a moment earlier does not take them out. */
    private val justLiked = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** The long search's last words, for Refresh to go back to. */
    @Volatile
    private var syncText: String? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var extrasAt = 0L

    /** Tracks YouTube had nothing sure for: asked again only when the app is next opened. */
    private val unfound: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    private val _status = MutableStateFlow<String?>(null)
    val status = _status.asStateFlow()

    /** How far through a sync worth showing, 0 to 1; null when there is none. */
    private val _progress = MutableStateFlow<Float?>(null)
    val progress = _progress.asStateFlow()

    /** True when songs are still waiting and nothing is looking for them. */
    private val _paused = MutableStateFlow(false)
    val paused = _paused.asStateFlow()

    private var app: Context? = null

    private var turn = 0

    private val pace = Mutex()
    private var searchedAt = 0L



    private fun isBlock(e: Throwable): Boolean {
        val text = e.message.orEmpty()
        return "youtube" in text && ("invalid: 403" in text || "invalid: 429" in text || "automated queries" in text)
    }

    /**
     * One search at a time, spaced out. A refusal never stops the sync: with [wait] it is asked
     * again after a little while, longer each time, and nothing is shown. Without it the refusal
     * is handed back at once, so that nothing else queues behind it.
     */
    private suspend fun <T> paced(wait: Boolean = false, search: suspend () -> Result<T>): T {
        var refused = 0
        while (true) {
            pace.withLock {
                val onScreen = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                val gap = if (onScreen) ON_SCREEN_GAP_MS else SEARCH_GAP_MS
                delay((searchedAt + gap - System.currentTimeMillis()).coerceIn(0L, gap))
                searchedAt = System.currentTimeMillis()
            }
            val answer = search()
            val failure = answer.exceptionOrNull() ?: return answer.getOrThrow()
            if (!wait || !isBlock(failure) || !signedIn || !_auto.value) throw failure
            refused++
            delay(minOf(RETRY_MS * refused, MAX_RETRY_MS))
        }
    }

    /** A failure in words for the listener: never the server's own page. */
    private fun why(e: Throwable): String {
        val text = e.message.orEmpty()
        return when {
            isBlock(e) -> "it will try again"
            "(401)" in text || "invalid: 401" in text -> "sign in to Spotify again"
            "(429)" in text || "invalid: 429" in text -> "Spotify asked the app to slow down (429)"
            e is java.io.IOException -> "no connection"
            else -> "it will try again"
        }
    }

    private fun tell(e: Throwable) {
        // YouTube being busy is not told: the sync tries again by itself.
        if (!isBlock(e)) _status.value = "Spotify sync stopped: ${why(e)}"
    }

    private val _auto = MutableStateFlow(true)
    val auto = _auto.asStateFlow()

    private val signedIn: Boolean get() = AppSettings.spotifySpdcToken.value.isNotBlank()

    fun init(context: Context) {
        app = context.applicationContext
        appContext = context.applicationContext
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _auto.value = prefs.getBoolean(AUTO, true)
        runCatching { loadMatches() }
        scope.launch { runCatching { mendCovers() } }
        scope.launch(Dispatchers.Main) {
            ProcessLifecycleOwner.get().lifecycle.addObserver(
                LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) wake.trySend(Unit) },
            )
        }
        // Runs by itself for as long as the app's process does, whether or not a page is open.
        scope.launch {
            combine(AppSettings.spotifySpdcToken, _auto) { token, on -> token.isNotBlank() && on }
                .distinctUntilChanged()
                .collectLatest { on ->
                    if (!on) {
                        SpotifySyncWorker.cancel(appContext)
                        return@collectLatest
                    }
                    SpotifySyncWorker.schedule(appContext)
                    delay(3_000)
                    keepInStep()
                }
        }
        LikeState.onRated = ::rated
        Loved.onShow = { show, on ->
            queue(JSONObject().put("t", "show").put("key", show.id.toString()).put("name", show.title).put("on", on))
        }
        LocalPlaylistStore.onDeleted = { id -> queue(JSONObject().put("t", "delete").put("key", "local:$id")) }
    }

    fun setAuto(on: Boolean) {
        _auto.value = on
        prefs.edit().putBoolean(AUTO, on).apply()
    }

    /**
     * Changes made here go to Spotify within a second or two; changes made
     * there are looked for every [QUICK_MS] while the app is on screen, and
     * every [AWAY_MS] while it is not.
     */
    private suspend fun keepInStep() = coroutineScope {
        launch {
            // A local playlist edited anywhere in the app is noticed here.
            // Never cut off half way: a playlist half made on Spotify would be made again.
            LocalPlaylistStore.playlists.collect {
                delay(300)
                step { pushLocal() }
            }
        }
        launch { watchLikes() }
        // Songs still waiting from last time carry on at once, from where they were.
        scope.launch { matchRest() }
        var lastFull = 0L
        while (true) {
            val full = System.currentTimeMillis() - lastFull >= FULL_MS
            val worked = look(full)
            if (full && worked) lastFull = System.currentTimeMillis()
            val onScreen = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            // Spotify asking to be left alone is listened to. Coming back to the app looks at once.
            val rest = when {
                _status.value?.contains("(429)") == true -> BUSY_MS
                onScreen -> QUICK_MS
                else -> AWAY_MS
            }
            withTimeoutOrNull(rest) { wake.receive() }
        }
    }

    /** What the scheduled job runs while the app is shut. */
    suspend fun background() {
        if (!signedIn || !_auto.value) return
        runCatching { newLikes() }
        look(full = true)
        matchRest()
    }

    /** One look at Spotify, its failure told rather than thrown. */
    private suspend fun look(full: Boolean): Boolean = withContext(Dispatchers.IO) {
        passing.withLock {
            try {
                pass(full)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!matching.isLocked) {
                    _progress.value = null
                    tell(e)
                }
                false
            }
        }
    }

    private fun account(): Int = AppSettings.spotifySpdcToken.value.hashCode()

    /** One piece of syncing at a time, its failure told rather than thrown. */
    private suspend fun step(work: suspend () -> Unit): Boolean = withContext(Dispatchers.IO) {
        if (!signedIn) return@withContext false
        syncing.withLock {
            try {
                // Another sign-in: what the last one had says nothing about this one.
                if (prefs.getInt(ACCOUNT, 0) != account()) {
                    SpotifyLibrary.username = null
                    prefs.edit().remove(LIKED_SEEN).remove(PENDING).remove(LINKS).remove(OPS).remove(ALBUMS)
                        .remove(BASELINE).remove(SHOWS).remove(LIKED_HEAD).remove(LIKED_ORDER).remove(REVS).remove(LIBRARY_SEEN).putInt(ACCOUNT, account()).apply()
                }
                work()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tell(e)
                false
            }
        }
    }

    private suspend fun pass(full: Boolean) {
        if (!signedIn) return
        step {
            sendPending()
            runOps()
            pushLocal()
        }
        // Reading Spotify holds nothing up: a change made here meanwhile goes straight out.
        val started = System.currentTimeMillis()
        val likedHead = SpotifyLibrary.likedHead()
        val playlists = SpotifyLibrary.playlists()
        // One request that says which playlists have changed, where Spotify answers it.
        val revisions = runCatching { SpotifyLibrary.revisions() }.getOrDefault(emptyMap())
        val known = prefs.getString(LIBRARY_SEEN, null).orEmpty().lines().toHashSet()
        val seenRevisions = JSONObject(prefs.getString(REVS, null) ?: "{}")
        val liked = likedHead != prefs.getString(LIKED_HEAD, null)
        step { dropGone(playlists) }
        val wanted = if (full) playlists else {
            val changed = playlists.filter {
                if (it.id == SpotifyLibrary.LIKED_ID) liked
                else "${it.id} ${it.name}" !in known ||
                    revisions[it.id]?.let { now -> now != seenRevisions.optString(it.id) } == true
            }
            val others = playlists.filter { it.id != SpotifyLibrary.LIKED_ID && it !in changed && it.id !in revisions }
            changed + List(minOf(TURN, others.size)) { others[Math.floorMod(turn++, others.size)] }
        }
        val first = known.size <= 1
        noteAdded(playlists.map { it.id }, known, first)
        // The track lists are fetched side by side and put up at once; finding
        // each song's playable copy carries on behind, in [matchRest].
        var done = 0
        val failed = HashSet<String>()
        // Liked Songs first, so that a new like is not kept waiting behind a long playlist.
        wanted.sortedBy { it.id != SpotifyLibrary.LIKED_ID }.chunked(6).forEach { batch ->
            if (first) {
                _progress.value = done.toFloat() / wanted.size
                _status.value = "Bringing your playlists ${done * 100 / wanted.size}% \u00B7 $done of ${wanted.size}"
            }
            val fetched = coroutineScope {
                batch.map { playlist ->
                    async {
                        try {
                            playlist to SpotifyLibrary.tracks(playlist.id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            synchronized(failed) { failed += playlist.id }
                            null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            fetched.forEach { (playlist, tracks) ->
                val read = step {
                    // Read from before a change made here had arrived: asked for again.
                    if ((pushedAt[playlist.id] ?: 0L) > started - SETTLE_MS) failed += playlist.id
                    else pull(playlist, tracks)
                }
                if (!read) failed += playlist.id
            }
            done += batch.size
        }
        // What could not be read is left out, so that it is asked for again.
        val shape = playlists.filter { it.id !in failed }.joinToString("\n") { "${it.id} ${it.name}" }
        wanted.filter { it.id !in failed }.forEach { p -> revisions[p.id]?.let { seenRevisions.put(p.id, it) } }
        val edit = prefs.edit().putString(LIBRARY_SEEN, shape).putString(REVS, seenRevisions.toString())
        if (SpotifyLibrary.LIKED_ID !in failed) edit.putString(LIKED_HEAD, likedHead)
        edit.apply()
        if (!matching.isLocked) {
            _progress.value = null
            _status.value = "Up to date \u00B7 ${playlists.size - 1} playlists and Liked Songs"
        }
        scope.launch { matchRest() }
        if (full || started - extrasAt >= EXTRAS_MS) {
            extrasAt = started
            // On their own: a fault in one must not hold up the rest.
            step { albumsFromSpotify() }
            step { showsFromSpotify() }
        }
    }

    // ---- The order on the Library page ------------------------------------

    private const val ADDED = "added"

    private fun added(): JSONObject = JSONObject(prefs.getString(ADDED, null) ?: "{}")

    /** Keeps when each Spotify playlist was made or saved, so that the newest can be listed first. */
    private fun noteAdded(ids: List<String>, known: Set<String>, first: Boolean) {
        val times = added()
        val seen = known.mapTo(HashSet()) { it.substringBefore(' ') }
        ids.forEach { id ->
            val at = SpotifyLibrary.addedTimes[id]
                // Not told: one that was not there last time is new now.
                ?: if (!first && id !in seen && !times.has(id)) System.currentTimeMillis() else null
            if (at != null) times.put(id, at)
        }
        prefs.edit().putString(ADDED, times.toString()).apply()
    }

    /**
     * The phone's playlists as the Library lists them: newest first. A copy of a Spotify playlist
     * is left out until at least one of its songs can play.
     */
    fun forLibrary(playlists: List<LocalPlaylist>): List<LocalPlaylist> {
        val times = if (::prefs.isInitialized) added() else JSONObject()
        fun made(playlist: LocalPlaylist): Long = when {
            playlist.id == PLAYLIST_PREFIX + SpotifyLibrary.LIKED_ID -> Long.MAX_VALUE
            playlist.id.startsWith(PLAYLIST_PREFIX) -> times.optLong(playlist.id.removePrefix(PLAYLIST_PREFIX))
            else -> playlist.id.removePrefix("sp_local_").toLongOrNull() ?: 0L
        }
        return playlists
            .filter { list -> !list.id.startsWith(PLAYLIST_PREFIX) || list.songs.any { !it.isUnresolvedSpotify } }
            .sortedByDescending(::made)
    }

    // ---- Finding the playable songs ---------------------------------------

    /** A song known only by its Spotify track, shown until its playable copy is found. */
    private fun placeholder(track: SpotifyTrack) = Song(
        videoId = SPOTIFY_PENDING_PREFIX + track.id,
        title = track.title,
        artist = track.artist,
        thumbnailUrl = track.imageUrl,
        durationText = track.durationMs.takeIf { it > 0 }?.let { "%d:%02d".format(it / 60000, it / 1000 % 60) },
        albumName = track.album,
    )

    /**
     * For a tap on a song not matched yet: it, and the few after it, are found there and
     * then, so that it plays at once instead of waiting its turn in the sync.
     */
    suspend fun playable(songs: List<Song>, index: Int): List<Song> = withContext(Dispatchers.IO) {
        val wanted = songs.drop(index).take(4).filter { it.isMatchPending }
        val found = coroutineScope {
            wanted.map { waiting ->
                async {
                    val track = spotifyTrack(waiting)
                    waiting.videoId to runCatching { known(track.id) ?: find(track, tapped = true)?.also { remember(track.id, it) } }.getOrNull()
                }
            }.awaitAll()
        }.toMap()
        if (found.values.any { it != null }) saveMatches()
        songs.map { found[it.videoId] ?: it }
    }

    /**
     * Liked Songs newest like first, by the day each was liked, as Spotify keeps them. Those
     * only on YouTube Music follow. Null when there is no Spotify list to order by.
     */
    fun likedInOrder(own: List<Song>): List<Song>? {
        if (!signedIn) return null
        val spotify = LocalPlaylistStore.getPlaylist(PLAYLIST_PREFIX + SpotifyLibrary.LIKED_ID)?.songs
        if (spotify.isNullOrEmpty()) return null
        val ids = spotify.mapTo(HashSet()) { it.videoId }
        val tracks = spotify.mapNotNullTo(HashSet()) { trackOf(it.videoId) }
        // Only songs that can play are ever listed: one still being looked for appears once found.
        val known = own.associateBy { it.videoId }
        val ready = spotify.filterNot { it.isUnresolvedSpotify }.map { known[it.videoId] ?: whole(it) }
        val rest = own.map(::whole).filter {
            !it.isUnresolvedSpotify && it.videoId !in ids && trackOf(it.videoId).let { id -> id == null || id !in tracks }
        }
        // Until all are found, the listener's own likes keep their place at the top.
        if (spotify.any { it.isMatchPending }) {
            val mine = own.filterNot { it.isUnresolvedSpotify }.map(::whole)
            val shown = mine.mapTo(HashSet()) { it.videoId }
            val byTrack = ready.associateBy { trackOf(it.videoId) }
            val top = freshLikes().mapNotNull { byTrack[it] }
            val topIds = top.mapTo(HashSet()) { it.videoId }
            return top + mine.filter { it.videoId !in topIds } + ready.filter { it.videoId !in shown && it.videoId !in topIds }
        }
        return ready + rest
    }

    /** A song saved without its cover is given its video's picture, and its artist's plain name. */
    private fun whole(song: Song): Song {
        if (!song.thumbnailUrl.isNullOrBlank() || !Regex("[A-Za-z0-9_-]{11}").matches(song.videoId)) return song
        return song.copy(
            thumbnailUrl = "https://i.ytimg.com/vi/${song.videoId}/hqdefault.jpg",
            artist = song.artist.removeSuffix(" - Topic"),
        )
    }

    /** Mends the copies already saved without a cover. */
    private fun mendCovers() {
        LocalPlaylistStore.mirrorAll(
            LocalPlaylistStore.playlists.value.mapNotNull { copy ->
                if (!copy.id.startsWith(PLAYLIST_PREFIX)) return@mapNotNull null
                val songs = copy.songs.map(::whole)
                if (songs == copy.songs) null else copy.copy(songs = songs)
            },
        )
    }

    private fun spotifyTrack(song: Song): SpotifyTrack {
        val parts = song.durationText?.split(":")?.mapNotNull { it.toIntOrNull() }.orEmpty()
        return SpotifyTrack(
            id = song.videoId.removePrefix(SPOTIFY_PENDING_PREFIX),
            title = song.title,
            artist = song.artist,
            album = song.albumName,
            durationMs = parts.fold(0) { total, part -> total * 60 + part } * 1000,
            imageUrl = song.thumbnailUrl,
        )
    }

    private fun anyWaiting(): Boolean = LocalPlaylistStore.playlists.value.any { copy ->
        copy.id.startsWith(PLAYLIST_PREFIX) && copy.songs.any { it.isMatchPending }
    }

    /** The Refresh button: takes up where the sync stopped, now. */
    fun refresh() {
        _status.value = "Refreshing"
        _paused.value = false
        extrasAt = 0L
        wake.trySend(Unit)
        scope.launch { runCatching { newLikes() } }
        // "Refreshing" never stays up, even while a long pass already under way has to finish first.
        val waiting = "Syncing your library"
        val shown = scope.launch {
            delay(10_000)
            if (_status.value == "Refreshing") _status.value = syncText.takeIf { matching.isLocked } ?: waiting
        }
        scope.launch {
            look(full = true)
            shown.cancel()
            if (_status.value == "Refreshing" || _status.value == waiting) {
                _status.value = syncText.takeIf { matching.isLocked } ?: "Up to date"
            }
        }
        scope.launch { matchRest() }
    }

    /** For the service: returns when every song has been looked for, whoever is doing the looking. */
    suspend fun finish() {
        while (signedIn && _auto.value) {
            matchRest()
            if (!matching.isLocked) break
            delay(3_000)
        }
    }

    /** Searches for every song still waiting, Liked Songs and the tops of playlists first. */
    private suspend fun matchRest() {
        if (!matching.tryLock()) return
        _paused.value = false
        try {
            val tried = HashSet<String>()
            while (signedIn && _auto.value) {
                val copies = LocalPlaylistStore.playlists.value.filter { it.id.startsWith(PLAYLIST_PREFIX) }
                fun waiting(songs: List<Song>) = songs.filter { it.isMatchPending }
                val liked = copies.filter { it.id == PLAYLIST_PREFIX + SpotifyLibrary.LIKED_ID }.flatMap { waiting(it.songs) }
                // Then one song for each playlist with none yet, so that it can be listed.
                val openers = forOpening(copies).mapNotNull { copy -> waiting(copy.songs).firstOrNull() }
                val pending = (liked.take(30) + openers + liked + copies.flatMap { waiting(it.songs.take(30)) } + copies.flatMap { waiting(it.songs) })
                    .distinctBy { it.videoId }
                val queue = pending.filter { it.videoId !in tried }
                if (queue.isEmpty()) break
                // Carries on as a service of its own, so that closing the app does not stop it.
                app?.let(SpotifySyncWorker::keepGoing)
                // Counted from what is kept on the phone, so an update or a restart carries on
                // from the same figure instead of starting again.
                val total = copies.flatMapTo(HashSet()) { copy -> copy.songs.map { it.videoId } }.size
                val before = total - pending.size
                val done = AtomicInteger()
                val failures = AtomicInteger()
                fun show() {
                    val now = before + done.get()
                    _progress.value = now.toFloat() / total
                    syncText = "Syncing ${now * 100 / total}% \u00B7 $now of $total songs"
                    _status.value = syncText
                }
                show()
                val missing = java.util.Collections.synchronizedSet(HashSet<String>())
                suspend fun put() {
                    saveMatches()
                    step { putFound(synchronized(missing) { HashSet(missing) }) }
                }
                coroutineScope {
                    // What has been found goes into the playlists as it comes: soon at first, then
                    // in larger, rarer lots, as each rewrite redraws the app and costs memory.
                    val filling = launch {
                        var wait = 3_000L
                        var put = 0
                        while (true) {
                            delay(wait)
                            wait = 15_000L
                            if (done.get() != put) {
                                put = done.get()
                                put()
                            }
                        }
                    }
                    val searches = Semaphore(SEARCHES)
                    queue.map { waitingSong ->
                        async {
                            searches.withPermit {
                                // Many in a row failing is no connection: left for later.
                                if (failures.get() >= GIVE_UP || !_auto.value) return@withPermit
                                synchronized(tried) { tried += waitingSong.videoId }
                                val track = spotifyTrack(waitingSong)
                                try {
                                    val song = known(track.id) ?: find(track, wait = true)
                                    if (song == null) {
                                        unfound += track.id
                                        missing += track.id
                                    } else {
                                        remember(track.id, song)
                                    }
                                    failures.set(0)
                                    done.incrementAndGet()
                                    show()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    failures.incrementAndGet()
                                }
                            }
                        }
                    }.awaitAll()
                    filling.cancelAndJoin()
                }
                put()
                // Many in a row failing is no connection: a minute, then the same songs again.
                if (failures.get() >= GIVE_UP) {
                    delay(60_000)
                    tried.clear()
                }
            }
            if (signedIn) {
                _status.value = "Up to date"
                step { followLikes() }
            }
        } finally {
            _progress.value = null
            // Songs still waiting mean it stopped part way: no connection, or Android stopped it.
            _paused.value = signedIn && _auto.value && anyWaiting()
            matching.unlock()
        }
    }

    /** The copies with nothing to play yet, newest first. */
    private fun forOpening(copies: List<LocalPlaylist>): List<LocalPlaylist> {
        val times = added()
        return copies.filter { list -> list.songs.all { it.isUnresolvedSpotify } }
            .sortedByDescending { times.optLong(it.id.removePrefix(PLAYLIST_PREFIX)) }
    }

    /** Puts the songs found in the places that were waiting for them. */
    private fun putFound(missing: Set<String>): Unit = synchronized(writing) {
        val links = links()
        val changed = ArrayList<LocalPlaylist>()
        for (copy in LocalPlaylistStore.playlists.value) {
            val swaps = HashMap<String, String>()
            val songs = copy.songs.map { song ->
                if (!song.isMatchPending) return@map song
                val id = song.videoId.removePrefix(SPOTIFY_PENDING_PREFIX)
                val next = known(id)
                    ?: if (id in missing) song.copy(videoId = SPOTIFY_MISSING_PREFIX + id) else return@map song
                swaps[song.videoId] = next.videoId
                next
            }
            if (swaps.isEmpty()) continue
            // Noted with the link first, so that the swap is not taken for an edit.
            links["local:${copy.id}"]?.let { link -> link.videos = link.videos.mapTo(HashSet()) { swaps[it] ?: it } }
            changed += LocalPlaylist(copy.id, copy.title, songs)
        }
        save(links)
        LocalPlaylistStore.mirrorAll(changed)
    }

    // ---- Playlists ------------------------------------------------------

    /**
     * One playlist as it is here and on Spotify. [app] is "local:<id>" or
     * "yt:<id>"; [videos] is what the local copy held when last matched up, and
     * [tracks] what Spotify held.
     */
    private class Link(
        val app: String,
        var sp: String?,
        var name: String,
        var videos: Set<String>,
        var tracks: Set<String>,
        var made: Long = 0L,
    )

    private fun links(): LinkedHashMap<String, Link> {
        val out = LinkedHashMap<String, Link>()
        val array = JSONArray(prefs.getString(LINKS, null) ?: "[]")
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            fun set(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).mapTo(HashSet()) { a.getString(it) } }.orEmpty()
            val app = o.getString("app")
            out[app] = Link(app, o.optString("sp").takeIf { it.isNotEmpty() }, o.optString("name"), set("videos"), set("tracks"), o.optLong("made"))
        }
        return out
    }

    private fun save(links: Map<String, Link>) {
        val array = JSONArray()
        links.values.forEach {
            array.put(
                JSONObject().put("app", it.app).put("sp", it.sp.orEmpty()).put("name", it.name)
                    .put("videos", JSONArray(it.videos.sorted())).put("tracks", JSONArray(it.tracks.sorted())).put("made", it.made),
            )
        }
        prefs.edit().putString(LINKS, array.toString()).apply()
    }

    /** Sends what was done to the playlists kept on the phone. */
    private suspend fun pushLocal() {
        val links = links()
        val started = prefs.getBoolean(BASELINE, false)
        for (playlist in LocalPlaylistStore.playlists.value) {
            if (playlist.title.startsWith("Your Episodes")) continue
            val key = "local:${playlist.id}"
            val videos = playlist.songs.mapTo(HashSet()) { it.videoId }
            var link = links[key]
            if (link == null) {
                link = if (playlist.id.startsWith(PLAYLIST_PREFIX)) {
                    // A copy that came from Spotify.
                    Link(key, playlist.id.removePrefix(PLAYLIST_PREFIX), playlist.title, videos,
                        playlist.songs.mapNotNullTo(HashSet()) { trackOf(it.videoId) })
                } else if (!started) {
                    // There before syncing was: left alone until it is next changed.
                    Link(key, null, playlist.title, videos, emptySet())
                } else {
                    Link(key, null, "", emptySet(), emptySet())
                }
                links[key] = link
            }
            val renamed = playlist.title != link.name
            if (videos == link.videos && !renamed) continue
            try {
                val sp = link.sp
                if (sp == null) {
                    create(link, playlist.title, playlist.songs)
                } else {
                    val added = playlist.songs.filter { it.videoId !in link.videos }
                    val removed = link.videos - videos
                    send(link, added, removed)
                    if (renamed && sp != SpotifyLibrary.LIKED_ID) SpotifyLibrary.renamePlaylist(sp, playlist.title)
                    link.name = playlist.title
                }
                link.videos = videos
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Someone else's playlist cannot be written to: no use trying again.
                if (e.message?.contains("(403)") == true) {
                    link.videos = videos
                    link.name = playlist.title
                }
                _status.value = "A playlist change is waiting to reach Spotify: ${why(e)}"
            }
            save(links)
        }
        save(links)
        if (!started) prefs.edit().putBoolean(BASELINE, true).apply()
    }

    /** Puts a playlist of the app's on Spotify: the account's own of that name, or a new one. */
    private suspend fun create(link: Link, title: String, songs: List<Song>) {
        val taken = links().values.mapNotNullTo(HashSet()) { it.sp }
        val id = SpotifyLibrary.playlists()
            .firstOrNull { it.name == title && it.id != SpotifyLibrary.LIKED_ID && it.id !in taken }?.id
            ?: SpotifyLibrary.createPlaylist(title)
        link.sp = id
        link.name = title
        link.made = System.currentTimeMillis()
        link.tracks = emptySet()
        send(link, songs, emptySet())
    }

    /** Adds and removes on Spotify the songs that have a sure match there. */
    private suspend fun send(link: Link, added: List<Song>, removed: Set<String>) {
        val sp = link.sp ?: return
        val add = added.mapNotNull { spotifyId(it) }.distinct().filter { it !in link.tracks }
        val remove = removed.mapNotNullTo(HashSet()) { trackOf(it) }
        if (sp == SpotifyLibrary.LIKED_ID) {
            add.forEach { SpotifyLibrary.setLiked(it, true) }
            remove.forEach { SpotifyLibrary.setLiked(it, false) }
        } else {
            if (add.isNotEmpty()) SpotifyLibrary.addToPlaylist(sp, add)
            if (remove.isNotEmpty()) SpotifyLibrary.removeFromPlaylist(sp, remove)
        }
        pushedAt[sp] = System.currentTimeMillis()
        link.tracks = link.tracks + add - remove
    }

    /** [pull] for a copy kept on the phone: read and rewritten in one go. */
    private fun pullLocal(app: String, playlist: SpotifyPlaylist, tracks: List<SpotifyTrack>) = synchronized(writing) {
        val liked = playlist.id == SpotifyLibrary.LIKED_ID
        val links = links()
        // Just made by [pull] and not saved yet.
        val link = links[app] ?: Link(app, playlist.id, "", emptySet(), emptySet()).also { links[app] = it }
        val change = SpotifyMirror.changes(link.tracks, tracks.map { it.id })
        val recent = System.currentTimeMillis() - 2 * 60_000L
        val removed = change.removed.filterTo(HashSet()) { !liked || (justLiked[it] ?: 0L) < recent }
        val name = if (liked) "Liked Songs (Spotify)" else playlist.name
        val id = app.removePrefix("local:")
        val byId = tracks.associateBy { it.id }
        val local = LocalPlaylistStore.getPlaylist(id)
        // A copy the listener deleted is on its way off Spotify too; Liked Songs is put back.
        if (local == null && link.name.isNotEmpty() && !liked) return@synchronized
        val gone = local?.songs.orEmpty().filter { trackOf(it.videoId) in removed }.mapTo(HashSet()) { it.videoId }
        val held = local?.songs.orEmpty().filterNot { it.videoId in gone }
        val there = held.mapNotNullTo(HashSet()) { trackOf(it.videoId) }
        val songs = change.added.filter { it !in there }.mapNotNull { added -> known(added) ?: byId[added]?.let(::placeholder) }
        // Liked Songs go by the day they were liked, newest first, which is how Spotify
        // lists them. One liked here and not there yet stays on top.
        val all = held + songs
        val next = if (!liked) all else {
            val place = HashMap<String, Int>()
            tracks.forEachIndexed { i, track -> place[track.id] = i }
            all.sortedBy { song -> trackOf(song.videoId)?.let { place[it] } ?: -1 }
        }
        LocalPlaylistStore.mirror(id, name, next)
        link.videos = link.videos - gone + songs.map { it.videoId }
        link.tracks = link.tracks - removed + change.added
        link.name = name
        save(links)
    }

    /** Brings one Spotify playlist's changes here. */
    private suspend fun pull(playlist: SpotifyPlaylist, tracks: List<SpotifyTrack>) {
        val liked = playlist.id == SpotifyLibrary.LIKED_ID
        val links = links()
        var targets = links.values.filter { it.sp == playlist.id }
        if (targets.isEmpty()) {
            val key = "local:$PLAYLIST_PREFIX${playlist.id}"
            val link = Link(key, playlist.id, "", emptySet(), emptySet())
            links[key] = link
            targets = listOf(link)
        }
        // A playlist of YouTube Music's can only take songs already found. A few new
        // songs are found straight away, so that they play the moment they appear.
        val fresh = tracks.filter { track -> targets.any { track.id !in it.tracks } && known(track.id) == null }
        // A like just made there is searched for at once, ahead of everything waiting.
        val before = if (liked) prefs.getString(LIKED_ORDER, null)?.split(",").orEmpty().toHashSet() else HashSet()
        val newLikes = if (before.size > 1) tracks.filter { it.id !in before } else emptyList()
        if (newLikes.isNotEmpty()) noteFresh(newLikes.map { it.id })
        // Only a few here, so that a long list never keeps the rest of the syncing waiting.
        runCatching { match(fresh.take(5)) }
        val byId = tracks.associateBy { it.id }
        for (target in targets) {
            if (target.app.startsWith("local:")) {
                pullLocal(target.app, playlist, tracks)
                continue
            }
            // Read afresh: likes may have been brought in while the searching above ran.
            val links = links()
            val link = links[target.app] ?: target
            val change = SpotifyMirror.changes(link.tracks, tracks.map { it.id })
            val removed = change.removed.toHashSet()
            if (!liked) {
                val id = link.app.removePrefix("yt:")
                val added = change.added.mapNotNull { track -> known(track)?.let { track to it } }
                val gone = removed.mapNotNullTo(HashSet()) { known(it)?.videoId }
                val songs = added.map { it.second.videoId }.distinct()
                if (songs.isNotEmpty()) YtMusicRepository.addToPlaylist(id, songs).getOrThrow()
                if (gone.isNotEmpty()) {
                    val entries = YtMusicRepository.playlistEntries("VL$id").getOrThrow()
                        .filter { it.videoId in gone }
                        .mapNotNull { song -> song.setVideoId?.let { it to song.videoId } }
                    if (entries.isNotEmpty()) YtMusicRepository.removeFromPlaylist(id, entries).getOrThrow()
                }
                if (link.name != playlist.name) YtMusicRepository.renamePlaylist(id, playlist.name).getOrThrow()
                link.tracks = link.tracks - removed + added.map { it.first }
            }
            link.name = playlist.name
            save(links)
        }
        if (liked) {
            prefs.edit().putString(LIKED_ORDER, tracks.joinToString(",") { it.id }).apply()
            // While older likes are still being found, only brand new ones are liked here, so
            // that the old do not land on top of them; the rest follow in order when all are found.
            if (!matching.isLocked) followLikes()
            else if (before.size > 1) {
                newLikes.asReversed().forEach { likedThere(it.id) }
                // And one just taken out there is taken out here.
                val gone = before - tracks.mapTo(HashSet()) { it.id }
                if (gone.size <= 20) gone.forEach { id ->
                    noteFresh(listOf(id), liked = false)
                    known(id)?.let { rateHere(it.videoId, LikeStatus.INDIFFERENT) }
                }
            }
        }
    }

    private fun freshLikes(): List<String> =
        prefs.getString(FRESH_LIKES, null)?.split(",")?.filter { it.isNotEmpty() }.orEmpty()

    @Synchronized
    private fun noteFresh(ids: List<String>, liked: Boolean = true) {
        val rest = freshLikes().filterNot { it in ids }
        prefs.edit().putString(FRESH_LIKES, (if (liked) ids + rest else rest).take(200).joinToString(",")).apply()
    }

    /** Hearts a song here that was just liked on Spotify. One not found yet is left for later. */
    private fun likedThere(trackId: String) {
        val song = known(trackId) ?: return
        val seen = HashSet(prefs.getStringSet(LIKED_SEEN, null).orEmpty())
        if (!seen.add(trackId)) return
        prefs.edit().putStringSet(LIKED_SEEN, seen).apply()
        rateHere(song.videoId, LikeStatus.LIKE)
    }

    /**
     * Likes made on Spotify come in here, on their own: they wait for none of the rest of the
     * syncing, however long that takes.
     */
    private suspend fun watchLikes() {
        while (true) {
            val rest = try {
                newLikes()
                val onScreen = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                if (onScreen) LIKES_MS else LIKES_AWAY_MS
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e.message.orEmpty().contains("(429)")) BUSY_MS else LIKES_AWAY_MS
            }
            delay(rest)
        }
    }

    /** Finds any of the newest Spotify likes not yet playable here, and puts them on top. */
    private suspend fun newLikes() = liking.withLock {
        if (!signedIn || !_auto.value) return@withLock
        // A new sign-in is cleared for first by the main sync.
        if (prefs.getInt(ACCOUNT, 0) != account()) return@withLock
        val newest = SpotifyLibrary.newestLikes(NEWEST)
        val copy = LocalPlaylistStore.getPlaylist(PLAYLIST_PREFIX + SpotifyLibrary.LIKED_ID) ?: return@withLock
        val here = copy.songs.filterNot { it.isUnresolvedSpotify }.mapNotNullTo(HashSet()) { trackOf(it.videoId) }
        var searched = 0
        var found = false
        for (track in newest) {
            if (track.id in here || track.id in unfound || known(track.id) != null || searched >= 5) continue
            searched++
            // One refused now is asked for again at the next look.
            val answer = runCatching { find(track, tapped = true) }
            if (answer.isFailure) continue
            val song = answer.getOrNull()
            if (song == null) {
                unfound += track.id
            } else {
                remember(track.id, song)
                found = true
            }
        }
        if (found) saveMatches()
        place(newest.map { it.id })
    }

    /** Puts those of [newest] that can play at the top of Liked Songs, in Spotify's order. */
    private fun place(newest: List<String>) {
        val arrived = synchronized(writing) {
            val copyId = PLAYLIST_PREFIX + SpotifyLibrary.LIKED_ID
            val copy = LocalPlaylistStore.getPlaylist(copyId) ?: return
            val links = links()
            val link = links["local:$copyId"] ?: return
            // One unliked here and not sent yet stays unliked.
            val pending = JSONObject(prefs.getString(PENDING, null) ?: "{}")
            val unliked = pending.keys().asSequence().filter { !pending.optBoolean(it) }.mapNotNullTo(HashSet()) { trackOf(it) }
            val held = copy.songs.filterNot { it.isUnresolvedSpotify }.associateBy { trackOf(it.videoId) }
            val top = newest.filter { it !in unliked }.mapNotNull { id -> (held[id] ?: known(id)?.let(::whole))?.let { id to it } }
            val ids = top.mapTo(HashSet()) { it.first }
            val songs = top.map { it.second }
            val videos = songs.mapTo(HashSet()) { it.videoId }
            val next = (songs + copy.songs.filterNot { it.videoId in videos || trackOf(it.videoId) in ids }).distinctBy { it.videoId }
            val arrived = top.filter { it.first !in held.keys }.map { it.first }
            if (next != copy.songs) {
                val gone = copy.songs.mapTo(HashSet()) { it.videoId } - next.mapTo(HashSet()) { it.videoId }
                link.videos = link.videos - gone + videos
                link.tracks = link.tracks + ids
                save(links)
                val now = System.currentTimeMillis()
                arrived.forEach { justLiked[it] = now }
                val order = prefs.getString(LIKED_ORDER, null)?.split(",")?.filter { it.isNotEmpty() }.orEmpty()
                prefs.edit().putString(LIKED_ORDER, (newest + order.filterNot { it in newest }).joinToString(",")).apply()
                noteFresh(top.map { it.first })
                LocalPlaylistStore.mirror(copyId, copy.title, next)
            }
            arrived
        }
        // Oldest first, as they were liked.
        arrived.asReversed().forEach(::likedThere)
    }

    /** Playlists deleted or unfollowed on Spotify. Copies go; playlists made here stay. */
    private fun dropGone(playlists: List<SpotifyPlaylist>) {
        // An answer with no playlists at all is more likely a bad one.
        if (playlists.size <= 1) return
        val there = playlists.mapTo(HashSet()) { it.id }
        val links = links()
        val now = System.currentTimeMillis()
        links.values.filter { it.sp != null && it.sp !in there && now - it.made > 10 * 60_000L }.forEach { link ->
            if (link.app.startsWith("local:$PLAYLIST_PREFIX")) {
                LocalPlaylistStore.drop(link.app.removePrefix("local:"))
                links.remove(link.app)
            } else {
                link.sp = null
                link.tracks = emptySet()
            }
        }
        save(links)
    }

    // ---- What was done to YouTube Music playlists and albums -------------

    fun created(playlistId: String, title: String, songs: List<Song>) =
        edit("create", playlistId, title, songs)

    fun added(playlistId: String, title: String, songs: List<Song>) =
        edit("add", playlistId, title, songs)

    fun removed(playlistId: String, song: Song) = edit("remove", playlistId, "", listOf(song))

    fun renamed(playlistId: String, title: String) = edit("rename", playlistId, title, emptyList())

    fun deleted(playlistId: String) = edit("delete", playlistId, "", emptyList())

    private fun edit(type: String, playlistId: String, title: String, songs: List<Song>) {
        val array = JSONArray()
        songs.forEach { array.put(JSONObject().put("v", it.videoId).put("t", it.title).put("a", it.artist)) }
        queue(JSONObject().put("t", type).put("key", "yt:${playlistId.removePrefix("VL")}").put("name", title).put("songs", array))
    }

    fun albumSaved(browseId: String, title: String?, subtitle: String?, playlistId: String, saved: Boolean) {
        queue(
            JSONObject().put("t", "album").put("key", browseId).put("name", title.orEmpty())
                .put("by", subtitle.orEmpty()).put("list", playlistId).put("on", saved),
        )
    }

    /** Notes a change to be sent, and sends it at once if it can be. */
    private fun queue(op: JSONObject) {
        if (!signedIn || !_auto.value) return
        synchronized(this) {
            val ops = JSONArray(prefs.getString(OPS, null) ?: "[]").put(op)
            prefs.edit().putString(OPS, ops.toString()).apply()
        }
        scope.launch { step { runOps() } }
    }

    /** In order, stopping at the first that cannot go, which waits for the next time. */
    private suspend fun runOps() {
        while (true) {
            val op = synchronized(this) { JSONArray(prefs.getString(OPS, null) ?: "[]").optJSONObject(0) } ?: return
            try {
                run(op)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Refused, not unreachable: dropped, so that it does not hold up the rest.
                if (e.message?.contains(Regex("\\((400|403|404)\\)")) != true) {
                    _status.value = "A change is waiting to reach Spotify: ${why(e)}"
                    return
                }
            }
            synchronized(this) {
                val ops = JSONArray(prefs.getString(OPS, null) ?: "[]")
                ops.remove(0)
                prefs.edit().putString(OPS, ops.toString()).apply()
            }
        }
    }

    private suspend fun run(op: JSONObject) {
        val type = op.getString("t")
        val key = op.getString("key")
        if (type == "album") return albumToSpotify(op)
        if (type == "show") return showToSpotify(op)
        val links = links()
        val title = op.optString("name")
        val array = op.optJSONArray("songs") ?: JSONArray()
        val songs = (0 until array.length()).map {
            val o = array.getJSONObject(it)
            Song(videoId = o.getString("v"), title = o.optString("t"), artist = o.optString("a"), thumbnailUrl = null)
        }
        val link = links[key] ?: Link(key, null, title, emptySet(), emptySet())
        val sp = link.sp ?: if (key.startsWith("local:$PLAYLIST_PREFIX")) key.removePrefix("local:$PLAYLIST_PREFIX") else null
        when (type) {
            "create", "add" -> {
                links[key] = link
                if (sp != null) send(link, songs, emptySet())
                // Without a name there is nothing to call it there.
                else if (title.isNotBlank()) create(link, title, songs)
            }
            "remove" -> if (sp != null) send(link, emptyList(), songs.mapTo(HashSet()) { it.videoId })
            "rename" -> if (sp != null) {
                SpotifyLibrary.renamePlaylist(sp, title)
                link.name = title
            }
            "delete" -> {
                if (sp != null && sp != SpotifyLibrary.LIKED_ID) SpotifyLibrary.deletePlaylist(sp)
                links.remove(key)
            }
        }
        save(links)
    }

    // ---- Podcasts --------------------------------------------------------

    /** Spotify show id to the same show here. */
    private fun showMap() = JSONObject(prefs.getString(SHOWS, null) ?: "{}")

    private suspend fun showToSpotify(op: JSONObject) {
        val name = op.getString("name")
        val map = showMap()
        val here = op.getString("key")
        val on = op.getBoolean("on")
        val id = map.keys().asSequence().firstOrNull { map.getJSONObject(it).optString("id") == here }
            ?: SpotifyLibrary.searchShows(name).firstOrNull { SpotifyMirror.sameName(name, it.name) }?.id
            ?: return
        SpotifyLibrary.setShowFollowed(id, on)
        if (on) map.put(id, JSONObject().put("id", here)) else map.remove(id)
        prefs.edit().putString(SHOWS, map.toString()).apply()
    }

    private suspend fun showsFromSpotify() {
        val shows = SpotifyLibrary.shows()
        val map = showMap()
        fun keep() = prefs.edit().putString(SHOWS, map.toString()).apply()
        val change = SpotifyMirror.changes(map.keys().asSequence().toSet(), shows.map { it.id })
        change.removed.forEach { id ->
            val here = map.getJSONObject(id).optString("id").toLongOrNull()
            withContext(Dispatchers.Main) {
                Loved.shows.firstOrNull { it.id == here }?.let { Loved.setShow(it, false) }
            }
            map.remove(id)
            keep()
        }
        val byId = shows.associateBy { it.id }
        change.added.forEach { id ->
            val show = byId[id] ?: return@forEach
            if (id in unfound) return@forEach
            // The app's shows come from the open directory; one Spotify keeps to itself is not in it.
            val found = Podcasts.search(show.name).firstOrNull { SpotifyMirror.sameName(show.name, it.title) }
            if (found == null) {
                unfound += id
                return@forEach
            }
            withContext(Dispatchers.Main) { Loved.setShow(found, true) }
            map.put(id, JSONObject().put("id", found.id.toString()))
            keep()
        }
    }

    // ---- Albums ----------------------------------------------------------

    /** Spotify album id to the YouTube Music playlist that saving it likes. */
    private fun albumMap() = JSONObject(prefs.getString(ALBUMS, null) ?: "{}")

    private suspend fun albumToSpotify(op: JSONObject) {
        var name = op.optString("name")
        var by = op.optString("by")
        if (name.isBlank()) {
            val song = YtMusicRepository.allSongs(op.getString("key")).getOrThrow().firstOrNull() ?: return
            name = song.albumName.orEmpty()
            by = song.artist
        }
        if (name.isBlank()) return
        // The line under an album reads like "Album \u2022 Artist \u2022 2024".
        val credit = by.split("\u2022").map { it.trim() }
            .firstOrNull { it.isNotEmpty() && it !in setOf("Album", "Single", "EP") && it.toIntOrNull() == null }.orEmpty()
        val found = SpotifyLibrary.searchAlbums("$name $credit")
            .firstOrNull { SpotifyMirror.sameAlbum(name, it.artist, it.name, by) } ?: return
        val on = op.getBoolean("on")
        SpotifyLibrary.setAlbumSaved(found.id, on)
        val map = albumMap()
        if (on) map.put(found.id, op.getString("list")) else map.remove(found.id)
        prefs.edit().putString(ALBUMS, map.toString()).apply()
    }

    /** Saves to the library what was saved on Spotify, and takes out what was removed there. */
    private suspend fun albumsFromSpotify() {
        val albums = SpotifyLibrary.albums()
        val map = albumMap()
        fun keep() = prefs.edit().putString(ALBUMS, map.toString()).apply()
        val change = SpotifyMirror.changes(map.keys().asSequence().toSet(), albums.map { it.id })
        change.removed.forEach { id ->
            if (YtMusicRepository.setSaved(map.getString(id), false).isSuccess) {
                map.remove(id)
                keep()
            }
        }
        val byId = albums.associateBy { it.id }
        var looked = 0
        change.added.forEach { id ->
            val album = byId[id] ?: return@forEach
            if (id in unfound || looked >= 3) return@forEach
            looked++
            val found = paced { YtMusicRepository.search("${album.name} ${album.artist}", SearchFilter.ALBUMS) }
                .filterIsInstance<SearchResult.Browse>().map { it.item }
                .firstOrNull { SpotifyMirror.sameAlbum(album.name, album.artist, it.title, it.subtitle) }
            // No state means not signed in to YouTube Music, where albums are saved.
            val state = found?.let { YtMusicRepository.releaseLibraryState(it.browseId).getOrNull() }
            if (state != null && (state.saved || YtMusicRepository.setSaved(state.playlistId, true).isSuccess)) {
                map.put(id, state.playlistId)
                keep()
            } else {
                unfound += id
            }
        }
    }

    /** The YouTube songs for [tracks]; only songs not met before are searched for. */
    private suspend fun match(tracks: List<SpotifyTrack>): List<Song> = coroutineScope {
        tracks.filter { known(it.id) == null && it.id !in unfound }.distinctBy { it.id }.chunked(40).forEach { batch ->
            batch.chunked(SEARCHES).forEach { few ->
                few.map { track ->
                    async {
                        val song = find(track)
                        if (song == null) unfound += track.id else remember(track.id, song)
                    }
                }.awaitAll()
            }
            saveMatches()
        }
        tracks.mapNotNull { known(it.id) }
    }

    private fun known(trackId: String): Song? = synchronized(matches) { matches[trackId] }

    private fun trackOf(videoId: String): String? =
        if (videoId.startsWith(SPOTIFY_PENDING_PREFIX)) videoId.removePrefix(SPOTIFY_PENDING_PREFIX)
        else if (videoId.startsWith(SPOTIFY_MISSING_PREFIX)) videoId.removePrefix(SPOTIFY_MISSING_PREFIX)
        else synchronized(matches) { tracksByVideo[videoId] }

    private fun remember(trackId: String, song: Song) {
        synchronized(matches) {
            matches[trackId] = song
            tracksByVideo[song.videoId] = trackId
        }
    }

    /** Only a sure match: it may be liked on the account. */
    private suspend fun find(track: SpotifyTrack, tapped: Boolean = false, wait: Boolean = false): Song? {
        val query = "${track.title} ${track.artist}".trim()
        // A search that fails is not a song that is missing: it ends this playlist's turn.
        // A song the listener tapped does not wait in the sync's queue.
        val answer = if (tapped) YtMusicRepository.search(query, SearchFilter.SONGS).getOrThrow()
        else paced(wait) { YtMusicRepository.search(query, SearchFilter.SONGS) }
        val found = answer
            .filterIsInstance<SearchResult.Track>().map { it.song }
        return TrackMatcher.best(
            found,
            TrackMatcher.Target(
                title = track.title,
                artist = track.artist,
                durationSec = track.durationMs.takeIf { it > 0 }?.div(1000),
                album = track.album,
            ),
        )
    }

    /** Spotify to here: likes what was newly liked there, unlikes what was taken out. */
    private fun followLikes() {
        val ids = prefs.getString(LIKED_ORDER, null)?.split(",")?.filter { it.isNotEmpty() } ?: return
        val before = prefs.getStringSet(LIKED_SEEN, null).orEmpty().toSet()
        val change = SpotifyMirror.changes(before, ids)
        val seen = HashSet(before)
        // Noted before anything is changed here, so that it is not sent straight back.
        seen -= change.removed.toHashSet()
        // One not found yet stays new, to be liked when it is.
        seen += ids.filter { known(it) != null }
        prefs.edit().putStringSet(LIKED_SEEN, HashSet(seen)).apply()
        change.removed.forEach { id -> known(id)?.let { rateHere(it.videoId, LikeStatus.INDIFFERENT) } }
        // Oldest first, as they were liked there.
        change.added.asReversed().forEach { id -> known(id)?.let { rateHere(it.videoId, LikeStatus.LIKE) } }
    }

    private fun rateHere(videoId: String, status: LikeStatus) {
        val now = LikeState.overrides.value[videoId]
        if (now == status || (status != LikeStatus.LIKE && now != LikeStatus.LIKE)) return
        LikeState.set(videoId, status)
        scope.launch {
            rating.withLock {
                // Fails quietly when signed out of YouTube: the like is still kept on the phone.
                YtMusicRepository.rate(videoId, status)
                delay(2_000)
            }
        }
    }

    /** Here to Spotify: a heart tapped in the app is noted, then sent. */
    private fun rated(videoId: String, status: LikeStatus) {
        if (!signedIn || !_auto.value) return
        val liked = status == LikeStatus.LIKE
        val id = synchronized(matches) { tracksByVideo[videoId] }
        val seen = prefs.getStringSet(LIKED_SEEN, null).orEmpty()
        // Already so on Spotify, as when the sync itself made the change.
        if (id != null && (id in seen) == liked) {
            editPending { it.remove(videoId) }
            return
        }
        editPending { it.put(videoId, liked) }
        scope.launch {
            // A moment, so that a tap taken back is never sent.
            delay(600)
            sendPending()
        }
    }

    @Synchronized
    private fun editPending(edit: (JSONObject) -> Unit) {
        val pending = JSONObject(prefs.getString(PENDING, null) ?: "{}")
        edit(pending)
        prefs.edit().putString(PENDING, pending.toString()).apply()
    }

    /** Sends the likes waiting; one that cannot go now stays for the next time. */
    private suspend fun sendPending() = sending.withLock {
        val pending = JSONObject(prefs.getString(PENDING, null) ?: "{}")
        for (videoId in pending.keys().asSequence().toList()) {
            val liked = pending.optBoolean(videoId)
            try {
                val id = spotifyId(Song(videoId = videoId, title = "", artist = "", thumbnailUrl = null))
                if (id != null) {
                    SpotifyLibrary.setLiked(id, liked)
                    pushedAt[SpotifyLibrary.LIKED_ID] = System.currentTimeMillis()
                    val order = prefs.getString(LIKED_ORDER, null)?.split(",")?.filter { it.isNotEmpty() && it != id }.orEmpty()
                    prefs.edit().putString(LIKED_ORDER, (if (liked) listOf(id) + order else order).joinToString(",")).apply()
                    // Shown in Liked Songs at once, at the top.
                    scope.launch { step { noteLiked(id, liked) } }
                    val seen = HashSet(prefs.getStringSet(LIKED_SEEN, null).orEmpty())
                    if (liked) seen += id else seen -= id
                    prefs.edit().putStringSet(LIKED_SEEN, seen).apply()
                }
                editPending { if (it.optBoolean(videoId) == liked) it.remove(videoId) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _status.value = "A like is waiting to reach Spotify: ${why(e)}"
            }
        }
    }

    /** Puts a like made here into the copy of Liked Songs, or takes it out. */
    private fun noteLiked(id: String, liked: Boolean): Unit = synchronized(writing) {
        val copyId = PLAYLIST_PREFIX + SpotifyLibrary.LIKED_ID
        val copy = LocalPlaylistStore.getPlaylist(copyId) ?: return@synchronized
        val links = links()
        val link = links["local:$copyId"] ?: return@synchronized
        val old = copy.songs.filter { trackOf(it.videoId) == id }.mapTo(HashSet()) { it.videoId }
        val rest = copy.songs.filterNot { it.videoId in old }
        // The app's own copy of it if there is one, so that it keeps its cover.
        val song = if (liked) known(id)?.let(::whole) else null
        if (liked && song == null) return@synchronized
        noteFresh(listOf(id), liked)
        link.videos = link.videos - old + listOfNotNull(song?.videoId)
        link.tracks = if (liked) link.tracks + id else link.tracks - id
        save(links)
        LocalPlaylistStore.mirror(copyId, copy.title, listOfNotNull(song) + rest)
    }

    /** The Spotify track a song of the app's is, or null when Spotify has no sure match. */
    private suspend fun spotifyId(song: Song): String? {
        trackOf(song.videoId)?.let { return it }
        var title = song.title
        var author = song.artist
        if (title.isBlank() || author.isBlank()) {
            // A file on the phone has no YouTube id to look up.
            if (!Regex("[A-Za-z0-9_-]{11}").matches(song.videoId)) return null
            val request = Request.Builder()
                .url("https://www.youtube.com/oembed?format=json&url=https://www.youtube.com/watch?v=${song.videoId}")
                .build()
            Http.client.newCall(request).execute().use { response ->
                if (response.code in 400..499) return null
                check(response.isSuccessful) { "YouTube answered ${response.code}" }
                val body = JSONObject(response.body?.string().orEmpty())
                title = body.optString("title")
                author = body.optString("author_name")
            }
        }
        val found = SpotifyLibrary.search("$title ${author.removeSuffix(" - Topic")}")
        val track = SpotifyMirror.sameSong(title, author, found) ?: return null
        remember(track.id, whole(song.copy(title = title, artist = author)))
        saveMatches()
        return track.id
    }

    private fun loadMatches() {
        val array = JSONArray(matchPrefs().getString(MATCHES, null) ?: prefs.getString(MATCHES, null) ?: return)
        synchronized(matches) {
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                fun text(key: String) = o.optString(key).takeIf { it.isNotBlank() }
                tracksByVideo[o.getString("v")] = o.getString("s")
                matches[o.getString("s")] = whole(Song(
                    videoId = o.getString("v"),
                    title = o.optString("t"),
                    artist = o.optString("a"),
                    thumbnailUrl = text("i"),
                    durationText = text("d"),
                    artistId = text("ai"),
                    albumId = text("li"),
                    albumName = text("ln"),
                ))
            }
        }
    }

    private fun saveMatches() {
        val array = JSONArray()
        synchronized(matches) {
            matches.keys.sorted().forEach { id ->
                val song = matches.getValue(id)
                array.put(
                    JSONObject()
                        .put("s", id).put("v", song.videoId).put("t", song.title).put("a", song.artist)
                        .put("i", song.thumbnailUrl).put("d", song.durationText).put("ai", song.artistId)
                        .put("li", song.albumId).put("ln", song.albumName),
                )
            }
        }
        // A file of their own: they are large, and everything else kept here changes far more often.
        matchPrefs().edit().putString(MATCHES, array.toString()).apply()
        if (prefs.contains(MATCHES)) prefs.edit().remove(MATCHES).apply()
    }

    private fun matchPrefs() = appContext.getSharedPreferences(PREFS + "_matches", Context.MODE_PRIVATE)
}
