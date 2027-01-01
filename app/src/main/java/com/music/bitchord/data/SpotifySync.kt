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
import kotlinx.coroutines.CancellationException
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
 * Playlists and Liked Songs come over and follow what changes on Spotify, and a
 * song liked or unliked here is liked or unliked there.
 */
object SpotifySync {
    private const val PREFS = "audiomix_spotify_sync"
    private const val AUTO = "auto"
    private const val ACCOUNT = "account"
    private const val LAST = "last"
    private const val MATCHES = "matches"
    private const val LIKED_SEEN = "liked_seen"
    private const val PENDING = "pending"
    private const val PLAYLIST_PREFIX = "spotify_"
    private const val EVERY_MS = 15 * 60_000L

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

    private val _auto = MutableStateFlow(true)
    val auto = _auto.asStateFlow()

    private val signedIn: Boolean get() = AppSettings.spotifySpdcToken.value.isNotBlank()

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _auto.value = prefs.getBoolean(AUTO, true)
        runCatching { loadMatches() }
        LikeState.onRated = ::rated
    }

    fun setAuto(on: Boolean) {
        _auto.value = on
        prefs.edit().putBoolean(AUTO, on).apply()
        if (on) scope.launch { sync() }
    }

    /** Called while the app is in front: syncs when it is time to. */
    suspend fun syncIfDue() {
        if (!signedIn || !_auto.value) return
        val newAccount = prefs.getInt(ACCOUNT, 0) != account()
        if (newAccount || System.currentTimeMillis() - prefs.getLong(LAST, 0L) >= EVERY_MS) sync()
    }

    /** The button: syncs now, whether or not it is time. */
    fun syncNow() {
        scope.launch { sync() }
    }

    private fun account(): Int = AppSettings.spotifySpdcToken.value.hashCode()

    private suspend fun sync() = withContext(Dispatchers.IO) {
        if (!signedIn || !syncing.tryLock()) return@withContext
        try {
            // Another sign-in: what the last one liked says nothing about this one.
            if (prefs.getInt(ACCOUNT, 0) != account()) {
                prefs.edit().remove(LIKED_SEEN).remove(PENDING).putInt(ACCOUNT, account()).apply()
            }
            sendPending()
            _status.value = "Syncing with Spotify\u2026"
            val playlists = SpotifyLibrary.playlists()
            var failed = 0
            playlists.forEachIndexed { i, playlist ->
                _status.value = "Syncing ${i + 1} of ${playlists.size}: ${playlist.name}\u2026"
                try {
                    val tracks = SpotifyLibrary.tracks(playlist.id)
                    val liked = playlist.id == SpotifyLibrary.LIKED_ID
                    val songs = match(tracks)
                    // Nothing matched out of something is a bad connection, not an emptied list.
                    if (songs.isNotEmpty() || tracks.isEmpty()) {
                        LocalPlaylistStore.mirror(
                            PLAYLIST_PREFIX + playlist.id,
                            if (liked) "Liked Songs (Spotify)" else playlist.name,
                            songs.distinctBy { it.videoId },
                        )
                    }
                    if (liked) followLikes(tracks)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                }
            }
            // Playlists deleted or unfollowed on Spotify go here too.
            val kept = playlists.mapTo(HashSet()) { PLAYLIST_PREFIX + it.id }
            // Not on an answer with no playlists at all, which is more likely a bad one.
            if (playlists.size > 1) LocalPlaylistStore.playlists.value
                .filter { it.id.startsWith(PLAYLIST_PREFIX) && it.id !in kept }
                .forEach { LocalPlaylistStore.deletePlaylist(it.id) }
            prefs.edit().putLong(LAST, System.currentTimeMillis()).apply()
            _status.value = if (failed == 0) "Up to date \u00B7 ${playlists.size - 1} playlists and Liked Songs"
            else "Synced, but $failed playlists could not be read. They will be tried again."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _status.value = "Spotify sync stopped: ${e.message ?: "try again"}"
        } finally {
            syncing.unlock()
        }
    }

    /** The YouTube songs for [tracks]; only songs not met before are searched for. */
    private suspend fun match(tracks: List<SpotifyTrack>): List<Song> = coroutineScope {
        tracks.filter { known(it.id) == null && it.id !in unfound }.distinctBy { it.id }.chunked(24).forEach { batch ->
            batch.chunked(4).forEach { few ->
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

    /** Only a sure match: it may be liked on the account. */
    private suspend fun find(track: SpotifyTrack): Song? {
        val query = "${track.title} ${track.artist}".trim()
        // A search that fails is not a song that is missing: it ends this playlist's turn.
        val found = YtMusicRepository.search(query, SearchFilter.SONGS).getOrThrow()
            .filterIsInstance<SearchResult.Track>()?.map { it.song }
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
            delay(3_000)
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
                val id = spotifyId(videoId)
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

    /** The Spotify track a YouTube song is, or null when Spotify has no sure match. */
    private suspend fun spotifyId(videoId: String): String? {
        synchronized(matches) { matches.entries.firstOrNull { it.value.videoId == videoId }?.key }?.let { return it }
        // A file on the phone has no YouTube id to look up.
        if (!Regex("[A-Za-z0-9_-]{11}").matches(videoId)) return null
        val request = Request.Builder()
            .url("https://www.youtube.com/oembed?format=json&url=https://www.youtube.com/watch?v=$videoId")
            .build()
        val (title, author) = Http.client.newCall(request).execute().use { response ->
            if (response.code in 400..499) return null
            check(response.isSuccessful) { "YouTube answered ${response.code}" }
            val body = JSONObject(response.body?.string().orEmpty())
            body.optString("title") to body.optString("author_name")
        }
        val found = SpotifyLibrary.search("$title ${author.removeSuffix(" - Topic")}")
        val track = SpotifyMirror.sameSong(title, author, found) ?: return null
        synchronized(matches) { matches[track.id] = Song(videoId = videoId, title = title, artist = author, thumbnailUrl = null) }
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
