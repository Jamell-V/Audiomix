package com.flashpoint.news

import com.flashpoint.news.R

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** How News looks, and what has been read or passed over. All of it is remembered. */
internal object NewsLook {
    val layouts = listOf("Big pictures", "Small pictures")
    const val SMALLEST = 0.85f
    const val LARGEST = 1.6f
    val fonts = listOf("App" to 0, "Manrope" to R.font.prism_manrope, "Serif" to R.font.prism_fraunces,
        "Easy read" to R.font.prism_atkinson_hyperlegible_next, "Rounded" to R.font.prism_nunito, "Outfit" to R.font.prism_outfit,
        "Times" to R.font.news_gelasio, "BBC style" to R.font.news_source_sans, "Bitter" to R.font.news_bitter)
    private const val TIMES = 6
    private val slanted = mapOf(
        R.font.news_gelasio to R.font.news_gelasio_italic, R.font.news_source_sans to R.font.news_source_sans_italic,
        R.font.news_bitter to R.font.news_bitter_italic,
    )
    val papers = listOf("Same as app", "Light", "Dim", "Black", "White")

    var layout by mutableStateOf(0)
        private set
    var scale by mutableStateOf(1f)
        private set
    var font by mutableStateOf(0)
        private set
    var paper by mutableStateOf(0)
        private set
    /** Article text in bold, only when the reader asks for it. */
    var bold by mutableStateOf(false)
        private set

    /** Read stories, the latest first. */
    val read = mutableStateListOf<Story>()

    /** How many refreshes have moved past each story; the more, the lower it sits. */
    private val passed = HashMap<String, Int>()
    private var loaded = false

    private fun prefs(context: Context) = context.getSharedPreferences("flashpoint_news", Context.MODE_PRIVATE)
    private fun readFile(context: Context) = File(context.filesDir, "news_read.json")

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(context)
        layout = p.getInt("layout", 0).coerceIn(layouts.indices)
        // Sizes chosen before the slider carry over.
        scale = p.getFloat("scale", listOf(0.9f, 1f, 1.15f, 1.3f).getOrElse(p.getInt("size", 1)) { 1f }).coerceIn(SMALLEST, LARGEST)
        bold = p.getBoolean("bold", false)
        font = p.getInt("font", TIMES).coerceIn(fonts.indices)
        paper = 0
        runCatching {
            val rows = JSONArray(p.getString("votes", "[]"))
            for (i in 0 until rows.length()) rows.getJSONObject(i).let { o ->
                votes.add(Vote(o.getString("link"), o.getInt("value"), o.getString("source"), o.getString("words").split(' ').toSet()))
            }
        }
        runCatching {
            val rows = JSONArray(readFile(context).readText())
            for (i in 0 until rows.length()) rows.getJSONObject(i).let { o ->
                read.add(Story(o.getString("title"), o.getString("link"), o.getString("source"), o.optString("about"),
                    o.optString("image").ifEmpty { null }, o.optLong("at"), o.optString("body")))
            }
        }
    }

    fun setLayout(context: Context, i: Int) { layout = i; prefs(context).edit().putInt("layout", i).apply() }
    fun setScale(context: Context, to: Float) {
        scale = to.coerceIn(SMALLEST, LARGEST)
        prefs(context).edit().putFloat("scale", scale).apply()
    }
    fun setFont(context: Context, i: Int) { font = i; prefs(context).edit().putInt("font", i).apply() }
    fun setBold(context: Context, on: Boolean) { bold = on; prefs(context).edit().putBoolean("bold", on).apply() }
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

    /** A liked (1) or disliked (-1) story: its agency and the telling words of its title. */
    private class Vote(val link: String, val value: Int, val source: String, val words: Set<String>)

    private val votes = mutableStateListOf<Vote>()
    private val dull = setOf("this", "that", "with", "from", "have", "will", "says", "said", "after", "over", "into", "what", "when",
        "about", "more", "than", "they", "their", "first", "could", "would", "amid", "year", "years", "news", "back", "just")

    private fun words(title: String) = title.lowercase().split(Regex("[^\\p{L}]+")).filter { it.length > 3 && it !in dull }.toSet()

    fun vote(link: String): Int = votes.firstOrNull { it.link == link }?.value ?: 0

    /** Tapping the same choice again takes it back. */
    fun setVote(context: Context, story: Story, value: Int) {
        val had = vote(story.link)
        votes.removeAll { it.link == story.link }
        if (had != value) votes.add(0, Vote(story.link, value, story.source, words(story.title)))
        while (votes.size > 300) votes.removeAt(votes.lastIndex)
        val rows = JSONArray()
        votes.forEach { rows.put(JSONObject().put("link", it.link).put("value", it.value).put("source", it.source).put("words", it.words.joinToString(" "))) }
        prefs(context).edit().putString("votes", rows.toString()).apply()
    }

    /** How much a story is like what was liked (above 0) or disliked (below 0). */
    private fun taste(story: Story): Float {
        if (votes.isEmpty()) return 0f
        val own = words(story.title)
        var sum = 0f
        votes.forEach { v ->
            val shared = own.count { it in v.words }.coerceAtMost(3)
            sum += v.value * ((if (v.source == story.source) 0.6f else 0f) + shared * 1.2f)
        }
        return sum.coerceIn(-8f, 8f)
    }

    /**
     * Stories not yet moved past come first. The sources keep taking turns; what is like
     * the liked stories moves up, what is like the disliked ones moves down.
     */
    fun order(stories: List<Story>): List<Story> = stories.withIndex()
        .sortedWith(compareBy<IndexedValue<Story>> { passed[it.value.link] ?: 0 }.thenBy { it.index - taste(it.value) * 8f })
        .map { it.value }

    fun pass(stories: List<Story>) = stories.forEach { passed[it.link] = (passed[it.link] ?: 0) + 1 }

    /** Each weight from a file of its own: cuts taken from one variable file all drew alike, and heavy. */
    private val cuts = mapOf(
        R.font.news_gelasio to (R.font.news_gelasio_r to R.font.news_gelasio_b),
        R.font.news_gelasio_italic to (R.font.news_gelasio_italic_r to R.font.news_gelasio_italic_b),
        R.font.news_source_sans to (R.font.news_source_sans_r to R.font.news_source_sans_b),
        R.font.news_source_sans_italic to (R.font.news_source_sans_italic_r to R.font.news_source_sans_italic_b),
        R.font.news_bitter to (R.font.news_bitter_r to R.font.news_bitter_b),
        R.font.news_bitter_italic to (R.font.news_bitter_italic_r to R.font.news_bitter_italic_b),
        R.font.prism_manrope to (R.font.prism_manrope_r to R.font.prism_manrope_b),
        R.font.prism_fraunces to (R.font.prism_fraunces_r to R.font.prism_fraunces_b),
        R.font.prism_atkinson_hyperlegible_next to (R.font.prism_atkinson_hyperlegible_next_r to R.font.prism_atkinson_hyperlegible_next_b),
        R.font.prism_nunito to (R.font.prism_nunito_r to R.font.prism_nunito_b),
        R.font.prism_outfit to (R.font.prism_outfit_r to R.font.prism_outfit_b),
    )

    fun family(i: Int): FontFamily? = fonts[i].second.takeIf { it != 0 }?.let { res ->
        fun pair(from: Int, style: FontStyle) = cuts.getValue(from).let { (plain, heavy) ->
            listOf(Font(plain, FontWeight.Normal, style), Font(heavy, FontWeight.Bold, style))
        }
        FontFamily(pair(res, FontStyle.Normal) + slanted[res]?.let { pair(it, FontStyle.Italic) }.orEmpty())
    }

    /** Headlines: the Times look sets them in a newspaper face of their own. */
    fun headline(): FontFamily? = if (font == TIMES) FontFamily(Font(R.font.news_schola_bold, FontWeight.Bold), Font(R.font.news_schola_bold, FontWeight.ExtraBold)) else family(font)
}
