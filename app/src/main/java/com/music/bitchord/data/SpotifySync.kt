package com.music.bitchord.data

import android.content.Context
import android.content.SharedPreferences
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

    private lateinit var prefs: SharedPreferences
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncing = Mutex()
    private val sending = Mutex()

    /** Spotify track id to the YouTube song it plays as. */
    private val matches = HashMap<String, Song>()

    /** Tracks YouTube had nothing sure for: asked again only when the app is next opened. */
    private val unfound: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    private val _status = MutableStateFlow<String?>(null)
    val status = _status.asStateFlow()

    /** How far through a sync worth showing, 0 to 1; null when there is none. */
    private val _progress = MutableStateFlow<Float?>(null)
    val progress = _progress.asStateFlow()

    private var turn = 0

    private val _auto = MutableStateFlow(true)
    val auto = _auto.asStateFlow()

    private val signedIn: Boolean get() = AppSettings.spotifySpdcToken.value.isNotBlank()

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _auto.value = prefs.getBoolean(AUTO, true)
        runCatching { loadMatches() }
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
     * Runs for as long as the app is in front. Changes made here go to Spotify
     * within a couple of seconds; changes made there are looked for every
     * [QUICK_MS], and the songs of every playlist every [FULL_MS].
     */
    suspend fun keepInStep() = coroutineScope {
        if (!signedIn || !_auto.value) return@coroutineScope
        launch {
            // A local playlist edited anywhere in the app is noticed here.
            // Never cut off half way: a playlist half made on Spotify would be made again.
            LocalPlaylistStore.playlists.collect {
                delay(1_500)
                step { pushLocal() }
            }
        }
        var lastFull = 0L
        while (true) {
            val full = System.currentTimeMillis() - lastFull >= FULL_MS
            val worked = step { pass(full) }
            if (full && worked) lastFull = System.currentTimeMillis()
            // Spotify asking to be left alone is listened to.
            delay(if (_status.value?.contains("(429)") == true) 5 * 60_000L else QUICK_MS)
        }
    }

    /** The button: syncs everything now. */
    fun syncNow() {
        _progress.value = _progress.value ?: 0f
        scope.launch { step { pass(full = true, show = true) } }
    }

    private fun account(): Int = AppSettings.spotifySpdcToken.value.hashCode()

    /** One piece of syncing at a time, its failure told rather than thrown. */
    private suspend fun step(work: suspend () -> Unit): Boolean = withContext(Dispatchers.IO) {
        if (!signedIn) return@withContext false
        syncing.withLock {
            try {
                // Another sign-in: what the last one had says nothing about this one.
                if (prefs.getInt(ACCOUNT, 0) != account()) {
                    prefs.edit().remove(LIKED_SEEN).remove(PENDING).remove(LINKS).remove(OPS).remove(ALBUMS)
                        .remove(BASELINE).remove(SHOWS).remove(LIKED_HEAD).remove(LIBRARY_SEEN).putInt(ACCOUNT, account()).apply()
                }
                work()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _status.value = "Spotify sync stopped: ${e.message ?: "try again"}"
                false
            } finally {
                _progress.value = null
            }
        }
    }

    private suspend fun pass(full: Boolean, show: Boolean = false) {
        sendPending()
        runOps()
        pushLocal()
        val likedHead = SpotifyLibrary.likedHead()
        val playlists = SpotifyLibrary.playlists()
        val shape = playlists.joinToString("\n") { "${it.id} ${it.name}" }
        val moved = shape != prefs.getString(LIBRARY_SEEN, null)
        val liked = likedHead != prefs.getString(LIKED_HEAD, null)
        var failed = 0
        // The bar is for the first sync and for the button; later looks are quiet.
        val visible = show || prefs.getString(LIBRARY_SEEN, null) == null
        run {
            if (full || moved) dropGone(playlists)
            val wanted = if (full) playlists else {
                val known = prefs.getString(LIBRARY_SEEN, null).orEmpty().lines().toHashSet()
                val changed = playlists.filter {
                    if (it.id == SpotifyLibrary.LIKED_ID) liked else "${it.id} ${it.name}" !in known
                }
                val others = playlists.filter { it.id != SpotifyLibrary.LIKED_ID && it !in changed }
                changed + List(minOf(TURN, others.size)) { others[Math.floorMod(turn++, others.size)] }
            }
            wanted.forEachIndexed { i, playlist ->
                if (visible) {
                    _progress.value = i.toFloat() / wanted.size
                    _status.value = "Syncing ${i + 1} of ${wanted.size}\u2026"
                }
                try {
                    pull(playlist)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                }
            }
        }
        albumsFromSpotify()
        // On its own: a fault here must not hold up the music.
        try {
            showsFromSpotify()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed++
        }
        if (failed == 0) prefs.edit().putString(LIBRARY_SEEN, shape).putString(LIKED_HEAD, likedHead).apply()
        _status.value = if (failed == 0) "Up to date \u00B7 ${playlists.size - 1} playlists and Liked Songs"
        else "Synced, but $failed playlists could not be read. They will be tried again."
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
                    .put("videos", JSONArray(it.videos)).put("tracks", JSONArray(it.tracks)).put("made", it.made),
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
                _status.value = "A playlist change is waiting to reach Spotify: ${e.message ?: "no connection"}"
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
        link.tracks = link.tracks + add - remove
    }

    /** Brings one Spotify playlist's changes here. */
    private suspend fun pull(playlist: SpotifyPlaylist) {
        val tracks = SpotifyLibrary.tracks(playlist.id)
        val liked = playlist.id == SpotifyLibrary.LIKED_ID
        match(tracks)
        if (liked) followLikes(tracks)
        val links = links()
        var targets = links.values.filter { it.sp == playlist.id }
        if (targets.isEmpty()) {
            val key = "local:$PLAYLIST_PREFIX${playlist.id}"
            val link = Link(key, playlist.id, "", emptySet(), emptySet())
            links[key] = link
            targets = listOf(link)
        }
        for (link in targets) {
            val change = SpotifyMirror.changes(link.tracks, tracks.map { it.id })
            val added = change.added.mapNotNull { id -> known(id)?.let { id to it } }
            val gone = change.removed.mapNotNullTo(HashSet()) { known(it)?.videoId }
            val songs = added.map { it.second }.distinctBy { it.videoId }
            val name = if (liked) "Liked Songs (Spotify)" else playlist.name
            if (link.app.startsWith("local:")) {
                val id = link.app.removePrefix("local:")
                val local = LocalPlaylistStore.getPlaylist(id)
                // A copy the listener deleted is on its way off Spotify too; Liked Songs is put back.
                if (local == null && link.name.isNotEmpty() && !liked) continue
                // Nothing matched out of something is a bad connection, not an empty playlist.
                if (local == null && songs.isEmpty() && tracks.isNotEmpty()) continue
                val held = local?.songs.orEmpty().filterNot { it.videoId in gone }
                val next = held + songs.filter { song -> held.none { it.videoId == song.videoId } }
                LocalPlaylistStore.mirror(id, if (liked) name else playlist.name, next)
                link.videos = link.videos - gone + songs.map { it.videoId }
            } else if (!liked) {
                val id = link.app.removePrefix("yt:")
                if (songs.isNotEmpty()) YtMusicRepository.addToPlaylist(id, songs.map { it.videoId }).getOrThrow()
                if (gone.isNotEmpty()) {
                    val entries = YtMusicRepository.playlistEntries("VL$id").getOrThrow()
                        .filter { it.videoId in gone }
                        .mapNotNull { song -> song.setVideoId?.let { it to song.videoId } }
                    if (entries.isNotEmpty()) YtMusicRepository.removeFromPlaylist(id, entries).getOrThrow()
                }
                if (link.name != playlist.name) YtMusicRepository.renamePlaylist(id, playlist.name).getOrThrow()
            }
            link.name = name
            link.tracks = link.tracks - change.removed.toHashSet() + added.map { it.first }
            save(links)
        }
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
                    _status.value = "A change is waiting to reach Spotify: ${e.message ?: "no connection"}"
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
        change.added.forEach { id ->
            val album = byId[id] ?: return@forEach
            if (id in unfound) return@forEach
            val found = YtMusicRepository.search("${album.name} ${album.artist}", SearchFilter.ALBUMS).getOrThrow()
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
            batch.chunked(8).forEach { few ->
                few.map { track ->
                    async {
                        val song = find(track)
                        if (song == null) unfound += track.id else synchronized(matches) { matches[track.id] = song }
                    }
                }.awaitAll()
            }
            saveMatches()
        }
        tracks.mapNotNull { known(it.id) }
    }

    private fun known(trackId: String): Song? = synchronized(matches) { matches[trackId] }

    private fun trackOf(videoId: String): String? =
        synchronized(matches) { matches.entries.firstOrNull { it.value.videoId == videoId }?.key }

    /** Only a sure match: it may be liked on the account. */
    private suspend fun find(track: SpotifyTrack): Song? {
        val query = "${track.title} ${track.artist}".trim()
        // A search that fails is not a song that is missing: it ends this playlist's turn.
        val found = YtMusicRepository.search(query, SearchFilter.SONGS).getOrThrow()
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
    private suspend fun followLikes(tracks: List<SpotifyTrack>) {
        val before = prefs.getStringSet(LIKED_SEEN, null).orEmpty().toSet()
        val change = SpotifyMirror.changes(before, tracks.map { it.id })
        val seen = HashSet(before)
        // Noted before anything is changed here, so that it is not sent straight back.
        seen -= change.removed.toHashSet()
        seen += tracks.map { it.id }
        prefs.edit().putStringSet(LIKED_SEEN, HashSet(seen)).apply()
        change.removed.forEach { id -> known(id)?.let { rateHere(it.videoId, LikeStatus.INDIFFERENT) } }
        // Oldest first, as they were liked there.
        change.added.asReversed().forEach { id ->
            val song = known(id)
            if (song == null) {
                // Not found on YouTube yet: leave it new, to be tried next time.
                seen -= id
            } else {
                rateHere(song.videoId, LikeStatus.LIKE)
            }
        }
        prefs.edit().putStringSet(LIKED_SEEN, HashSet(seen)).apply()
    }

    private suspend fun rateHere(videoId: String, status: LikeStatus) {
        val now = LikeState.overrides.value[videoId]
        if (now == status || (status != LikeStatus.LIKE && now != LikeStatus.LIKE)) return
        LikeState.set(videoId, status)
        // Fails quietly when signed out of YouTube: the like is still kept on the phone.
        YtMusicRepository.rate(videoId, status)
        delay(300)
    }

    /** Here to Spotify: a heart tapped in the app is noted, then sent. */
    private fun rated(videoId: String, status: LikeStatus) {
        if (!signedIn || !_auto.value) return
        val liked = status == LikeStatus.LIKE
        val id = synchronized(matches) { matches.entries.firstOrNull { it.value.videoId == videoId }?.key }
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
                    val seen = HashSet(prefs.getStringSet(LIKED_SEEN, null).orEmpty())
                    if (liked) seen += id else seen -= id
                    prefs.edit().putStringSet(LIKED_SEEN, seen).apply()
                }
                editPending { if (it.optBoolean(videoId) == liked) it.remove(videoId) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _status.value = "A like is waiting to reach Spotify: ${e.message ?: "no connection"}"
            }
        }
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
        synchronized(matches) { matches[track.id] = song.copy(title = title, artist = author) }
        saveMatches()
        return track.id
    }

    private fun loadMatches() {
        val array = JSONArray(prefs.getString(MATCHES, null) ?: return)
        synchronized(matches) {
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                fun text(key: String) = o.optString(key).takeIf { it.isNotBlank() }
                matches[o.getString("s")] = Song(
                    videoId = o.getString("v"),
                    title = o.optString("t"),
                    artist = o.optString("a"),
                    thumbnailUrl = text("i"),
                    durationText = text("d"),
                    artistId = text("ai"),
                    albumId = text("li"),
                    albumName = text("ln"),
                )
            }
        }
    }

    private fun saveMatches() {
        val array = JSONArray()
        synchronized(matches) {
            matches.forEach { (id, song) ->
                array.put(
                    JSONObject()
                        .put("s", id).put("v", song.videoId).put("t", song.title).put("a", song.artist)
                        .put("i", song.thumbnailUrl).put("d", song.durationText).put("ai", song.artistId)
                        .put("li", song.albumId).put("ln", song.albumName),
                )
            }
        }
        prefs.edit().putString(MATCHES, array.toString()).apply()
    }
}
