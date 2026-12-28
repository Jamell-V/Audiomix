package com.music.bitchord.beta

import android.content.Context
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.StringReader
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

data class Story(
    val title: String, val link: String, val source: String, val about: String,
    val image: String?, val at: Long, val body: String,
)

private class Feed(val source: String, val url: String)

private fun npr(id: Int) = Feed("NPR", "https://feeds.npr.org/$id/rss.xml")
private val jazeera = Feed("Al Jazeera", "https://www.aljazeera.com/xml/rss/all.xml")
private val rtWorld = Feed("RT · Russian state media", "https://www.rt.com/rss/news/")

/** A filter on the News page and the publishers' feeds that fill it. */
class NewsTopic internal constructor(val name: String, private val feeds: List<Any>, internal val words: List<String> = emptyList()) {
    internal val sources: List<Any> get() = feeds
}

object News {
    const val FRESH = 30 * 60_000L

    val regions = listOf(
        NewsTopic("World", listOf(npr(1004), jazeera, rtWorld)),
        NewsTopic("America", listOf(npr(1003))),
        NewsTopic("Middle East", listOf(npr(1009))),
        NewsTopic("Europe", listOf(npr(1124))),
        NewsTopic("Africa", listOf(npr(1126))),
        NewsTopic("Zambia", listOf(Feed("Lusaka Times", "https://www.lusakatimes.com/feed/"))),
        NewsTopic("Asia", listOf(npr(1125))),
        NewsTopic("Russia", listOf(Feed("RT · Russian state media", "https://www.rt.com/rss/russia/"))),
    )

    val subjects = listOf(
        NewsTopic("Football", listOf(Feed("ESPN", "https://www.espn.com/espn/rss/soccer/news"))),
        NewsTopic("Sports", listOf(npr(1055), Feed("ESPN", "https://www.espn.com/espn/rss/news"))),
        NewsTopic("Music", listOf(npr(1039))),
        NewsTopic("Film", listOf(npr(1045))),
        NewsTopic("Business", listOf(npr(1006))),
        NewsTopic("Technology", listOf(npr(1019))),
        NewsTopic("Health", listOf(npr(1128))),
        NewsTopic("Science", listOf(npr(1007))),
    )

    internal val client by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }

    internal fun fetch(url: String): String? = runCatching {
        client.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Android) Audiomix").build()).execute()
            .use { if (it.isSuccessful) it.body?.string() else null }
    }.getOrNull()

    private fun file(context: Context, url: String) = File(File(context.cacheDir, "news").apply { mkdirs() }, Integer.toHexString(url.hashCode()) + ".xml")

    /** When the oldest of this topic's feeds was last fetched; 0 if one never was. */
    fun fetchedAt(context: Context, topic: NewsTopic): Long =
        topic.sources.minOf { file(context, (it as Feed).url).lastModified() }

    /** This topic's stories, newest first. Feeds older than half an hour, or all with [force], are asked again. */
    suspend fun stories(context: Context, topic: NewsTopic, force: Boolean): List<Story> = coroutineScope {
        topic.sources.map { any ->
            async(Dispatchers.IO) {
                val feed = any as Feed
                val kept = file(context, feed.url)
                if (force || System.currentTimeMillis() - kept.lastModified() > FRESH) {
                    fetch(feed.url)?.takeIf { it.contains("<item") }?.let { kept.writeText(it) }
                }
                // Without a connection the last copy still reads.
                if (kept.exists()) parse(kept.readText(), feed.source) else emptyList()
            }
        }.awaitAll().flatten().distinctBy { it.link }.sortedByDescending { it.at }.take(60)
    }

    private val picture = Regex("<img[^>]+src=[\"']([^\"']+)[\"']")

    private fun parse(xml: String, source: String): List<Story> {
        val out = ArrayList<Story>()
        runCatching {
            val parser = Xml.newPullParser()
            parser.setInput(StringReader(xml.trimStart()))
            var fields: HashMap<String, String>? = null
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    val tag = parser.name
                    val into = fields
                    if (tag == "item") fields = HashMap()
                    else if (into != null) when (tag) {
                        "media:content", "media:thumbnail", "enclosure" ->
                            parser.getAttributeValue(null, "url")?.let { into.putIfAbsent("image", it) }
                        "title", "link", "description", "content:encoded", "pubDate" ->
                            into[tag] = runCatching { parser.nextText() }.getOrDefault("")
                    }
                } else if (event == XmlPullParser.END_TAG && parser.name == "item") {
                    val f = fields
                    fields = null
                    val title = f?.get("title")?.let(::plain).orEmpty()
                    val link = f?.get("link")?.trim().orEmpty()
                    if (f != null && title.isNotBlank() && link.startsWith("http")) {
                        val html = f["content:encoded"].orEmpty()
                        val image = f["image"] ?: picture.findAll(html + f["description"].orEmpty())
                            .map { it.groupValues[1] }.firstOrNull { "pixel" !in it }
                        val at = runCatching {
                            ZonedDateTime.parse(f["pubDate"]!!.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
                        }.getOrDefault(0L)
                        out.add(Story(title, link, source, plain(f["description"].orEmpty()).take(300), image, at, paragraphs(html).joinToString("\n\n")))
                    }
                }
                event = parser.next()
            }
        }
        return out
    }

    private fun plain(html: String): String = android.text.Html.fromHtml(html.replace(Regex("<img[^>]*>"), ""), android.text.Html.FROM_HTML_MODE_LEGACY)
        .toString().replace('\uFFFC', ' ').replace(Regex("\\s+"), " ").trim()

    private val clutter = Regex("(?is)<(script|style|figure|figcaption|nav|footer|aside|header|form|noscript|blockquote class=\"read)[^>]*>.*?</(script|style|figure|figcaption|nav|footer|aside|header|form|noscript|blockquote)>")
    private val paragraph = Regex("(?is)<p(\\s[^>]*)?>(.*?)</p>")
    private val junk = listOf("subscribe", "sign up", "newsletter", "cookie", "all rights reserved", "hide caption", "toggle caption", "follow us", "appeared first on", "you can share this story")

    private fun paragraphs(html: String): List<String> = paragraph.findAll(clutter.replace(html, " "))
        .map { plain(it.groupValues[2]) }
        .filter { p -> p.length > 30 && junk.none { p.length < 220 && p.contains(it, true) } }
        .toList()

    /** The story's words and leading picture, taken from its page so it reads inside the app. */
    suspend fun read(story: Story): Pair<List<String>, String?> = withContext(Dispatchers.IO) {
        val page = fetch(story.link)
        val image = page?.let { Regex("<meta[^>]+property=\"og:image\"[^>]+content=\"([^\"]+)\"").find(it)?.groupValues?.get(1) }
        val article = page?.let { Regex("(?is)<article[\\s>].*</article>").find(it)?.value }
        var text = article?.let(::paragraphs).orEmpty()
        if (text.size < 3) text = page?.let(::paragraphs).orEmpty()
        val carried = story.body.split("\n\n").filter { it.isNotBlank() }
        if (carried.sumOf { it.length } > text.sumOf { it.length }) text = carried
        text.ifEmpty { listOf(story.about) } to (story.image ?: image)
    }
}
