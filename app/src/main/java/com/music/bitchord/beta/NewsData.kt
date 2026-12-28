package com.music.bitchord.beta

import android.content.Context
import java.net.URL
import org.json.JSONObject
import org.json.JSONArray
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import androidx.compose.runtime.mutableStateMapOf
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
        }.awaitAll().flatten().distinctBy { it.link }.sortedByDescending { it.at }.take(100)
    }

    /** The stories already on the phone, with no connection asked for. */
    suspend fun saved(context: Context, topic: NewsTopic): List<Story> = withContext(Dispatchers.IO) {
        topic.sources.flatMap { any ->
            val feed = any as Feed
            val kept = file(context, feed.url)
            if (kept.exists()) parse(kept.readText(), feed.source) else emptyList()
        }.distinctBy { it.link }.sortedByDescending { it.at }.take(100)
    }

    private var warming: Job? = null

    /** On Wi-Fi, every region's latest stories and pictures are saved before News is even opened. */
    fun warm(context: Context) {
        val app = context.applicationContext
        if (warming?.isActive == true) return
        warming = background.launch {
            kotlinx.coroutines.delay(6_000)
            val net = app.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            if (net.activeNetwork == null || net.isActiveNetworkMetered) return@launch
            val gate = Semaphore(3)
            val lists = regions.map { topic -> runCatching { stories(app, topic, false) }.getOrDefault(emptyList()) }
            // The top of every region first, then further down each.
            val order = lists.flatMap { it.take(6) } + lists.flatMap { it.drop(6).take(12) }
            order.distinctBy { it.link }.map { story -> launch { gate.withPermit { keep(app, story) } } }
        }
    }

    private val ready = java.util.concurrent.ConcurrentHashMap<String, Article>()

    /** The article as it can be shown this instant: the saved one, else what the feed carried. */
    fun ready(story: Story): Article = ready[story.link] ?: Article(
        story.image,
        story.body.split("\n\n").filter { it.isNotBlank() }.ifEmpty { listOf(story.about) }.map { Block(it, null) },
    )

    private suspend fun keep(app: Context, story: Story) {
        runCatching {
            story.image?.let { keepPicture(app, it) }
            val article = article(app, story)
            article.lead?.let { keepPicture(app, it); if (story.image == null) leads[story.link] = it }
            article.blocks.forEach { block -> block.picture?.let { keepPicture(app, it) } }
        }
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

    private fun name(url: String) = Integer.toHexString(url.hashCode()) + "-" + url.length

    private fun folder(context: Context, name: String) = File(File(context.cacheDir, "news"), name).apply { mkdirs() }

    /** The picture as saved on the phone, or its address when it isn't saved yet. */
    fun picture(context: Context, url: String): Any =
        File(folder(context, "pictures"), name(url)).takeIf { it.length() > 0 } ?: url

    private fun keepPicture(context: Context, url: String) {
        val to = File(folder(context, "pictures"), name(url))
        if (to.length() > 0) return
        runCatching {
            client.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Android) Audiomix").build()).execute().use { response ->
                val body = response.body ?: return
                if (!response.isSuccessful || body.contentLength() > 4_000_000) return
                // Written aside first, so a half picture is never shown.
                val part = File(to.path + ".part")
                body.byteStream().use { input -> part.outputStream().use { input.copyTo(it) } }
                part.renameTo(to)
            }
        }
    }

    private fun kept(context: Context, story: Story): Article? = runCatching {
        val json = JSONObject(File(folder(context, "articles"), name(story.link)).readText())
        val blocks = json.getJSONArray("blocks")
        Article(
            json.optString("lead").ifEmpty { null },
            (0 until blocks.length()).map { i -> blocks.getJSONObject(i).let { Block(it.optString("text"), it.optString("picture").ifEmpty { null }) } },
        )
    }.getOrNull()

    /** The story's words and pictures in order: the saved copy, or its page fetched and saved. */
    suspend fun article(context: Context, story: Story): Article = withContext(Dispatchers.IO) {
        (kept(context, story)?.also { ready[story.link] = it }) ?: run {
            val page = fetch(story.link)
            val lead = story.image ?: page?.let { og.find(it)?.groupValues?.get(1)?.replace("&amp;", "&") }
            val inside = page?.let { Regex("(?is)<article[\\s>].*</article>").find(it)?.value }
            var blocks = inside?.let { blocks(it, story.link, lead) }.orEmpty()
            if (blocks.count { it.picture == null } < 3) blocks = page?.let { words(it) }.orEmpty()
            val carried = story.body.split("\n\n").filter { it.isNotBlank() }
            if (carried.sumOf { it.length } > blocks.sumOf { it.text.length }) blocks = carried.map { Block(it, null) } + blocks.filter { it.picture != null }
            val article = Article(lead, blocks.ifEmpty { listOf(Block(story.about, null)) })
            // Only a page that arrived is worth keeping; otherwise it is asked for again.
            if (page != null) {
                ready[story.link] = article
                val rows = JSONArray()
                article.blocks.forEach { rows.put(JSONObject().put("text", it.text).put("picture", it.picture.orEmpty())) }
                File(folder(context, "articles"), name(story.link)).writeText(JSONObject().put("lead", lead.orEmpty()).put("blocks", rows).toString())
            }
            article
        }
    }

    private fun words(html: String) = paragraphs(html).map { Block(it, null) }

    private val og = Regex("<meta[^>]+property=\"og:image\"[^>]+content=\"([^\"]+)\"")
    private val around = Regex("(?is)<(script|style|nav|footer|aside|header|form|noscript|figcaption)[\\s>].*?</\\1>")
    private val piece = Regex("(?is)<p(?:\\s[^>]*)?>(.*?)</p>|<img\\s[^>]*>")
    private val notPictures = listOf("logo", "icon", "avatar", "author", "byline", "sprite", "pixel", "placeholder", ".svg", ".gif")

    private fun attribute(tag: String, name: String) =
        Regex("(?i)\\s$name\\s*=\\s*[\"']([^\"']+)[\"']").find(tag)?.groupValues?.get(1)

    private fun blocks(html: String, base: String, lead: String?): List<Block> {
        val out = ArrayList<Block>()
        val seen = hashSetOf(lead?.substringBefore('?')?.substringAfterLast('/').orEmpty())
        var pictures = 0
        fun picture(tag: String) {
            if (pictures >= 8 || notPictures.any { tag.contains(it, true) }) return
            if ((attribute(tag, "width")?.toIntOrNull() ?: 999) < 200) return
            val src = (attribute(tag, "data-src") ?: attribute(tag, "src"))?.replace("&amp;", "&") ?: return
            if (src.startsWith("data:")) return
            val full = runCatching { URL(URL(base), src).toString() }.getOrNull() ?: return
            if (seen.add(full.substringBefore('?').substringAfterLast('/'))) { out.add(Block("", full)); pictures++ }
        }
        piece.findAll(around.replace(html, " ")).forEach { found ->
            if (found.value.startsWith("<img", true)) picture(found.value)
            else {
                Regex("(?is)<img\\s[^>]*>").findAll(found.value).forEach { picture(it.value) }
                val text = plain(found.groupValues[1])
                if (text.length > 30 && junk.none { text.length < 220 && text.contains(it, true) }) out.add(Block(text, null))
            }
        }
        return out
    }

    /** Lead pictures found on article pages, for feeds that send none. */
    val leads = mutableStateMapOf<String, String>()

    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saving: Job? = null

    /** Saves every one of [stories] and its pictures, so each opens at once. */
    fun saveAhead(context: Context, stories: List<Story>) {
        val app = context.applicationContext
        saving?.cancel()
        saving = background.launch {
            val gate = Semaphore(4)
            stories.map { story -> launch { gate.withPermit { keep(app, story) } } }
        }
    }

    /** Clears saved articles and pictures older than three days. */
    fun tidy(context: Context) {
        val app = context.applicationContext
        background.launch {
            val old = System.currentTimeMillis() - 3 * 86_400_000L
            listOf("articles", "pictures").forEach { kind -> folder(app, kind).listFiles()?.forEach { if (it.lastModified() < old) it.delete() } }
        }
    }
}

/** A paragraph, or a picture between paragraphs. */
data class Block(val text: String, val picture: String?)

class Article(val lead: String?, val blocks: List<Block>)
