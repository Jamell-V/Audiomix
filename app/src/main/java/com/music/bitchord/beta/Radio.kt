package com.music.bitchord.beta

import android.content.Context
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import android.net.Uri
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import com.music.bitchord.ui.podcasts.PodcastNav
import com.music.bitchord.data.model.Song
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

data class Station(
    val id: String, val name: String, val url: String, val logo: String?,
    val country: String, val kind: String, val hls: Boolean, val code: String = "",
    val home: String = "", val language: String = "",
) {
    fun json(): JSONObject = JSONObject().put("stationuuid", id).put("name", name).put("url_resolved", url)
        .put("favicon", logo.orEmpty()).put("country", country).put("tags", kind).put("hls", if (hls) 1 else 0).put("countrycode", code).put("homepage", home).put("language", language)

    companion object {
        fun of(o: JSONObject) = Station(
            o.optString("stationuuid"), o.optString("name").trim(), o.optString("url_resolved"),
            o.optString("favicon").takeIf { it.startsWith("https://") }, o.optString("country"),
            o.optString("tags").split(",").take(3).filter { it.isNotBlank() }.joinToString(", "), o.optInt("hls") == 1,
            o.optString("countrycode").uppercase(),
            o.optString("homepage").takeIf { it.startsWith("http") }.orEmpty(), o.optString("language"),
        )
    }
}

/** A set of stations: a country, a kind, a search, or what's rising. */
internal data class Dial(
    val name: String, val country: String? = null, val tag: String? = null,
    val search: String? = null, val order: String = "clickcount", val genre: Boolean = false,
    val english: Boolean = false, val home: Boolean = false, val famous: Boolean = false,
)

/** A country in the directory, and how many stations it has. */
internal class Land(val code: String, val name: String, val count: Int) {
    /** The flag, made from the country's two letters. */
    val flag: String get() = code.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}

/** Stations from the free Radio Browser directory, and the one that is on. */
internal object Radio {
    val trending = Dial("Trending", famous = true)
    val world = Dial("World", english = true)
    val zambia = Dial("Zambia", country = "ZM")
    /** Home's shelves: English-speaking stations with this country's mixed in. */
    val kinds = listOf(
        "Music" to "music", "Pop" to "pop", "Hip Hop" to "hip hop", "R&B" to "rnb", "News" to "news", "Sports" to "sport",
        "Country" to "country", "Gospel" to "gospel", "Rock" to "rock", "Talk" to "talk", "Jazz" to "jazz", "Soul" to "soul",
        "Reggae" to "reggae", "Dance" to "dance", "Afrobeats" to "afrobeats", "Classical" to "classical", "Oldies" to "oldies",
        "Educational" to "education",
    ).map { (name, tag) -> Dial(name, tag = tag, home = true) }

    /** The big American and British names, asked for one by one. */
    private val names = listOf(
        "BBC Radio 1" to "GB", "FOX News" to "US", "BBC World Service" to "GB", "CNN" to "US", "Capital FM" to "GB", "NPR" to "US",
        "BBC Radio 2" to "GB", "Z100" to "US", "Heart" to "GB", "Hot 97" to "US", "KISS" to "GB", "Power 105" to "US",
        "BBC Radio 4" to "GB", "Bloomberg" to "US", "Classic FM" to "GB", "KEXP" to "US", "LBC" to "GB", "WNYC" to "US",
        "talkSPORT" to "GB", "ESPN" to "US", "Smooth" to "GB", "KIIS" to "US",
    )

    private suspend fun famous(context: Context, again: Boolean): List<Station> {
        val kept = File(File(context.cacheDir, "radio").apply { mkdirs() }, "famous.json")
        if (!again && System.currentTimeMillis() - kept.lastModified() < 86_400_000L) {
            runCatching { parse(kept.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        val found = coroutineScope {
            names.map { (name, country) ->
                async { stations(context, Dial(name, country = country, search = name), again).firstOrNull { it.name.startsWith(name, true) } }
            }.awaitAll()
        }.filterNotNull().distinctBy { it.url }
        if (found.isEmpty()) return runCatching { parse(kept.readText()) }.getOrDefault(emptyList())
        kept.writeText(JSONArray().also { rows -> found.forEach { rows.put(it.json()) } }.toString())
        return found
    }

    /** Two English-speaking stations (American and British first), then a local one. */
    private suspend fun shelf(context: Context, tag: String, again: Boolean): List<Station> {
        val local = stations(context, Dial(tag, country = here(context), tag = tag), again)
        val english = stations(context, Dial(tag, tag = tag, english = true), again)
            .sortedByDescending { it.code == "US" || it.code == "GB" }
        val mixed = ArrayList<Station>()
        var mine = 0
        english.forEachIndexed { i, one ->
            mixed.add(one)
            if (i % 2 == 1 && mine < local.size) mixed.add(local[mine++])
        }
        mixed.addAll(local.drop(mine))
        return mixed.distinctBy { it.url }.distinctBy { it.id }
    }

    /** Genres, the most listened first, then talk and learning. */
    val music = listOf(
        "Country" to "country", "R&B" to "rnb", "Pop" to "pop", "Jazz" to "jazz", "Soul" to "soul", "Afrobeats" to "afrobeats",
        "Gospel" to "gospel", "Hip Hop" to "hip hop", "Rock" to "rock", "Reggae" to "reggae", "Dance" to "dance",
        "Amapiano" to "amapiano", "Classical" to "classical", "Latin" to "latin", "Oldies" to "oldies", "Blues" to "blues",
    )
    val talk = listOf(
        "Educational" to "education", "News" to "news", "Talk" to "talk", "Sports" to "sport", "Kids" to "children",
        "Culture" to "culture", "Science" to "science", "Business" to "business", "Comedy" to "comedy", "Health" to "health",
    )

    /** When the station now on was started. */
    var since by mutableStateOf(0L)

    var playing by mutableStateOf<Station?>(null)
    var status by mutableStateOf("")
    var on by mutableStateOf(false)

    val favourites = mutableStateListOf<Station>()
    private var loaded = false

    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    }

    /** The directory's servers; the next is asked when one doesn't answer. */
    private val servers = listOf("de1", "de2", "fi1", "all").map { "https://$it.api.radio-browser.info" }

    private fun get(url: HttpUrl): String? = runCatching {
        client.newCall(Request.Builder().url(url).header("User-Agent", "Audiomix/1.0").build()).execute()
            .use { if (it.isSuccessful) it.body?.string() else null }
    }.getOrNull()

    private fun parse(json: String): List<Station> {
        val rows = JSONArray(json)
        return (0 until rows.length()).map { Station.of(rows.getJSONObject(it)) }
            .filter { it.name.isNotBlank() && it.url.startsWith("https://") }
            .distinctBy { it.name.lowercase() }
    }

    /** The country the phone is in. */
    private fun here(context: Context): String {
        val phone = context.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
        return listOfNotNull(phone?.networkCountryIso, phone?.simCountryIso, Locale.getDefault().country)
            .firstOrNull { it.length == 2 }?.uppercase() ?: "ZM"
    }

    /** A genre: the most listened American stations, this country's mixed in, then everyone else's. */
    private suspend fun genre(context: Context, tag: String, again: Boolean): List<Station> {
        val home = here(context)
        val american = stations(context, Dial(tag, country = "US", tag = tag), again)
        val local = if (home == "US") emptyList() else stations(context, Dial(tag, country = home, tag = tag), again)
        val world = stations(context, Dial(tag, tag = tag), again)
        val mixed = ArrayList<Station>()
        var mine = 0
        american.forEachIndexed { i, one ->
            mixed.add(one)
            if (i % 3 == 2 && mine < local.size) mixed.add(local[mine++])
        }
        mixed.addAll(local.drop(mine))
        mixed.addAll(world)
        return mixed.distinctBy { it.url }.distinctBy { it.id }
    }

    fun station(id: String): Station? = known[id] ?: favourites.firstOrNull { it.queueId == id }

    /** The most listened stations on [dial], kept for a day; an older copy serves without a connection. */
    suspend fun stations(context: Context, dial: Dial, again: Boolean): List<Station> = withContext(Dispatchers.IO) {
        if (dial.genre && dial.tag != null) return@withContext genre(context, dial.tag, again)
        if (dial.home && dial.tag != null) return@withContext shelf(context, dial.tag, again)
        if (dial.famous) return@withContext famous(context, again)
        val kept = File(File(context.cacheDir, "radio").apply { mkdirs() },
            Integer.toHexString("${dial.country}|${dial.tag}|${dial.search}|${dial.order}|${dial.english}".hashCode()) + ".json")
        if (!again && System.currentTimeMillis() - kept.lastModified() < 86_400_000L) {
            runCatching { parse(kept.readText()) }.getOrNull()?.let { return@withContext it }
        }
        for (server in servers) {
            val url = "$server/json/stations/search".toHttpUrl().newBuilder()
                .addQueryParameter("hidebroken", "true").addQueryParameter("is_https", "true")
                .addQueryParameter("order", dial.order).addQueryParameter("reverse", "true")
                .addQueryParameter("limit", if (dial.country != null) "500" else "120")
            dial.country?.let { url.addQueryParameter("countrycode", it) }
            if (dial.english) url.addQueryParameter("language", "english")
            dial.tag?.let { url.addQueryParameter("tag", it) }
            dial.search?.let { url.addQueryParameter("name", it) }
            val body = get(url.build()) ?: continue
            val found = runCatching { parse(body) }.getOrNull() ?: continue
            if (dial.search == null) kept.writeText(body)
            return@withContext found
        }
        runCatching { parse(kept.readText()) }.getOrDefault(emptyList())
    }

    /** Every country with stations, A to Z, kept for a day. */
    suspend fun countries(context: Context, again: Boolean): List<Land> = withContext(Dispatchers.IO) {
        val kept = File(File(context.cacheDir, "radio").apply { mkdirs() }, "countries.json")
        fun read(json: String): List<Land> {
            val rows = JSONArray(json)
            return (0 until rows.length()).map { rows.getJSONObject(it) }.mapNotNull { o ->
                val code = o.optString("iso_3166_1").uppercase()
                if (code.length != 2 || code.any { it !in 'A'..'Z' }) return@mapNotNull null
                val name = Locale("", code).getDisplayCountry(Locale.ENGLISH).takeIf { it != code } ?: o.optString("name")
                Land(code, name, o.optInt("stationcount"))
            }.filter { it.count > 0 }.distinctBy { it.code }.sortedBy { it.name }
        }
        if (!again && System.currentTimeMillis() - kept.lastModified() < 86_400_000L) {
            runCatching { read(kept.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
        }
        for (server in servers) {
            val body = get("$server/json/countries?hidebroken=true".toHttpUrl()) ?: continue
            val found = runCatching { read(body) }.getOrNull() ?: continue
            kept.writeText(body)
            return@withContext found
        }
        runCatching { read(kept.readText()) }.getOrDefault(emptyList())
    }

    private fun prefs(context: Context) = context.getSharedPreferences("audiomix_radio", Context.MODE_PRIVATE)

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            val rows = JSONArray(prefs(context).getString("favourites", "[]"))
            for (i in 0 until rows.length()) favourites.add(Station.of(rows.getJSONObject(i)))
        }
        tell()
    }

    private fun tell() {
        com.music.bitchord.ui.LiveRadio.likedCount = favourites.size
        com.music.bitchord.ui.LiveRadio.likedArt = favourites.firstOrNull()?.logo
    }

    fun isFavourite(queueId: String): Boolean = favourites.any { it.queueId == queueId }

    fun isFavourite(station: Station): Boolean = favourites.any { it.id == station.id || it.url == station.url }

    /** The player's heart, which only knows the station as a song in the queue. */
    fun favourite(context: Context, song: Song) {
        load(context)
        val id = song.videoId
        val station = favourites.firstOrNull { it.queueId == id } ?: known[id]
            ?: Station(id, song.title, id.substringBefore('#'), song.thumbnailUrl?.takeIf { it.startsWith("http") }, "", "", id.endsWith("hls"))
        favourite(context, station)
    }

    /** Set by the Library to open the page on its liked stations. */
    var openOnLiked = false

    fun favourite(context: Context, station: Station) {
        load(context)
        if (!favourites.removeAll { it.id == station.id || it.url == station.url }) favourites.add(0, station)
        val rows = JSONArray()
        favourites.forEach { rows.put(it.json()) }
        prefs(context).edit().putString("favourites", rows.toString()).apply()
        tell()
    }

    /** Every station met this run, by its id in the queue. */
    private val known = java.util.concurrent.ConcurrentHashMap<String, Station>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var queuing: Job? = null

    /** A live stream's id in the player's queue: its address, marked so nothing saves or caches it. */
    private val Station.queueId: String get() = url.substringBefore('#') + if (hls) "#radio-hls" else "#radio"

    fun idOf(station: Station): String = station.queueId

    fun isRadio(id: String?): Boolean = id != null && id.substringAfter('#', "").startsWith("radio")

    private fun song(station: Station, art: String?): Song {
        known[station.queueId] = station
        return Song(station.queueId, station.name, listOf("Live radio", station.kind).filter { it.isNotBlank() }.joinToString(" · "), art ?: station.logo, null)
    }

    internal suspend fun dressed(context: Context, station: Station): Song =
        song(station, runCatching { Uri.fromFile(RadioArt.cover(context, station)).toString() }.getOrNull())

    /**
     * Puts the station in the main player, then queues stations like it behind it, so next and
     * previous move between them.
     */
    fun play(context: Context, station: Station) {
        playing = station
        status = "Connecting…"
        on = true
        since = System.currentTimeMillis()
        val app = context.applicationContext
        queuing?.cancel()
        queuing = scope.launch {
            val first = dressed(app, station)
            PodcastNav.start(listOf(first), 0)
            val like = coroutineScope { similar(app, station).map { async { dressed(app, it) } }.awaitAll() }
            // Some go before it, so previous has somewhere to go too.
            val before = like.takeLast(like.size / 4)
            BetaPlayback.queueAround(first.videoId, before, like.dropLast(before.size))
        }
        CoroutineScope(Dispatchers.IO).launch { counted(station.id) }
    }

    private val vague = setOf("radio", "fm", "am", "music", "online", "live", "internet radio", "web radio", "station", "zambia")

    /** Mostly stations of the same kind, with one of another kind after every fifth. */
    private suspend fun similar(context: Context, station: Station): List<Station> {
        val kind = station.kind.split(",").map { it.trim().lowercase() }.firstOrNull { it.isNotEmpty() && it !in vague }
        val nearby = station.code.takeIf { it.length == 2 }?.let { stations(context, Dial("Near", country = it), false) }.orEmpty()
        val same = kind?.let { stations(context, Dial(it, tag = it), false) }.orEmpty()
            // Its own country's come first.
            .sortedByDescending { it.code == station.code }
        val main = (if (same.isNotEmpty()) same else nearby).filter { it.url != station.url }.take(30)
        val others = (nearby + stations(context, trending, false))
            .filter { o -> o.url != station.url && (kind == null || !o.kind.contains(kind, true)) && main.none { it.url == o.url } }
            .distinctBy { it.url }.shuffled().take(6)
        val out = ArrayList<Station>()
        var next = 0
        main.forEachIndexed { i, one ->
            out.add(one)
            if (i % 5 == 4 && next < others.size) out.add(others[next++])
        }
        if (main.size < 5) out.addAll(others)
        return out
    }

    /** What the main player is on now, and whether it is sounding. */
    fun follow(id: String?, title: String?, logo: String?, wants: Boolean, buffering: Boolean, failed: Boolean) {
        if (!isRadio(id)) {
            playing = null
            on = false
            status = ""
            return
        }
        if (playing?.queueId != id) since = System.currentTimeMillis()
        playing = known[id] ?: Station(id!!, title.orEmpty(), id.substringBefore('#'), logo, "", "", id.endsWith("hls"))
        on = wants && !failed
        status = when {
            failed -> "This station isn't answering"
            !wants -> "Paused"
            buffering -> "Connecting…"
            else -> "Live"
        }
    }

    fun toggle(context: Context) = BetaPlayback.toggleRadio()

    fun stop(context: Context) {
        queuing?.cancel()
        BetaPlayback.stopRadio()
        playing = null
        on = false
        status = ""
    }

    /** Lets the directory count this listen, which is how it ranks stations. */
    fun counted(id: String) {
        servers.firstNotNullOfOrNull { get("$it/json/url/$id".toHttpUrl()) }
    }
}

