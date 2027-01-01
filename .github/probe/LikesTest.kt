package com.music.bitchord

import android.app.Application
import android.os.Looper
import org.robolectric.RuntimeEnvironment
import com.music.bitchord.data.SpotifySync
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.spotify.LocalPlaylistStore
import com.music.bitchord.data.spotify.SpotifyLibrary
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LikesTest {
    private val liked = java.util.concurrent.CopyOnWriteArrayList<Pair<String, String>>()
    @Volatile private var oldRefused = true
    private val start = System.currentTimeMillis()
    private fun say(s: String) = println("T+${(System.currentTimeMillis() - start) / 1000}s $s")

    private fun server(op: String, variables: JsonObject): String {
        if (op.contains("LibraryTracks", true)) {
            val offset = variables["offset"]?.jsonPrimitive?.int ?: 0
            val limit = variables["limit"]?.jsonPrimitive?.int ?: 50
            val items = liked.drop(offset).take(limit).joinToString(",") { (id, title) ->
                """{"track":{"_uri":"spotify:track:$id","data":{"name":"$title","artists":{"items":[{"profile":{"name":"Band"}}]},"albumOfTrack":{"name":"LP","coverArt":{"sources":[{"url":"https://x/$id.jpg"}]}},"duration":{"totalMilliseconds":200000}}}}"""
            }
            return """{"data":{"me":{"library":{"tracks":{"totalCount":${liked.size},"items":[$items]}}}}}"""
        }
        if (op == "libraryV3") {
            val offset = variables["offset"]?.jsonPrimitive?.int ?: 0
            val kind = variables["filters"].toString()
            val all = if (kind.contains("Albums")) {
                (1..80).map { """{"item":{"_uri":"spotify:album:al$it","data":{"__typename":"Album","name":"Disc $it","artists":{"items":[{"profile":{"name":"Band"}}]}}}}""" }
            } else if (kind.contains("Playlists")) {
                (1..12).map { """{"item":{"__typename":"PlaylistResponseWrapper","_uri":"spotify:playlist:pl$it","data":{"__typename":"Playlist","name":"Mix $it"}}}""" }
            } else emptyList()
            val items = all.drop(offset).take(50).joinToString(",")
            return """{"data":{"me":{"libraryV3":{"totalCount":${all.size},"items":[$items]}}}}"""
        }
        if (op == "fetchPlaylist") {
            val list = variables["uri"]!!.jsonPrimitive.contentOrNull!!.substringAfterLast(":")
            val items = (1..60).joinToString(",") { """{"uid":"u$it","itemV2":{"data":{"name":"Deep $list $it","uri":"spotify:track:$list$it","artists":{"items":[{"profile":{"name":"Band"}}]},"duration":{"totalMilliseconds":200000}}}}}""" }
            return """{"data":{"playlistV2":{"content":{"totalCount":60,"items":[$items]}}}}"""
        }
        return """{"data":{}}"""
    }

    private fun search(query: String): Result<List<SearchResult>> {
        // A phone on a slow line.
        Thread.sleep(3_000)
        if (query.startsWith("Disc")) return Result.success(emptyList())
        if (oldRefused && query.startsWith("Old")) {
            return Result.failure(IllegalStateException("https://music.youtube.com/youtubei/v1/search invalid: 403"))
        }
        val title = query.removeSuffix(" Band")
        val id = "v" + title.filter { it.isLetterOrDigit() }.padStart(10, '0')
        return Result.success(listOf(SearchResult.Track(Song(id, title, "Band", "https://y/$id.jpg", "3:20"))))
    }

    private fun top() = SpotifySync.likedInOrder(emptyList())?.take(3)?.map { it.title }.orEmpty()

    private fun until(what: String, seconds: Int, done: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000
        val from = System.currentTimeMillis()
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (done()) return say("OK $what after ${(System.currentTimeMillis() - from) / 1000}s")
            Thread.sleep(250)
        }
        say("FAIL $what: top=${top()} status=${SpotifySync.status.value}")
        assertTrue(what, false)
    }

    @Test
    fun likesMadeOnSpotifyArrive() {
        val context = RuntimeEnvironment.getApplication()
        (1..150).forEach { liked.add("old%03d".format(it) to "Old $it") }
        SpotifyLibrary.testServer = ::server
        SpotifyLibrary.auth = SpotifyLibrary.Auth { SpotifyLibrary.Tokens("t", null) }
        YtMusicRepository.testSearch = ::search
        AppSettings.spotifySpdcToken.value = "test"
        LocalPlaylistStore.init(context)
        SpotifySync.init(context)
        until("first sync brings the list", 120) {
            (LocalPlaylistStore.getPlaylist("spotify_liked")?.songs?.size ?: 0) >= 150
        }
        val problems = mutableListOf<String>()
        fun check(what: String, seconds: Int, done: () -> Boolean) {
            try { until(what, seconds, done) } catch (e: AssertionError) { problems.add(what) }
        }
        Thread.sleep(8_000)
        liked.add(0, "new1" to "New One")
        check("first new like is on top", 45) { top().firstOrNull() == "New One" }
        SpotifySync.refresh()
        check("Refreshing goes away within 20s", 20) { SpotifySync.status.value != "Refreshing" }
        say("status=${SpotifySync.status.value}")
        liked.add(0, "new2" to "New Two")
        check("second new like is on top", 45) { top().take(2) == listOf("New Two", "New One") }
        Thread.sleep(60_000)
        liked.add(0, "new3" to "New Three")
        check("third new like is on top a minute later", 45) { top().firstOrNull() == "New Three" }
        say("status=${SpotifySync.status.value}")
        assertTrue(problems.toString(), problems.isEmpty())
    }
}
