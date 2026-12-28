package com.music.bitchord.beta

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.music.bitchord.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** How News looks, and what has been read or passed over. All of it is remembered. */
internal object NewsLook {
    val layouts = listOf("Big pictures", "Small pictures")
    val sizes = listOf("Small" to 0.9f, "Normal" to 1f, "Large" to 1.15f, "Very large" to 1.3f)
    val fonts = listOf("App" to 0, "Manrope" to R.font.prism_manrope, "Serif" to R.font.prism_fraunces,
        "Easy read" to R.font.prism_atkinson_hyperlegible_next, "Rounded" to R.font.prism_nunito, "Outfit" to R.font.prism_outfit)
    val papers = listOf("Same as app", "Light", "Dim", "Black")

    var layout by mutableStateOf(0)
        private set
    var size by mutableStateOf(1)
        private set
    var font by mutableStateOf(0)
        private set
    var paper by mutableStateOf(0)
        private set

    val scale: Float get() = sizes[size].second

    /** Read stories, the latest first. */
    val read = mutableStateListOf<Story>()

    /** How many refreshes have moved past each story; the more, the lower it sits. */
    private val passed = HashMap<String, Int>()
    private var loaded = false

    private fun prefs(context: Context) = context.getSharedPreferences("audiomix_news", Context.MODE_PRIVATE)
    private fun readFile(context: Context) = File(context.filesDir, "news_read.json")

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(context)
        layout = p.getInt("layout", 0).coerceIn(layouts.indices)
        size = p.getInt("size", 1).coerceIn(sizes.indices)
        font = p.getInt("font", 0).coerceIn(fonts.indices)
        paper = p.getInt("paper", 0).coerceIn(papers.indices)
        runCatching {
            val rows = JSONArray(readFile(context).readText())
            for (i in 0 until rows.length()) rows.getJSONObject(i).let { o ->
                read.add(Story(o.getString("title"), o.getString("link"), o.getString("source"), o.optString("about"),
                    o.optString("image").ifEmpty { null }, o.optLong("at"), o.optString("body")))
            }
        }
    }

    fun setLayout(context: Context, i: Int) { layout = i; prefs(context).edit().putInt("layout", i).apply() }
    fun setSize(context: Context, i: Int) { size = i; prefs(context).edit().putInt("size", i).apply() }
    fun setFont(context: Context, i: Int) { font = i; prefs(context).edit().putInt("font", i).apply() }
    fun setPaper(context: Context, i: Int) { paper = i; prefs(context).edit().putInt("paper", i).apply() }

    fun isRead(link: String) = read.any { it.link == link }

    fun markRead(context: Context, story: Story) {
        if (isRead(story.link)) return
        read.add(0, story)
        while (read.size > 150) read.removeAt(read.lastIndex)
        val rows = JSONArray()
        read.forEach {
            rows.put(JSONObject().put("title", it.title).put("link", it.link).put("source", it.source).put("about", it.about)
                .put("image", it.image.orEmpty()).put("at", it.at).put("body", it.body))
        }
        runCatching { readFile(context).writeText(rows.toString()) }
    }

    /** Stories not yet moved past come first, newest at the top. */
    fun order(stories: List<Story>): List<Story> = stories.sortedWith(compareBy<Story> { passed[it.link] ?: 0 }.thenByDescending { it.at })

    fun pass(stories: List<Story>) = stories.forEach { passed[it.link] = (passed[it.link] ?: 0) + 1 }

    @OptIn(ExperimentalTextApi::class)
    fun family(i: Int): FontFamily? = fonts[i].second.takeIf { it != 0 }?.let { res ->
        FontFamily(listOf(400, 500, 600, 700, 800).map { Font(res, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })
    }
}
