package com.music.bitchord.beta

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.content.Context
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
private fun bbc(path: String) = Feed("BBC", "https://feeds.bbci.co.uk/$path/rss.xml")
private fun guardian(path: String) = Feed("The Guardian", "https://www.theguardian.com/$path/rss")
private fun france(path: String) = Feed("France 24", "https://www.france24.com/en/${path}rss")
private val rtWorld = Feed("RT · Russian state media", "https://www.rt.com/rss/news/")
private val tass = Feed("TASS · Russian state media", "https://tass.com/rss/v2.xml")
private val moscow = Feed("The Moscow Times", "https://www.themoscowtimes.com/rss/news")
private val cgtn = Feed("CGTN · Chinese state media", "https://www.cgtn.com/subscribe/rss/section/world.xml")
private val globalTimes = Feed("Global Times · Chinese state media", "https://www.globaltimes.cn/rss/outbrain.xml")
private val scmp = Feed("South China Morning Post", "https://www.scmp.com/rss/5/feed")
private val fox = Feed("Fox News", "https://moxie.foxnews.com/google-publisher/world.xml")
private val foxUs = Feed("Fox News", "https://moxie.foxnews.com/google-publisher/us.xml")
private val nationalReview = Feed("National Review", "https://www.nationalreview.com/feed/")

private val zambian = listOf(
    Feed("Lusaka Times", "https://www.lusakatimes.com/feed/"),
    Feed("Mwebantu", "https://www.mwebantu.com/feed/"),
    Feed("Zambian Observer", "https://zambianobserver.com/feed/"),
    Feed("News Diggers", "https://diggers.news/feed/"),
    Feed("Zambia Monitor", "https://www.zambiamonitor.com/feed/"),
    Feed("Zambian Eye", "https://zambianeye.com/feed/"),
    Feed("Tumfweko", "https://tumfweko.com/feed/"),
    Feed("Daily Nation", "https://dailynationzambia.com/feed/"),
    Feed("ZNBC", "https://znbc.co.zm/news/feed/"),
    Feed("Zambia Daily Mail", "https://www.daily-mail.co.zm/feed/"),
    Feed("Times of Zambia", "https://www.times.co.zm/?feed=rss2"),
    Feed("The Mast", "https://www.themastonline.com/feed/"),
    Feed("Zambia Reports", "https://zambiareports.news/feed/"),
    Feed("Lusaka Star", "https://lusakastar.com/feed/"),
    Feed("Kitwe Online", "https://kitweonline.com/feed/"),
)

/** A filter on the News page and the publishers' feeds that fill it. */
class NewsTopic internal constructor(
    val name: String, private val feeds: List<Any>, internal val words: List<String> = emptyList(),
    /** Only long reads are listed, a few at a time. */
    internal val long: Boolean = false,
) {
    internal val sources: List<Any> by lazy {
        // World carries the Zambian publishers too.
        val more = listOf(name) + if (name == "World") listOf("Zambia") else emptyList()
        val local = if (name == "World") zambian else emptyList()
        (feeds as List<Feed> + local + more.flatMap { moreFeeds[it].orEmpty() }.map { Feed(it.first, it.second) })
            .distinctBy { it.url }
    }
}

object News {
    const val FRESH = 30 * 60_000L

    private val world = listOf(
        NewsTopic("World", listOf(bbc("news/world"), guardian("world"), france(""), npr(1004), jazeera, rtWorld, tass, cgtn, scmp, fox, globalTimes, moscow)),
        NewsTopic("America", listOf(bbc("news/world/us_and_canada"), guardian("us-news"), france("americas/"), npr(1003), foxUs, nationalReview)),
        NewsTopic("Middle East", listOf(bbc("news/world/middle_east"), guardian("world/middleeast"), france("middle-east/"), npr(1009))),
        NewsTopic("Europe", listOf(bbc("news/world/europe"), guardian("world/europe-news"), france("europe/"), npr(1124))),
        NewsTopic("Africa", listOf(bbc("news/world/africa"), guardian("world/africa"), france("africa/"), npr(1126))),
        NewsTopic("Asia", listOf(bbc("news/world/asia"), guardian("world/asia"), france("asia-pacific/"), npr(1125), scmp, cgtn, globalTimes)),
        NewsTopic("Russia", listOf(Feed("RT · Russian state media", "https://www.rt.com/rss/russia/"), guardian("world/russia"), tass, moscow)),
    )

    /** Local publishers by country code. */
    private val countries: Map<String, NewsTopic> = mapOf(
        "ZM" to NewsTopic("Zambia", zambian),
        "NG" to NewsTopic("Nigeria", listOf(
            Feed("Punch", "https://punchng.com/feed/"),
            Feed("Vanguard", "https://www.vanguardngr.com/feed/"),
            Feed("Premium Times", "https://www.premiumtimesng.com/feed"),
            Feed("The Guardian Nigeria", "https://guardian.ng/feed/"),
            Feed("Daily Post", "https://dailypost.ng/feed/"),
            Feed("Channels TV", "https://www.channelstv.com/feed/"),
            Feed("The Nation", "https://thenationonlineng.net/feed/"),
        )),
        "KE" to NewsTopic("Kenya", listOf(
            Feed("The Standard", "https://www.standardmedia.co.ke/rss/headlines.php"),
            Feed("Capital FM", "https://www.capitalfm.co.ke/news/feed/"),
            Feed("Kenyans.co.ke", "https://www.kenyans.co.ke/feeds/news"),
            Feed("Citizen Digital", "https://www.citizen.digital/feed"),
            Feed("Tuko", "https://www.tuko.co.ke/rss/all.rss"),
        )),
        "ZA" to NewsTopic("South Africa", listOf(
            Feed("News24", "https://feeds.news24.com/articles/news24/TopStories/rss"),
            Feed("Daily Maverick", "https://www.dailymaverick.co.za/dmrss/"),
            Feed("IOL", "https://iol.co.za/rss/"),
            Feed("The Citizen", "https://www.citizen.co.za/feed/"),
            Feed("Mail & Guardian", "https://mg.co.za/feed/"),
            Feed("SABC News", "https://www.sabcnews.com/sabcnews/feed/"),
        )),
        "ZW" to NewsTopic("Zimbabwe", listOf(
            Feed("The Herald", "https://www.herald.co.zw/feed/"),
            Feed("NewZimbabwe", "https://www.newzimbabwe.com/feed/"),
            Feed("NewsDay", "https://www.newsday.co.zw/feed/"),
            Feed("The Zimbabwe Mail", "https://www.thezimbabwemail.com/feed/"),
        )),
        "MW" to NewsTopic("Malawi", listOf(
            Feed("Nyasa Times", "https://www.nyasatimes.com/feed/"),
            Feed("The Nation", "https://mwnation.com/feed/"),
            Feed("Malawi24", "https://malawi24.com/feed/"),
        )),
        "TZ" to NewsTopic("Tanzania", listOf(
            Feed("Daily News", "https://dailynews.co.tz/feed/"),
            Feed("The Chanzo", "https://thechanzo.com/feed/"),
        )),
        "UG" to NewsTopic("Uganda", listOf(
            Feed("Daily Monitor", "https://www.monitor.co.ug/service/rss/uganda/690448/feed.rss"),
            Feed("New Vision", "https://www.newvision.co.ug/feed"),
            Feed("ChimpReports", "https://chimpreports.com/feed/"),
            Feed("Nile Post", "https://nilepost.co.ug/feed/"),
        )),
        "GH" to NewsTopic("Ghana", listOf(
            Feed("GhanaWeb", "https://cdn.ghanaweb.com/feed/newsfeed.xml"),
            Feed("MyJoyOnline", "https://www.myjoyonline.com/feed/"),
            Feed("Citi Newsroom", "https://citinewsroom.com/feed/"),
        )),
        "BW" to NewsTopic("Botswana", listOf(
            Feed("Mmegi", "https://www.mmegi.bw/rss"),
            Feed("The Patriot", "https://thepatriot.co.bw/feed/"),
        )),
        "NA" to NewsTopic("Namibia", listOf(
            Feed("The Namibian", "https://www.namibian.com.na/feed/"),
            Feed("New Era", "https://neweralive.na/feed/"),
        )),
        "RW" to NewsTopic("Rwanda", listOf(
            Feed("The New Times", "https://www.newtimes.co.rw/rssFeed"),
            Feed("KT Press", "https://www.ktpress.rw/feed/"),
        )),
        "ET" to NewsTopic("Ethiopia", listOf(
            Feed("Addis Standard", "https://addisstandard.com/feed/"),
            Feed("The Reporter", "https://www.thereporterethiopia.com/feed/"),
        )),
        "IN" to NewsTopic("India", listOf(
            Feed("The Hindu", "https://www.thehindu.com/news/national/feeder/default.rss"),
            Feed("NDTV", "https://feeds.feedburner.com/ndtvnews-india-news"),
            Feed("Times of India", "https://timesofindia.indiatimes.com/rssfeedstopstories.cms"),
        )),
        "GB" to NewsTopic("United Kingdom", listOf(bbc("news/uk"), guardian("uk-news"))),
        "AU" to NewsTopic("Australia", listOf(guardian("australia-news"), Feed("ABC News", "https://www.abc.net.au/news/feed/51120/rss.xml"))),
    )

    /** The country the phone is in; empty when location was not allowed, and then there is no local filter. */
    var country by androidx.compose.runtime.mutableStateOf("")

    /** The filters in order, with the reader's own country after America. */
    val regions: List<NewsTopic> get() = world.take(2) + listOfNotNull(countries[country]) + world.drop(2)

    val subjects = listOf(
        NewsTopic("Football", listOf(bbc("sport/football"), guardian("football"), Feed("ESPN", "https://www.espn.com/espn/rss/soccer/news"))),
        NewsTopic("Sports", listOf(bbc("sport"), guardian("sport"), npr(1055), Feed("ESPN", "https://www.espn.com/espn/rss/news"))),
        NewsTopic("Music", listOf(guardian("music"), npr(1039))),
        NewsTopic("Film", listOf(guardian("film"), npr(1045))),
        NewsTopic("Business", listOf(bbc("news/business"), guardian("business"), npr(1006))),
        NewsTopic("Technology", listOf(bbc("news/technology"), guardian("technology"), npr(1019))),
        NewsTopic("Health", listOf(bbc("news/health"), guardian("society/health"), npr(1128))),
        NewsTopic("Science", listOf(bbc("news/science_and_environment"), guardian("science"), npr(1007))),
        NewsTopic("Blogs & Ideas", listOf(
            Feed("Aeon", "https://aeon.co/feed.rss"),
            Feed("Psyche", "https://psyche.co/feed.rss"),
            Feed("Daily Nous", "https://dailynous.com/feed/"),
            Feed("The Marginalian", "https://www.themarginalian.org/feed/"),
            Feed("Quanta Magazine", "https://www.quantamagazine.org/feed/"),
            Feed("Noema", "https://www.noemamag.com/feed/"),
        )),
    )

    internal val client by lazy {
        // HTTP/1.1 and a small pool: News reads many sites, and each HTTP/2 one would keep a thread of its own.
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS)
            .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
            .connectionPool(okhttp3.ConnectionPool(4, 30, TimeUnit.SECONDS))
            .build()
    }

    /**
     * News's own few workers, shared by everything News fetches. Asking hundreds of feeds at once on
     * the app's background workers left songs loading and could bring the app down.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val wire = Dispatchers.IO.limitedParallelism(6)

    private val quick by lazy { client.newBuilder().connectTimeout(6, TimeUnit.SECONDS).callTimeout(9, TimeUnit.SECONDS).build() }

    private fun fetchFeed(url: String): String? = runCatching {
        quick.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Android) Audiomix").build()).execute()
            .use { if (it.isSuccessful) it.body?.string() else null }
    }.getOrNull()

    internal fun fetch(url: String): String? = runCatching {
        client.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Android) Audiomix").build()).execute()
            .use { if (it.isSuccessful) it.body?.string() else null }
    }.getOrNull()

    private fun file(context: Context, url: String) = File(File(context.cacheDir, "news").apply { mkdirs() }, Integer.toHexString(url.hashCode()) + ".xml")

    /** When the oldest of this topic's feeds was last fetched; 0 if one never was. */
    fun fetchedAt(context: Context, topic: NewsTopic): Long =
        topic.sources.map { file(context, (it as Feed).url).lastModified() }.filter { it > 0 }.minOrNull() ?: 0L

    /** Which source leads; it moves on at every opening, so the top of the page is never the same. */
    var turn = (0..999).random()

    /** One story from each source in turn, each source's newest first. */
    private fun mixed(stories: List<Story>): List<Story> {
        val bySource = stories.distinctBy { it.link }.sortedByDescending { it.at }.groupBy { it.source }.toSortedMap()
        if (bySource.isEmpty()) return emptyList()
        val keys = bySource.keys.toList()
        val from = Math.floorMod(turn, keys.size)
        val rows = (keys.drop(from) + keys.take(from)).map { bySource.getValue(it) }
        val out = ArrayList<Story>()
        var i = 0
        while (out.size < 180 && rows.any { i < it.size }) {
            rows.forEach { row -> row.getOrNull(i)?.let(out::add) }
            i++
        }
        return out
    }

    /** This topic's stories, newest first. Feeds older than half an hour, or all with [force], are asked again. */
    suspend fun stories(context: Context, topic: NewsTopic, force: Boolean): List<Story> = coroutineScope {
        topic.sources.map { any ->
            async(wire) {
                val feed = any as Feed
                val kept = file(context, feed.url)
                if (force || System.currentTimeMillis() - kept.lastModified() > FRESH) {
                    fetchFeed(feed.url)?.takeIf { it.contains("<item") || it.contains("<entry") }?.let { kept.writeText(it) }
                }
                // Without a connection the last copy still reads.
                if (kept.exists()) parse(kept.readText(), feed.source) else emptyList()
            }
        }.awaitAll().flatten().let(::mixed)
    }

    private fun agencyName(name: String) = name.substringBefore(" \u00B7 ").lowercase().removePrefix("the ").trim()

    private fun sameAgency(a: String, b: String): Boolean {
        val x = agencyName(a)
        val y = agencyName(b)
        return x == y || x.startsWith("$y ") || y.startsWith("$x ")
    }

    /**
     * Everything one agency's feeds carry, latest first, and which filters each story sits under.
     * With [fresh] false only what is already on the phone is read.
     */
    suspend fun agency(context: Context, source: String, fresh: Boolean): Pair<List<Story>, Map<String, Set<String>>> = coroutineScope {
        val feeds = (regions + subjects).flatMap { topic ->
            topic.sources.map { it as Feed }.filter { sameAgency(it.source, source) }.map { it to topic.name }
        }
        val read = feeds.map { it.first }.distinctBy { it.url }.map { feed ->
            async(wire) {
                val kept = file(context, feed.url)
                if (fresh && System.currentTimeMillis() - kept.lastModified() > FRESH) {
                    fetchFeed(feed.url)?.takeIf { it.contains("<item") || it.contains("<entry") }?.let { kept.writeText(it) }
                }
                feed.url to if (kept.exists()) parse(kept.readText(), feed.source) else emptyList()
            }
        }.awaitAll().toMap()
        val under = LinkedHashMap<String, MutableSet<String>>()
        feeds.forEach { (feed, topic) -> under.getOrPut(topic) { HashSet() }.addAll(read[feed.url].orEmpty().map { it.link }) }
        read.values.flatten().distinctBy { it.link }.sortedByDescending { it.at } to under.filterValues { it.isNotEmpty() }
    }

    /** The stories already on the phone, with no connection asked for. */
    suspend fun saved(context: Context, topic: NewsTopic): List<Story> = coroutineScope {
        topic.sources.map { any ->
            async(Dispatchers.IO) {
                val feed = any as Feed
                val kept = file(context, feed.url)
                if (kept.exists()) parse(kept.readText(), feed.source) else emptyList()
            }
        }.awaitAll().flatten().let(::mixed)
    }

    /** A headline or two for Home: what is on the phone, or else only a few World sources. */
    suspend fun teaser(context: Context): List<Story> {
        if (com.music.bitchord.ui.Customize.showNews.value == 0) return emptyList()
        val world = regions.first()
        return saved(context, world).ifEmpty { stories(context, NewsTopic("World, light", world.sources.take(8)), false) }
    }

    private var warming: Job? = null

    /** Saved ahead shortly after the app opens, so News is already there when asked for. */
    fun warm(context: Context) {
        val app = context.applicationContext
        if (warming?.isActive == true) return
        warming = background.launch {
            // Well after opening, so that the first song has the network to itself.
            kotlinx.coroutines.delay(45_000)
            prefetch(app, force = false)
        }
    }

    /** Asks for the newest stories as News is closed, so the next opening has them already. */
    fun refreshAhead(context: Context) {
        val app = context.applicationContext
        warming?.cancel()
        warming = background.launch { prefetch(app, force = true) }
    }

    /** Wi-Fi saves every region; mobile data only the top of World, with few pictures. */
    private suspend fun prefetch(app: Context, force: Boolean) {
        if (com.music.bitchord.ui.Customize.showNews.value == 0) return
        val net = app.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        if (net.activeNetwork == null) return
        val metered = net.isActiveNetworkMetered
        val choice = NewsLook.savedChoice(app)
        if (choice == 2 || (choice == 1 && metered)) return
        // On mobile data the feeds are not asked again within half an hour of the last time.
        val again = force && (!metered || System.currentTimeMillis() - fetchedAt(app, regions.first()) > FRESH)
        // Only the top of World is fetched ahead; every other filter is fetched when it is opened.
        val light = NewsTopic("World, light", regions.first().sources.take(if (metered) 8 else 16))
        val lists = listOf(runCatching { stories(app, light, again) }.getOrDefault(emptyList()))
        // The top of every region first, then further down each.
        val order = if (metered) lists.flatten().take(15)
        else lists.flatten().take(18)
        val gate = Semaphore(2)
        coroutineScope {
            order.distinctBy { it.link }.forEachIndexed { i, story ->
                launch { gate.withPermit { keep(app, story, pictures = !metered || i < 6) } }
            }
        }
    }

    /** Stories whose whole article is already on the phone are listed at once, with no checking again. */
    suspend fun recall(context: Context, stories: List<Story>) = withContext(Dispatchers.IO) {
        val folder = folder(context, "articles7")
        stories.forEach {
            val size = File(folder, name(it.link)).length()
            if (size > 0 && checked[it.link] == null) checked[it.link] = true
            if (size > LONG) longer[it.link] = true
        }
    }

    private val ready = java.util.concurrent.ConcurrentHashMap<String, Article>()

    /** By link: true once the whole article is on the phone, false once it proved to be only a piece. */
    private val checked = mutableStateMapOf<String, Boolean>()

    private const val LONG = 4500
    private val longer = mutableStateMapOf<String, Boolean>()

    /** Whether the saved article is a long read. */
    fun isLong(story: Story): Boolean = longer[story.link] == true

    /** Only stories that can be read to the end inside the app are listed. */
    fun whole(story: Story): Boolean = checked[story.link] ?: (length(carried(story)) >= CARRIED && isWhole(carried(story)))

    private const val CARRIED = 1800
    private const val LEAST = 600
    private val wall = listOf("to continue reading", "subscribe to read", "already a subscriber", "subscribers only", "for subscribers", "to read the full")
    private val teaser = Regex("""(\u2026|\[\.\.\.]|\[\u2026]|(?i:read more|continue reading|read the full (story|article))\W*)$""")

    private fun carried(story: Story) = story.body.split("\n\n").filter { it.isNotBlank() }.map { Block(it, null) }

    private fun length(blocks: List<Block>) = blocks.sumOf { it.text.length }

    private fun isWhole(blocks: List<Block>): Boolean {
        val words = blocks.filter { it.picture == null && it.text.isNotBlank() }
        if (words.size < 3 || length(words) < LEAST) return false
        if (teaser.containsMatchIn(words.last().text.trim())) return false
        return words.none { b -> b.text.length < 300 && wall.any { b.text.contains(it, true) } }
    }

    /** The article as it can be shown this instant: the saved one, else a full one the feed carried. */
    fun ready(story: Story): Article = ready[story.link] ?: Article(
        story.image, carried(story).takeIf { length(it) >= CARRIED && isWhole(it) }.orEmpty(),
    )

    private suspend fun keep(app: Context, story: Story, pictures: Boolean = true) {
        com.music.bitchord.playback.NetworkTurn.wait()
        runCatching {
            if (pictures) story.image?.let { keepPicture(app, it) }
            val article = article(app, story)
            if (!whole(story) || !pictures) return@runCatching
            article.lead?.let { keepPicture(app, it); if (story.image == null) leads[story.link] = it }
            // Saved ahead: the first few; a long gallery loads as it is read.
            article.blocks.mapNotNull { it.picture }.take(8).forEach { keepPicture(app, it) }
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
            while (event != XmlPullParser.END_DOCUMENT && out.size < 30) {
                if (event == XmlPullParser.START_TAG) {
                    val tag = parser.name
                    val into = fields
                    if (tag == "item" || tag == "entry") fields = HashMap()
                    else if (into != null) when (tag) {
                        "media:content", "media:thumbnail", "enclosure" ->
                            parser.getAttributeValue(null, "url")?.let {
                                val wide = parser.getAttributeValue(null, "width")?.toIntOrNull() ?: 0
                                if (into["image"] == null || wide > (into["wide"]?.toIntOrNull() ?: 0)) {
                                    into["image"] = it.replace("/ace/standard/240/", "/ace/standard/976/")
                                    into["wide"] = wide.toString()
                                }
                            }
                        // Atom feeds keep the address in the tag itself and may list several.
                        "link" -> {
                            val href = parser.getAttributeValue(null, "href")
                            if (href == null) into[tag] = runCatching { parser.nextText() }.getOrDefault("")
                            else if (parser.getAttributeValue(null, "rel").let { it == null || it == "alternate" }) into[tag] = href
                        }
                        "title", "description", "content:encoded", "pubDate", "published", "updated" ->
                            into[tag] = runCatching { parser.nextText() }.getOrDefault("")
                        "summary", "content" -> runCatching { parser.nextText() }.getOrNull()?.let { if (into["description"] == null) into["description"] = it }
                    }
                } else if (event == XmlPullParser.END_TAG && (parser.name == "item" || parser.name == "entry")) {
                    val f = fields
                    fields = null
                    val title = f?.get("title")?.let(::plain).orEmpty()
                    val link = f?.get("link")?.trim().orEmpty()
                    if (f != null && title.isNotBlank() && link.startsWith("http")) {
                        val html = f["content:encoded"].orEmpty()
                        val image = f["image"] ?: picture.findAll(html + f["description"].orEmpty())
                            .map { it.groupValues[1] }.firstOrNull { "pixel" !in it && !ArticlePage.isAdvert(it) }
                        val at = runCatching {
                            ZonedDateTime.parse(f["pubDate"]!!.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
                        }.getOrElse {
                            runCatching {
                                java.time.OffsetDateTime.parse((f["published"] ?: f["updated"])!!.trim()).toInstant().toEpochMilli()
                            }.getOrDefault(0L)
                        }
                        out.add(Story(title, link, source, plain(f["description"].orEmpty()).take(300), image.takeIf { "tass.com" !in link }, at, paragraphs(html).joinToString("\n\n")))
                    }
                }
                event = parser.next()
            }
        }
        return out
    }

    private fun plain(html: String): String = android.text.Html.fromHtml(html.replace(Regex("<img[^>]*>"), ""), android.text.Html.FROM_HTML_MODE_LEGACY)
        .toString().let(ArticlePage::clean).replace('\uFFFC', ' ').replace(Regex("\\s+"), " ").trim()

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
        ArticlePage.restore(File(folder(context, "articles7"), name(story.link)).readText())
    }.getOrNull()

    /** The story's words and pictures in order: the saved copy, or its page fetched and saved. */
    suspend fun article(context: Context, story: Story, given: String? = null): Article = withContext(Dispatchers.IO) {
        kept(context, story)?.takeIf { isWhole(it.blocks) }?.also {
            ready[story.link] = it; checked[story.link] = true
            if (isTass(story)) it.lead?.let { url -> leads[story.link] = url }
            if (File(folder(context, "articles7"), name(story.link)).length() > LONG) longer[story.link] = true
        } ?: run {
            val page = given ?: fetch(story.link)
            val lead = (story.image ?: page?.let { og.find(it)?.groupValues?.get(1)?.replace("&amp;", "&") })
                ?.takeIf { !ArticlePage.isAdvert(it) }
            val top = lead?.let(ArticlePage::key)
            val read = page?.let { ArticlePage.read(it, story.link) }.orEmpty()
            var caption = read.firstOrNull { it.picture != null && ArticlePage.key(it.picture) == top }?.caption.orEmpty()
            var blocks = read
                .filterNot { it.picture != null && ArticlePage.key(it.picture) == top }
            // The feed's own copy stands in when the page gave far less.
            val carried = carried(story)
            if (length(carried) > length(blocks) * 2) blocks = carried + blocks.filter { it.picture != null }
            val article = if (isTass(story)) {
                // The agency's own card is dropped for a photograph from the story, or a file photo.
                val own = lead?.takeIf { !isCard(context, it) }
                val inside = blocks.mapNotNull { it.picture }.firstOrNull { !isCard(context, it) }
                blocks = blocks.filterNot { it.picture != null && (it.picture == (own ?: inside) || isCard(context, it.picture)) }
                Article(own ?: inside ?: filePhoto(story.title, blocks.firstOrNull { it.picture == null }?.text.orEmpty()), blocks)
            } else Article(lead, blocks)
            val writer = page?.let { ArticlePage.writer(it, story.source) }.orEmpty()
            if (isTass(story)) article.lead?.let { leads[story.link] = it }
            val shown = story.image?.takeIf { !ArticlePage.isAdvert(it) } ?: article.lead
            if (caption.isBlank() && page != null && shown != null) caption = ArticlePage.captionFor(page, story.link, shown)
            val signed = Article(article.lead, ArticlePage.spread(article.blocks, shown != null), writer, caption)
            if (isWhole(blocks)) {
                ready[story.link] = signed
                val saved = File(folder(context, "articles7"), name(story.link))
                saved.writeText(ArticlePage.save(signed))
                if (saved.length() > LONG) longer[story.link] = true
                checked[story.link] = true
            } else if (page != null) {
                checked[story.link] = false
            }
            signed
        }
    }

    /** The story behind a link inside an article, or null when that page has no whole story to show. */
    suspend fun linked(context: Context, url: String, from: String): Story? = withContext(Dispatchers.IO) {
        val page = fetch(url) ?: return@withContext null
        val doc = org.jsoup.Jsoup.parse(page, url)
        fun meta(name: String) = doc.selectFirst("meta[property=$name]")?.attr("content").orEmpty().trim()
        val title = ArticlePage.clean(meta("og:title").ifEmpty { doc.title() }).trim()
        if (title.isEmpty()) return@withContext null
        val host = runCatching { java.net.URL(url).host.removePrefix("www.") }.getOrDefault(from)
        val at = runCatching { java.time.OffsetDateTime.parse(meta("article:published_time")).toInstant().toEpochMilli() }.getOrDefault(0L)
        val story = Story(title, url, meta("og:site_name").ifEmpty { host }, "", meta("og:image").ifEmpty { null }, at, "")
        story.takeIf { isWhole(article(context, story, page).blocks) }
    }

    private fun isTass(story: Story) = "tass.com" in story.link

    private val cards = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    /** TASS's stand-in picture: a white square with its name on dark blue. */
    private fun isCard(context: Context, url: String): Boolean = cards[url] ?: run {
        if (listOf("logo", "share", "default").any { it in url.substringBefore('?').substringAfterLast('/').lowercase() }) return@run true
        keepPicture(context, url)
        val file = File(folder(context, "pictures"), name(url))
        val small = android.graphics.BitmapFactory.decodeFile(file.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }) ?: return@run false
        fun at(x: Float, y: Float) = small.getPixel((small.width * x).toInt(), (small.height * y).toInt())
        fun white(c: Int) = android.graphics.Color.red(c) > 225 && android.graphics.Color.green(c) > 225 && android.graphics.Color.blue(c) > 225
        fun navy(c: Int) = android.graphics.Color.red(c) < 90 && android.graphics.Color.green(c) < 90 &&
            android.graphics.Color.blue(c) > android.graphics.Color.red(c) + 25
        val card = listOf(at(0.43f, 0.34f), at(0.57f, 0.34f), at(0.5f, 0.38f)).all(::white) &&
            listOf(at(0.08f, 0.12f), at(0.92f, 0.12f), at(0.28f, 0.5f), at(0.72f, 0.5f)).all(::navy)
        small.recycle()
        card
    }.also { cards[url] = it }

    private val plainWords = setOf("The", "A", "An", "Project", "Russian", "Russia's", "US", "New", "No", "Over", "Some", "More",
        "Press", "Review", "Kremlin", "Putin's", "This", "It", "In", "On", "At", "As", "All", "Two", "Three", "Four", "Five")

    /** A free photograph of a place or name in the headline, else of the city the story was sent from. */
    private fun filePhoto(title: String, first: String): String? {
        val named = Regex("\\p{Lu}[\\p{L}'-]+(?: (?:of )?\\p{Lu}[\\p{L}'-]+)*").findAll(title)
            .map { m -> m.value.split(' ').dropWhile { it in plainWords }.joinToString(" ").removeSuffix("'s") }
            .filter { it.length > 2 }.toList().sortedByDescending { it.count { c -> c == ' ' } }
        val city = Regex("^([A-Z][A-Z .-]{2,}),").find(first)?.groupValues?.get(1)
            ?.lowercase()?.split(' ')?.joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
        return (named.take(4) + listOfNotNull(city)).firstNotNullOfOrNull { word ->
            runCatching {
                val asked = java.net.URLEncoder.encode(word, "UTF-8")
                val reply = fetch("https://en.wikipedia.org/w/api.php?action=query&format=json&redirects=1&prop=pageimages&piprop=thumbnail%7Cname&pithumbsize=960&titles=$asked")
                    ?: return@runCatching null
                val pages = org.json.JSONObject(reply).getJSONObject("query").getJSONObject("pages")
                val page = pages.getJSONObject(pages.keys().next())
                val file = page.optString("pageimage").lowercase()
                page.optJSONObject("thumbnail")?.getString("source")?.takeIf {
                    listOf("flag", "coat", "logo", "map", "seal", "emblem", "locat", ".svg", "signature").none { it in file }
                }
            }.getOrNull()
        }
    }

    private val og = Regex("<meta[^>]+property=\"og:image\"[^>]+content=\"([^\"]+)\"")

    /** Lead pictures found on article pages, for feeds that send none. */
    val leads = mutableStateMapOf<String, String>()

    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saving: Job? = null

    /** Saves every one of [stories] and its pictures, so each opens at once. */
    fun saveAhead(context: Context, stories: List<Story>) {
        val app = context.applicationContext
        saving?.cancel()
        saving = background.launch {
            val gate = Semaphore(6)
            stories.mapIndexed { i, story -> launch { gate.withPermit { keep(app, story, pictures = i < 15) } } }
        }
    }

    /** Clears saved articles and pictures older than three days. */
    fun clear(context: Context) {
        warming?.cancel()
        saving?.cancel()
        ready.clear(); checked.clear(); longer.clear()
        val app = context.applicationContext
        background.launch { File(app.cacheDir, "news").deleteRecursively() }
    }

    fun tidy(context: Context) {
        val app = context.applicationContext
        background.launch {
            val old = System.currentTimeMillis() - 86_400_000L
            listOf("articles", "articles2", "articles3", "articles4", "articles5", "articles6", "articles7", "pictures").forEach { kind -> folder(app, kind).listFiles()?.forEach { if (it.lastModified() < old) it.delete() } }
        }
    }
}
