package com.music.bitchord.data

import android.content.Context
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Artist, album and playlist pages kept on the phone, so they open at once, even the first
 * time after the app starts. What is kept is only what is drawn; the page is still asked
 * for again behind it.
 */
object PageStore {
    private const val KEEP = 200
    private const val FRESH_MS = 24 * 60 * 60 * 1000L

    private fun folder(context: Context) = File(context.filesDir, "pages").apply { mkdirs() }
    private fun file(context: Context, browseId: String) =
        File(folder(context), browseId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(120) + ".json")

    fun isFresh(context: Context, browseId: String): Boolean =
        System.currentTimeMillis() - file(context, browseId).lastModified() < FRESH_MS

    fun save(context: Context, page: DetailPage) {
        val songs = (page.songs as? UiState.Success)?.data ?: return
        runCatching {
            val json = JSONObject()
                .put("id", page.browseId).put("title", page.title).put("subtitle", page.subtitle)
                .put("art", page.thumbnailUrl).put("type", page.type.name).put("about", page.description)
                .put("subscribers", page.subscriberCountText).put("listeners", page.monthlyListenerCount)
                .put("songs", songs(songs.take(200))).put("suggested", songs(page.suggestedSongs.take(20)))
                .put("sections", JSONArray(page.sections.map { shelf ->
                    JSONObject().put("title", shelf.title).put("subtitle", shelf.subtitle).put("layout", shelf.layout.name)
                        .put("more", shelf.moreBrowseId).put("params", shelf.moreParams)
                        .put("items", JSONArray(shelf.items.take(30).map { item ->
                            JSONObject().put("title", item.title).put("subtitle", item.subtitle).put("art", item.thumbnailUrl)
                                .put("video", item.videoId).put("browse", item.browseId).put("isVideo", item.isVideo)
                        }))
                }))
            file(context, page.browseId).writeText(json.toString())
            folder(context).listFiles()?.takeIf { it.size > KEEP }
                ?.sortedBy { it.lastModified() }?.take(20)?.forEach { it.delete() }
        }
    }

    /** A row of cards kept beside a page, such as an artist's playlists; the new one replaces the old. */
    fun saveRow(context: Context, key: String, items: List<ShelfItem>) {
        runCatching {
            file(context, "row_$key").writeText(
                JSONArray(items.take(30).map { item ->
                    JSONObject().put("title", item.title).put("subtitle", item.subtitle).put("art", item.thumbnailUrl).put("browse", item.browseId)
                }).toString(),
            )
        }
    }

    fun loadRow(context: Context, key: String): List<ShelfItem>? = runCatching {
        val saved = file(context, "row_$key").takeIf { it.exists() } ?: return null
        JSONArray(saved.readText()).objects().map {
            ShelfItem(it.optString("title"), it.optString("subtitle"), it.text("art"), null, it.text("browse"))
        }
    }.getOrNull()

    fun load(context: Context, browseId: String): DetailPage? = runCatching {
        val saved = file(context, browseId).takeIf { it.exists() } ?: return null
        val json = JSONObject(saved.readText())
        DetailPage(
            browseId = browseId,
            title = json.optString("title"),
            subtitle = json.optString("subtitle"),
            thumbnailUrl = json.text("art"),
            songs = UiState.Success(songs(json.getJSONArray("songs"))),
            type = BrowseType.valueOf(json.getString("type")),
            suggestedSongs = songs(json.getJSONArray("suggested")),
            sections = json.getJSONArray("sections").objects().map { shelf ->
                HomeShelf(
                    title = shelf.optString("title"),
                    subtitle = shelf.optString("subtitle"),
                    layout = ShelfLayout.valueOf(shelf.getString("layout")),
                    moreBrowseId = shelf.text("more"),
                    moreParams = shelf.text("params"),
                    items = shelf.getJSONArray("items").objects().map { item ->
                        ShelfItem(
                            title = item.optString("title"), subtitle = item.optString("subtitle"),
                            thumbnailUrl = item.text("art"), videoId = item.text("video"), browseId = item.text("browse"),
                            isVideo = item.optBoolean("isVideo"),
                        )
                    },
                )
            },
            description = json.text("about"),
            subscriberCountText = json.text("subscribers"),
            monthlyListenerCount = json.text("listeners"),
        )
    }.getOrNull()

    private fun songs(list: List<Song>) = JSONArray(list.map { s ->
        JSONObject().put("video", s.videoId).put("title", s.title).put("artist", s.artist).put("art", s.thumbnailUrl)
            .put("length", s.durationText).put("artistId", s.artistId).put("albumId", s.albumId).put("album", s.albumName)
            .put("isVideo", s.isVideo).put("entry", s.setVideoId).put("plays", s.plays)
    })

    private fun songs(array: JSONArray) = array.objects().map { s ->
        Song(
            videoId = s.getString("video"), title = s.optString("title"), artist = s.optString("artist"),
            thumbnailUrl = s.text("art"), durationText = s.text("length"), artistId = s.text("artistId"),
            albumId = s.text("albumId"), albumName = s.text("album"), isVideo = s.optBoolean("isVideo"),
            setVideoId = s.text("entry"), plays = s.text("plays"),
        )
    }

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    private fun JSONObject.text(key: String): String? = if (has(key) && !isNull(key)) getString(key) else null
}
