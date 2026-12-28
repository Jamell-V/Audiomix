package com.music.bitchord.beta

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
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
    val country: String, val kind: String, val hls: Boolean,
) {
    fun json(): JSONObject = JSONObject().put("stationuuid", id).put("name", name).put("url_resolved", url)
        .put("favicon", logo.orEmpty()).put("country", country).put("tags", kind).put("hls", if (hls) 1 else 0)

    companion object {
        fun of(o: JSONObject) = Station(
            o.optString("stationuuid"), o.optString("name").trim(), o.optString("url_resolved"),
            o.optString("favicon").takeIf { it.startsWith("https://") }, o.optString("country"),
            o.optString("tags").split(",").take(3).filter { it.isNotBlank() }.joinToString(", "), o.optInt("hls") == 1,
        )
    }
}

/** A set of stations: a country, a kind, a search, or what's rising. */
internal data class Dial(
    val name: String, val country: String? = null, val tag: String? = null,
    val search: String? = null, val order: String = "clickcount",
)

/** A country in the directory, and how many stations it has. */
internal class Land(val code: String, val name: String, val count: Int) {
    /** The flag, made from the country's two letters. */
    val flag: String get() = code.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}

/** Stations from the free Radio Browser directory, and the one that is on. */
internal object Radio {
    val trending = Dial("Trending", order = "clicktrend")
    val world = Dial("World")
    val zambia = Dial("Zambia", country = "ZM")
    val kinds = listOf(
        Dial("Music", tag = "music"), Dial("Education", tag = "education"), Dial("News", tag = "news"),
        Dial("Sports", tag = "sport"), Dial("Gospel", tag = "gospel"),
    )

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

    /** The most listened stations on [dial], kept for a day; an older copy serves without a connection. */
    suspend fun stations(context: Context, dial: Dial, again: Boolean): List<Station> = withContext(Dispatchers.IO) {
        val kept = File(File(context.cacheDir, "radio").apply { mkdirs() },
            Integer.toHexString("${dial.country}|${dial.tag}|${dial.search}|${dial.order}".hashCode()) + ".json")
        if (!again && System.currentTimeMillis() - kept.lastModified() < 86_400_000L) {
            runCatching { parse(kept.readText()) }.getOrNull()?.let { return@withContext it }
        }
        for (server in servers) {
            val url = "$server/json/stations/search".toHttpUrl().newBuilder()
                .addQueryParameter("hidebroken", "true").addQueryParameter("is_https", "true")
                .addQueryParameter("order", dial.order).addQueryParameter("reverse", "true")
                .addQueryParameter("limit", if (dial.country != null) "500" else "120")
            dial.country?.let { url.addQueryParameter("countrycode", it) }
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
    }

    fun favourite(context: Context, station: Station) {
        if (!favourites.removeAll { it.id == station.id }) favourites.add(0, station)
        val rows = JSONArray()
        favourites.forEach { rows.put(it.json()) }
        prefs(context).edit().putString("favourites", rows.toString()).apply()
    }

    private fun send(context: Context, action: String, station: Station? = null) {
        val intent = Intent().setComponent(ComponentName(context, RadioService::class.java)).setAction(action)
        station?.let { intent.putExtra("station", it.json().toString()) }
        runCatching { context.startService(intent) }
    }

    fun play(context: Context, station: Station) {
        playing = station
        status = "Connecting…"
        on = true
        BetaPlayback.pauseMusic()
        send(context, RadioService.PLAY, station)
    }

    fun toggle(context: Context) {
        val station = playing ?: return
        if (on) send(context, RadioService.PAUSE) else play(context, station)
    }

    fun stop(context: Context) {
        send(context, RadioService.STOP)
        playing = null
        on = false
        status = ""
    }

    /** Music started elsewhere; the radio gives way. */
    fun quiet(context: Context) {
        if (on) send(context, RadioService.PAUSE)
    }

    /** Lets the directory count this listen, which is how it ranks stations. */
    fun counted(id: String) {
        servers.firstNotNullOfOrNull { get("$it/json/url/$id".toHttpUrl()) }
    }
}

/**
 * The radio's own player, so a station carries on with the screen off and shows in the
 * notification. It is kept apart from the music player: a live stream is never cached,
 * downloaded ahead or added to the listening history.
 */
class RadioService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                if (Radio.playing == null) return
                Radio.on = p.playWhenReady && p.playbackState != Player.STATE_IDLE && p.playbackState != Player.STATE_ENDED
                Radio.status = when {
                    p.playerError != null -> "This station isn't answering"
                    !p.playWhenReady -> "Paused"
                    p.playbackState == Player.STATE_BUFFERING -> "Connecting…"
                    else -> "Live"
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Radio.on = false
                Radio.status = "This station isn't answering"
            }
        })
        val made = MediaSession.Builder(this, player).setId("audiomix-radio")
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            made.setSessionActivity(PendingIntent.getActivity(this, 41, it, PendingIntent.FLAG_IMMUTABLE))
        }
        session = made.build().also(::addSession)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val player = session?.player ?: return START_NOT_STICKY
        when (intent?.action) {
            PLAY -> runCatching {
                val station = Station.of(JSONObject(intent.getStringExtra("station")!!))
                val item = MediaItem.Builder().setMediaId(station.id).setUri(station.url)
                    .setMediaMetadata(
                        MediaMetadata.Builder().setTitle(station.name).setArtist("Live radio")
                            .setArtworkUri(station.logo?.let(Uri::parse)).build(),
                    )
                if (station.hls) item.setMimeType(MimeTypes.APPLICATION_M3U8)
                player.setMediaItem(item.build())
                player.prepare()
                player.play()
                Thread { Radio.counted(station.id) }.start()
            }
            PAUSE -> player.pause()
            STOP -> {
                player.stop()
                player.clearMediaItems()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        session?.let { it.player.release(); it.release() }
        session = null
        Radio.on = false
        super.onDestroy()
    }

    companion object {
        const val PLAY = "com.audiomix.radio.PLAY"
        const val PAUSE = "com.audiomix.radio.PAUSE"
        const val STOP = "com.audiomix.radio.STOP"
    }
}
