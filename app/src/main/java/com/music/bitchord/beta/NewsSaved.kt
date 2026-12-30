package com.music.bitchord.beta

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** The stories kept as favourites, the latest first. */
object NewsSaved {
    internal val all = mutableStateListOf<Story>()

    /** Stories on snippet cards, so one can be kept by its address. */
    internal val cards = ConcurrentHashMap<String, Story>()
    private var loaded = false

    private fun file(context: Context) = File(context.filesDir, "news_favourites.json")

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            val rows = JSONArray(file(context).readText())
            for (i in 0 until rows.length()) rows.getJSONObject(i).let { o ->
                all.add(
                    Story(o.getString("title"), o.getString("link"), o.getString("source"), o.optString("about"),
                        o.optString("image").ifEmpty { null }, o.optLong("published"), o.optString("body")),
                )
            }
        }
    }

    fun has(link: String) = all.any { it.link == link }

    /** Returns true when the story is now kept. */
    fun toggle(context: Context, link: String): Boolean {
        load(context)
        val on = !all.removeAll { it.link == link }
        if (on) cards[link]?.let { all.add(0, it) } ?: return false
        val rows = JSONArray()
        all.forEach {
            rows.put(JSONObject().put("title", it.title).put("link", it.link).put("source", it.source)
                .put("about", it.about).put("image", it.image.orEmpty()).put("published", it.at).put("body", it.body))
        }
        runCatching { file(context).writeText(rows.toString()) }
        return on
    }
}
