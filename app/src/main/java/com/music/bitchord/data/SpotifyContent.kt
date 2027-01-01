package com.music.bitchord.data

import android.content.Context
import android.content.SharedPreferences
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.isUnresolvedSpotify
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.spotify.LocalPlaylistStore
import com.music.bitchord.data.spotify.SPOTIFY_PAGE_PREFIX
import com.music.bitchord.data.spotify.SpotifyLibrary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Audiomix: "Use Spotify content". Off unless switched on. The app keeps its own
 * layout; what fills Home comes from the Spotify account.
 */
object SpotifyContent {
    private const val ON = "on"
    private const val KEPT = "shelves"

    const val ALBUM_PREFIX = "spotify:album:"
    const val ARTIST_PREFIX = "spotify:artist:"

    private lateinit var prefs: SharedPreferences
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _on = MutableStateFlow(false)
    val on = _on.asStateFlow()

    private val _shelves = MutableStateFlow<List<HomeShelf>>(emptyList())
    val shelves = _shelves.asStateFlow()

    private var loadedAt = 0L

    fun init(context: Context) {
        prefs = context.getSharedPreferences("audiomix_spotify_content", Context.MODE_PRIVATE)
        // The switch is gone from Settings: the app shows its own content, whatever was set before.
        _on.value = false
        runCatching { _shelves.value = read(prefs.getString(KEPT, null) ?: "[]") }
    }

    fun set(on: Boolean) {
        _on.value = on
        prefs.edit().putBoolean(ON, on).apply()
        if (on) refresh(force = true)
    }

    /** Fetches Spotify's Home again, at most every ten minutes unless [force]d. */
    fun refresh(force: Boolean = false) {
        if (!_on.value || AppSettings.spotifySpdcToken.value.isBlank()) return
        if (!force && System.currentTimeMillis() - loadedAt < 10 * 60_000L) return
        loadedAt = System.currentTimeMillis()
        scope.launch {
            try {
                val home = SpotifyLibrary.home().map { shelf ->
                    HomeShelf(
                        shelf.title,
                        shelf.cards.map { card ->
                            val prefix = when (card.kind) {
                                "album" -> ALBUM_PREFIX
                                "artist" -> ARTIST_PREFIX
                                else -> SPOTIFY_PAGE_PREFIX
                            }
                            ShelfItem(card.title, card.subtitle, card.imageUrl, null, prefix + card.id)
                        },
                    )
                }
                val playlists = SpotifyLibrary.playlists()
                val albums = runCatching { SpotifyLibrary.albums() }.getOrDefault(emptyList())
                val own = listOf(
                    HomeShelf(
                        "Your playlists",
                        playlists.map { ShelfItem(it.name, it.owner.orEmpty(), it.imageUrl, null, SPOTIFY_PAGE_PREFIX + it.id) },
                    ),
                    HomeShelf(
                        "Your albums",
                        albums.map { ShelfItem(it.name, it.artist, it.imageUrl, null, ALBUM_PREFIX + it.id) },
                    ),
                ).filter { it.items.isNotEmpty() }
                val all = (home + own).distinctBy { it.title.lowercase() }
                if (all.isNotEmpty()) {
                    _shelves.value = all
                    prefs.edit().putString(KEPT, write(all)).apply()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // What was fetched before stays up; asked again next time.
                loadedAt = 0L
            }
        }
    }

    /** What Home shows: the liked songs first, as songs, then Spotify's rows. */
    fun home(fetched: List<HomeShelf>): List<HomeShelf> {
        val liked = likedSongs()
        if (liked.isEmpty()) return fetched
        val row = HomeShelf(
            "Your Liked Songs",
            liked.take(20).map { ShelfItem(it.title, it.artist, it.thumbnailUrl, it.videoId, null) },
        )
        return listOf(row) + fetched
    }

    /** The Spotify Liked Songs, as the songs they play as here. */
    fun likedSongs() = LocalPlaylistStore.playlists.value.firstOrNull { it.id == "spotify_liked" }?.songs.orEmpty()
        .filterNot { it.isUnresolvedSpotify }

    private fun write(shelves: List<HomeShelf>): String {
        val array = JSONArray()
        shelves.forEach { shelf ->
            val items = JSONArray()
            shelf.items.forEach {
                items.put(JSONObject().put("t", it.title).put("s", it.subtitle).put("i", it.thumbnailUrl).put("b", it.browseId))
            }
            array.put(JSONObject().put("title", shelf.title).put("items", items))
        }
        return array.toString()
    }

    private fun read(text: String): List<HomeShelf> {
        val array = JSONArray(text)
        return (0 until array.length()).map { i ->
            val shelf = array.getJSONObject(i)
            val items = shelf.getJSONArray("items")
            HomeShelf(
                shelf.getString("title"),
                (0 until items.length()).map { j ->
                    val o = items.getJSONObject(j)
                    ShelfItem(o.optString("t"), o.optString("s"), o.optString("i").takeIf { it.isNotBlank() }, null, o.optString("b"))
                },
            )
        }
    }
}
