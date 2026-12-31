package com.music.bitchord.beta

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A piece of a story the reader marked, with its colour and any note. */
internal data class Mark(val story: Story, val text: String, val color: Int, val note: String, val at: Long, val paragraph: Int, val start: Int, val style: Int = 0)

/** The reader's highlights, kept on the phone. */
internal object Marks {
    // Soft orange, sage, sky, mauve and grey; [order] is how they are laid out to choose from.
    val colors = listOf(Color(0xFFE39A62), Color(0xFFA9B46A), Color(0xFF7FB8E6), Color(0xFFD191B4), Color(0xFFA9ABB8))
    val order = listOf(1, 0, 3, 4, 2)
    fun color(index: Int) = colors[index.coerceIn(0, colors.lastIndex)]

    /** The colour and line style last chosen, used by the next highlight. */
    var lastColor = 1
    var lastStyle = 0
    val all = mutableStateListOf<Mark>()
    private var loaded = false

    private fun file(context: Context) = File(context.filesDir, "news_highlights.json")

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            val rows = JSONArray(file(context).readText())
            for (i in 0 until rows.length()) rows.getJSONObject(i).let { o ->
                val story = Story(o.getString("title"), o.getString("link"), o.getString("source"), o.optString("about"),
                    o.optString("image").ifEmpty { null }, o.optLong("published"), o.optString("body"))
                all.add(Mark(story, o.getString("text"), o.optInt("color"), o.optString("note"), o.optLong("at"), o.optInt("paragraph"), o.optInt("start"), o.optInt("style")))
            }
        }
    }

    private fun save(context: Context) {
        val rows = JSONArray()
        all.forEach {
            rows.put(JSONObject().put("title", it.story.title).put("link", it.story.link).put("source", it.story.source)
                .put("about", it.story.about).put("image", it.story.image.orEmpty()).put("published", it.story.at).put("body", it.story.body)
                .put("text", it.text).put("color", it.color).put("note", it.note).put("at", it.at).put("paragraph", it.paragraph).put("start", it.start).put("style", it.style))
        }
        runCatching { file(context).writeText(rows.toString()) }
    }

    /** Where [mark] sits in [paragraph], or null when it was not made there. */
    fun place(paragraph: String, mark: Mark): IntRange? {
        val at = when {
            paragraph.hashCode() == mark.paragraph && paragraph.startsWith(mark.text, mark.start) -> mark.start
            // A publisher may have edited the story since; only a long passage is safe to look for.
            mark.text.length >= 40 -> paragraph.indexOf(mark.text)
            else -> -1
        }
        return if (at < 0) null else at until at + mark.text.length
    }

    /** The marks of this story that touch [from]..[to] of [paragraph]. */
    fun over(link: String, paragraph: String, from: Int, to: Int): List<Mark> =
        all.filter { m -> m.story.link == link && place(paragraph, m)?.let { it.first < to && it.last >= from } == true }

    fun put(context: Context, story: Story, paragraph: String, from: Int, to: Int, color: Int, note: String? = null, style: Int = lastStyle) {
        val old = over(story.link, paragraph, from, to)
        val kept = note ?: old.firstOrNull { it.note.isNotBlank() }?.note.orEmpty()
        all.removeAll(old)
        all.add(0, Mark(story, paragraph.substring(from, to), color, kept, System.currentTimeMillis(), paragraph.hashCode(), from, style))
        lastColor = color
        lastStyle = style
        save(context)
    }

    fun remove(context: Context, marks: List<Mark>) {
        all.removeAll(marks)
        save(context)
    }
}
