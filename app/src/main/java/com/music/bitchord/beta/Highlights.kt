package com.music.bitchord.beta

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import com.music.bitchord.data.Podcasts
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.Http
import com.music.bitchord.data.PodcastEpisode
import com.music.bitchord.data.PodcastShow
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.podcasts.PodcastNav
import com.music.bitchord.ui.podcasts.song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** A place in the recording (-1 when there is no time), a heading and a few words. */
private class Point(val at: Int, val title: String, val text: String)

/** [quick] ones are read off the show notes; the rest come from listening. */
private class Summary(
    val overview: String,
    val long: String,
    val takeaways: List<String>,
    val chapters: List<Point>,
    val moments: List<Point>,
    val quick: Boolean,
    val topics: List<String>,
)

/**
 * Audiomix's own small service on Cloudflare: it listens to followed shows before they are
 * opened, so their highlights arrive at once and no audio is fetched to the phone.
 */
private const val SERVICE = "https://audiomix-highlights.vernonnsofwa606.workers.dev"

/** The service's answer, or null when it can't be reached or turns the phone away. */
private suspend fun service(key: String, path: String, body: JSONObject): JSONObject? = withContext(Dispatchers.IO) {
    runCatching {
        val request = Request.Builder().url(SERVICE + path).header("x-key", key.trim())
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { res -> if (res.isSuccessful) JSONObject(res.body?.string().orEmpty()) else null }
    }.getOrNull()
}

private val feedsFound = HashMap<Long, String>()

/** The show's feed, looked up in Apple's directory when the show came without one. */
private suspend fun feedOf(show: PodcastShow): String? = show.feed ?: feedsFound[show.id] ?: withContext(Dispatchers.IO) {
    runCatching {
        Http.client.newCall(Request.Builder().url("https://itunes.apple.com/lookup?id=${show.id}").build()).execute().use { res ->
            JSONObject(res.body?.string().orEmpty()).getJSONArray("results").getJSONObject(0).optString("feedUrl").ifBlank { null }
        }
    }.getOrNull()
}?.also { feedsFound[show.id] = it }

/** Asks the service about one episode. With [wait] it listens now; without, it takes its turn. */
private suspend fun askService(key: String, show: PodcastShow, episode: PodcastEpisode, wait: Boolean): JSONObject? = service(
    key, "/episode",
    JSONObject().put("audio", episode.audio).put("show", show.title).put("title", episode.title)
        .put("feed", feedOf(show).orEmpty()).put("wait", wait),
)

/** Keeps what the service made, if it has finished. */
private suspend fun keepResult(context: Context, id: String, answer: JSONObject): Boolean {
    val result = answer.optJSONObject("result")?.toString() ?: return false
    val got = parse(result) ?: return false
    withContext(Dispatchers.IO) { file(context, id).writeText(result) }
    made[id] = got
    return true
}

/** What is being made, by key, and what it is doing now. */
private val working = mutableStateMapOf<String, String>()
private val failed = mutableStateMapOf<String, String>()
private val made = mutableStateMapOf<String, Summary>()
private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
private val jobs = HashMap<String, Job>()

/** Ones made ahead go one at a time. */
private val queue = Mutex()

private val Lilac = Color(0xFF9A8FD1)
private val Sage = Color(0xFF7FB7A4)

/** Listening to a whole episode takes the model a while. */
private val client by lazy {
    Http.client.newBuilder().dns(SecondDns).readTimeout(5, TimeUnit.MINUTES).writeTimeout(5, TimeUnit.MINUTES).callTimeout(0, TimeUnit.SECONDS).build()
}

/** When the phone's own lookup of an address fails, ask Cloudflare or Google by number. */
private object SecondDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> = try {
        Dns.SYSTEM.lookup(hostname)
    } catch (e: UnknownHostException) {
        listOf("https://1.1.1.1/dns-query", "https://8.8.8.8/resolve").firstNotNullOfOrNull { server ->
            runCatching {
                val request = Request.Builder().url("$server?name=$hostname&type=A").header("accept", "application/dns-json").build()
                Http.client.newCall(request).execute().use { res ->
                    val answers = JSONObject(res.body?.string().orEmpty()).getJSONArray("Answer")
                    (0 until answers.length()).map { answers.getJSONObject(it) }.filter { it.optInt("type") == 1 }.map { a ->
                        val parts = a.getString("data").split(".").map { it.toInt().toByte() }.toByteArray()
                        InetAddress.getByAddress(hostname, parts)
                    }.ifEmpty { null }
                }
            }.getOrNull()
        } ?: throw e
    }
}

private fun idOf(show: PodcastShow, episode: PodcastEpisode?) = episode?.audio ?: "book:${show.title}|${show.author}"

private fun unmetered(context: Context): Boolean =
    (context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.isActiveNetworkMetered == false

/** How many may still be made ahead today, so the free limit is left for what is tapped. */
private fun allow(context: Context, full: Boolean): Boolean {
    val prefs = context.getSharedPreferences("audiomix_highlights", Context.MODE_PRIVATE)
    val today = java.time.LocalDate.now().toString()
    if (prefs.getString("stopped", "") == today) return false
    val name = (if (full) "full" else "quick") + today
    val n = prefs.getInt(name, 0)
    if (n >= if (full) 4 else 8) return false
    prefs.edit().putInt(name, n + 1).apply()
    return true
}

/** Makes one before it is asked for: the service does the listening; without it, the phone does. */
private suspend fun ahead(context: Context, key: String, show: PodcastShow, episode: PodcastEpisode) {
    val id = idOf(show, episode)
    val had = made[id] ?: withContext(Dispatchers.IO) { read(context, id) }?.also { made[id] = it }
    if ((had != null && !had.quick) || working.containsKey(id)) return
    val answer = askService(key, show, episode, wait = false)
    if (answer != null) {
        keepResult(context, id, answer)
        return
    }
    val full = unmetered(context)
    if ((had != null && !full) || failed.containsKey(id) || !allow(context, full)) return
    start(context, id, key, show, episode, full, queued = true)
}

/** A show's page gets its newest episodes ready while it is being looked at. */
@Composable
internal fun HighlightsAhead(show: PodcastShow) {
    val context = LocalContext.current.applicationContext
    val key by AppSettings.geminiApiKey.collectAsStateWithLifecycle()
    LaunchedEffect(show.id, key) {
        if (key.isBlank() || show.genre == "Audiobook") return@LaunchedEffect
        delay(1500)
        val episodes = Podcasts.feed(show)?.episodes.orEmpty()
        episodes.take(if (unmetered(context)) 2 else 3).forEach { ahead(context, key, show, it) }
    }
}

/** After the app opens, the newest episode of a few followed shows is made ready. */
internal fun highlightsAtStart(context: Context) {
    scope.launch {
        delay(15_000)
        val key = AppSettings.geminiApiKey.value
        if (key.isBlank()) return@launch
        val followed = com.music.bitchord.ui.home.Loved.shows.filter { it.genre != "Audiobook" }
        // Telling the service what is followed lets it get new episodes ready while the app is shut.
        val list = JSONArray()
        followed.take(20).forEach { show -> feedOf(show)?.let { list.put(JSONObject().put("feed", it).put("title", show.title)) } }
        service(key, "/sync", JSONObject().put("shows", list))
        followed.take(3).forEach { show ->
            val newest = runCatching { Podcasts.feed(show)?.episodes?.firstOrNull() }.getOrNull() ?: return@forEach
            ahead(context, key, show, newest)
        }
    }
}

/**
 * An episode's or chapter's summary, chapters, best moments and notes under tabs. Without an
 * [episode] it is about the whole book, from what the model knows of it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HighlightsCard(show: PodcastShow, episode: PodcastEpisode?) {
    val context = LocalContext.current.applicationContext
    val key by AppSettings.geminiApiKey.collectAsStateWithLifecycle()
    val id = idOf(show, episode)
    var tab by remember(id) { mutableIntStateOf(0) }
    LaunchedEffect(id, key) {
        if (made[id] == null) withContext(Dispatchers.IO) { read(context, id) }?.let { made[id] = it }
        if (key.isBlank() || working.containsKey(id)) return@LaunchedEffect
        val had = made[id]
        // Nothing to tap: it starts by itself.
        if (had == null || (episode != null && had.quick)) start(context, id, key, show, episode, true)
    }
    val ink = MaterialTheme.colorScheme.onBackground
    val soft = ink.copy(alpha = 0.68f)
    val got = made[id]
    val doing = working[id]
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).animateContentSize()) {
        if (episode == null) Text("About this book", color = ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        else {
            val tabs = listOf("Summary", "Chapters", "Moments", "Notes", "Read more")
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                tabs.forEachIndexed { i, name ->
                    Column(Modifier.width(IntrinsicSize.Max).clickable { tab = i }.padding(top = 8.dp)) {
                        Text(name, color = if (tab == i) ink else soft, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(7.dp))
                        Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(if (tab == i) Lilac else Color.Transparent))
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp)) {
            if (tab == 3 && episode != null) {
                Text(episode.about.ifBlank { "No show notes for this episode." }, color = soft, fontSize = 14.sp, lineHeight = 21.sp)
                return@Column
            }
            if (tab == 4 && episode != null) {
                ReadMore(show, episode, got?.topics.orEmpty(), ink, soft)
                return@Column
            }
            if (key.isBlank()) {
                KeyField(ink, soft)
                if (episode == null) ReadMore(show, null, got?.topics.orEmpty(), ink, soft)
                return@Column
            }
            if (doing != null) Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = Lilac, strokeWidth = 2.5.dp, modifier = Modifier.size(18.dp))
                Text(doing, color = soft, fontSize = 13.sp, modifier = Modifier.padding(start = 10.dp).weight(1f))
                Text("Cancel", color = soft, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { jobs.remove(id)?.cancel(); working.remove(id) }.padding(6.dp))
            }
            failed[id]?.let {
                Text(it, color = soft, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
                Action("Try again") { start(context, id, key, show, episode, true, tapped = true) }
            }
            if (got != null) when (tab) {
                0 -> SummaryTab(got, ink, soft)
                1 -> Places(got.chapters, false, show, episode, ink, soft)
                else -> Places(got.moments, true, show, episode, ink, soft)
            }
            if (episode != null && doing == null && failed[id] == null && (got == null || got.quick)) {
                Text(
                    "Chapters and moments aren't ready yet. If the Audiomix service can't be reached, your phone does the listening, which uses data.",
                    color = soft, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 10.dp),
                )
                Action("Get chapters and moments") { start(context, id, key, show, episode, true, tapped = true) }
            }
            if (got != null) Text(
                when {
                    episode == null -> "Made by AI from what it knows about this book. It can be wrong."
                    got.quick -> "Made by AI from the show notes. It can be wrong."
                    else -> "Made by AI from the episode. It can get details wrong."
                },
                color = soft, fontSize = 11.sp, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp),
            )
            if (episode == null) ReadMore(show, null, got?.topics.orEmpty(), ink, soft)
        }
    }
}

@Composable
private fun Action(text: String, onClick: () -> Unit) = Box(
    Modifier.padding(top = 12.dp).fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.onBackground).clickable(onClick = onClick).padding(vertical = 13.dp),
    contentAlignment = Alignment.Center,
) { Text(text, color = MaterialTheme.colorScheme.background, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold) }

private val cardShape = RoundedCornerShape(18.dp)

@Composable
private fun SummaryTab(got: Summary, ink: Color, soft: Color) {
    var detailed by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(cardShape)
            .background(Brush.linearGradient(listOf(Lilac.copy(alpha = 0.24f), Sage.copy(alpha = 0.12f)))).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = Lilac, modifier = Modifier.size(18.dp))
            Text("AI summary", color = ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 8.dp).weight(1f))
            if (got.long.isNotBlank()) Text(
                if (detailed) "Short" else "Detailed", color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(ink.copy(alpha = 0.10f)).clickable { detailed = !detailed }.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        Text(if (detailed) got.long else got.overview, color = ink, fontSize = 15.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 10.dp))
    }
    if (got.takeaways.isNotEmpty()) Text("Key takeaways", color = ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
    got.takeaways.forEachIndexed { i, line ->
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(cardShape).background(ink.copy(alpha = 0.06f)).padding(14.dp)) {
            Text("${i + 1}", color = Lilac, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.width(26.dp))
            Text(line, color = ink, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.weight(1f))
        }
    }
}

/** Chapters, or the best moments as quotes: each plays from where it is. */
@Composable
private fun Places(points: List<Point>, quotes: Boolean, show: PodcastShow, episode: PodcastEpisode?, ink: Color, soft: Color) {
    val play = rememberCoroutineScope()
    points.forEach { point ->
        val timed = episode != null && point.at >= 0
        Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(cardShape).background(ink.copy(alpha = 0.06f)).padding(14.dp)) {
            Text(point.title, color = ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
            if (point.text.isNotBlank()) Text(
                if (quotes) "\u201C${point.text}\u201D" else point.text,
                color = if (quotes) ink else soft, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 6.dp),
            )
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (timed) Row(
                    Modifier.clip(CircleShape).background(ink.copy(alpha = 0.10f)).clickable {
                        val song = episode!!.song(show)
                        if (PodcastNav.playingId != song.videoId) PodcastNav.start(listOf(song), 0)
                        play.launch {
                            // The player takes a moment to take the episode on.
                            repeat(50) {
                                if (PodcastNav.playingId == song.videoId) {
                                    PodcastNav.seek?.invoke(point.at * 1000L)
                                    return@launch
                                }
                                delay(200)
                            }
                        }
                    }.padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.PlayArrow, "Play from here", tint = ink, modifier = Modifier.size(16.dp))
                    Text(clock(point.at), color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
                }
                Spacer(Modifier.weight(1f))
                if (quotes) Text(
                    "Share", color = soft, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { PodcastNav.share?.invoke("\u201C${point.text}\u201D\n${episode?.title.orEmpty()} \u2022 ${show.title}") }.padding(6.dp),
                )
            }
        }
    }
}

/** Without a key there is nothing to ask, so it is asked for right here. */
@Composable
private fun KeyField(ink: Color, soft: Color) {
    val context = LocalContext.current
    var typed by remember { mutableStateOf("") }
    Text("Add your free Google Gemini key to use this.", color = ink, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
    Text(
        "Get a key at aistudio.google.com/apikey", color = Lilac, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clickable {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))) }
        }.padding(vertical = 8.dp),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).clip(CircleShape).background(ink.copy(alpha = 0.08f)).padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (typed.isEmpty()) Text("Paste the key", color = soft, fontSize = 14.sp)
            BasicTextField(typed, { typed = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = TextStyle(color = ink, fontSize = 14.sp), cursorBrush = SolidColor(ink))
        }
        Text(
            "Save", color = ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.clip(CircleShape).clickable { if (typed.isNotBlank()) AppSettings.setGeminiApiKey(typed.trim()) }.padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}

private fun clock(seconds: Int): String =
    if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds % 3600 / 60, seconds % 60)
    else "%d:%02d".format(seconds / 60, seconds % 60)

/** Carries on if the page is left, and saves what comes back. */
private fun start(context: Context, id: String, key: String, show: PodcastShow, episode: PodcastEpisode?, full: Boolean, queued: Boolean = false, tapped: Boolean = false) {
    if (working.containsKey(id)) return
    failed.remove(id)
    working[id] = if (queued) "Waiting its turn" else "Starting"
    jobs[id] = scope.launch {
        try {
            if (queued) queue.withLock { make(context, id, key, show, episode, full) }
            else if (episode == null || !fromService(context, id, key, show, episode)) {
                // Audio is only fetched to the phone unasked on Wi-Fi.
                make(context, id, key, show, episode, episode == null || (full && (tapped || unmetered(context))))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnknownHostException) {
            failed[id] = "Your phone couldn't reach Google Gemini. Check your internet, or turn off any VPN, ad blocker or Private DNS, then try again."
        } catch (e: Exception) {
            val said = e.message?.take(200) ?: "That didn't work."
            failed[id] = said
            // Out of free requests: nothing more is made ahead today.
            if ("free limit" in said) context.getSharedPreferences("audiomix_highlights", Context.MODE_PRIVATE)
                .edit().putString("stopped", java.time.LocalDate.now().toString()).apply()
        } finally {
            working.remove(id)
            jobs.remove(id)
        }
    }
}

/** The highlights by way of the service; false when it can't be had, so the phone takes over. */
private suspend fun fromService(context: Context, id: String, key: String, show: PodcastShow, episode: PodcastEpisode): Boolean {
    working[id] = "Looking for it"
    var answer = askService(key, show, episode, wait = false) ?: return false
    if (keepResult(context, id, answer)) return true
    // Something to read meanwhile, from the show notes.
    if (made[id] == null && episode.about.length > 200) {
        working[id] = "Reading the show notes"
        try {
            make(context, id, key, show, episode, false)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
    working[id] = "Listening for you. This can take a minute or two"
    var misses = 0
    repeat(40) {
        val next = askService(key, show, episode, wait = true)
        if (next == null) {
            if (++misses >= 3) return false
        } else {
            answer = next
            if (keepResult(context, id, answer)) return true
            val said = answer.optString("error")
            if (answer.optString("state") != "working" && said.isNotBlank()) error(said)
        }
        delay(15_000)
    }
    error("Still working on it. Come back in a few minutes.")
}

private suspend fun make(context: Context, id: String, key: String, show: PodcastShow, episode: PodcastEpisode?, full: Boolean) {
    val quick = episode != null && !full
    made[id] = withContext(Dispatchers.IO) {
        val say: (String) -> Unit = { line -> scope.launch { if (working.containsKey(id)) working[id] = line } }
        say("Reaching Gemini")
        // Before any audio is fetched, so no data is spent when Gemini can't be had.
        client.newCall(Request.Builder().url("$GOOGLE/v1beta/models?pageSize=1").header("x-goog-api-key", key.trim()).build()).execute().use { res ->
            if (!res.isSuccessful) error(complaint(res.code, res.body?.string().orEmpty()))
        }
        val audio = episode?.takeIf { full }?.let { upload(context, key, it.audio, say) }
        try {
            say(if (audio == null) "Writing the summary" else "Listening. This can take a minute or two")
            val answer = ask(key, prompt(show, episode, quick), audio)
            val json = JSONObject(answer.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()).put("quick", quick).toString()
            parse(json)?.also { file(context, id).writeText(json) } ?: error("The answer came back empty.")
        } finally {
            audio?.let { remove(key, it.name) }
        }
    }
}

private fun prompt(show: PodcastShow, episode: PodcastEpisode?, quick: Boolean): String {
    val what = when {
        episode == null -> "the audiobook \u201C${show.title}\u201D by ${show.author}, without spoiling the ending. If you don't know this book, say so in the overview and leave the rest empty"
        show.genre == "Audiobook" -> "this recording, \u201C${episode.title}\u201D from the audiobook \u201C${show.title}\u201D by ${show.author}"
        else -> "the podcast episode \u201C${episode.title}\u201D from \u201C${show.title}\u201D"
    }
    val source = if (quick) " Use only these show notes and add nothing to them:\n${episode?.about?.take(4000)}\n" else ""
    val places = if (episode != null && !quick) "\"chapters\": every section in order (4 to 14), each {\"at\": seconds from the start, \"title\", \"text\": 1 to 3 sentences}; " +
        "\"moments\": 3 to 6 of the most striking things said, each {\"at\": seconds, \"title\", \"text\": the words as spoken}. "
    else "Leave \"chapters\" and \"moments\" as empty lists. "
    return "Summarise $what.$source Skip adverts, sponsor messages and greetings. Never invent anything. Plain English, no emojis. " +
        "Answer ONLY with JSON with these keys: \"overview\": 2 sentences; \"detail\": " + (if (quick) "an empty string; " else "2 or 3 full paragraphs; ") +
        "\"takeaways\": 3 to 7 one-sentence points; " +
        "\"topics\": 3 to 5 subjects, people or books discussed, named as their Wikipedia article would be titled; " + places
}

private class Uploaded(val name: String, val uri: String, val type: String)

private const val GOOGLE = "https://generativelanguage.googleapis.com"

/** Fetches the recording to the phone, then hands it to Gemini, which keeps it only until [remove]. */
private suspend fun upload(context: Context, key: String, url: String, say: (String) -> Unit): Uploaded {
    val temp = File.createTempFile("listen", ".audio", context.cacheDir)
    try {
        var type = "audio/mpeg"
        say("Getting the audio")
        client.newCall(Request.Builder().url(url).header("User-Agent", "Audiomix").build()).execute().use { res ->
            if (!res.isSuccessful) error("The audio couldn't be fetched (${res.code}).")
            val body = res.body ?: error("The audio came back empty.")
            val sent = body.contentType()?.let { "${it.type}/${it.subtype}" }.orEmpty()
            type = when {
                "mp4" in sent || "m4a" in sent || "aac" in sent -> "audio/aac"
                "ogg" in sent || "opus" in sent -> "audio/ogg"
                "wav" in sent -> "audio/wav"
                else -> "audio/mpeg"
            }
            val total = body.contentLength()
            temp.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var got = 0L
                var shown = -1L
                val input = body.byteStream()
                while (true) {
                    kotlin.coroutines.coroutineContext.ensureActiveHere()
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    got += n
                    val mb = got / (1024 * 1024)
                    if (mb != shown) {
                        shown = mb
                        say(if (total > 0) "Getting the audio \u2022 $mb of ${total / (1024 * 1024)} MB" else "Getting the audio \u2022 $mb MB")
                    }
                }
            }
        }
        say("Sending it to Gemini \u2022 ${temp.length() / (1024 * 1024)} MB")
        val start = Request.Builder().url("$GOOGLE/upload/v1beta/files").header("x-goog-api-key", key.trim())
            .header("X-Goog-Upload-Protocol", "resumable").header("X-Goog-Upload-Command", "start")
            .header("X-Goog-Upload-Header-Content-Length", temp.length().toString())
            .header("X-Goog-Upload-Header-Content-Type", type)
            .post("{\"file\":{\"display_name\":\"episode\"}}".toRequestBody("application/json".toMediaType())).build()
        val to = client.newCall(start).execute().use { res ->
            if (!res.isSuccessful) error(complaint(res.code, res.body?.string().orEmpty()))
            res.header("X-Goog-Upload-URL") ?: error("Gemini didn't accept the upload.")
        }
        val send = Request.Builder().url(to).header("X-Goog-Upload-Offset", "0").header("X-Goog-Upload-Command", "upload, finalize")
            .post(temp.asRequestBody(type.toMediaType())).build()
        var file = client.newCall(send).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) error(complaint(res.code, text))
            JSONObject(text).getJSONObject("file")
        }
        val name = file.getString("name")
        var waited = 0
        while (file.optString("state") == "PROCESSING" && waited++ < 120) {
            delay(2000)
            val look = Request.Builder().url("$GOOGLE/v1beta/$name").header("x-goog-api-key", key.trim()).build()
            file = client.newCall(look).execute().use { res -> JSONObject(res.body?.string().orEmpty()) }
        }
        if (file.optString("state") != "ACTIVE") error("Gemini couldn't read this audio.")
        return Uploaded(name, file.getString("uri"), type)
    } finally {
        temp.delete()
    }
}

private fun kotlin.coroutines.CoroutineContext.ensureActiveHere() {
    if (this[Job]?.isActive == false) throw CancellationException()
}

private fun remove(key: String, name: String) {
    runCatching {
        client.newCall(Request.Builder().url("$GOOGLE/v1beta/$name").header("x-goog-api-key", key.trim()).delete().build()).execute().close()
    }
}

private fun complaint(code: Int, body: String): String {
    val said = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrNull().orEmpty()
    return when (code) {
        429 -> "Gemini's free limit is used up for now. Try again later."
        401, 403 -> "Gemini refused the key. Check it in Settings."
        else -> "Gemini said ($code): ${said.take(140)}"
    }
}

/** The answer's text. Another model is tried when one is missing or busy. */
private fun ask(key: String, prompt: String, audio: Uploaded?): String {
    val parts = JSONArray()
    if (audio != null) parts.put(JSONObject().put("file_data", JSONObject().put("mime_type", audio.type).put("file_uri", audio.uri)))
    parts.put(JSONObject().put("text", prompt))
    val body = JSONObject()
        .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
        .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("maxOutputTokens", 32768))
        .toString()
    var last = "Gemini didn't answer."
    for (model in listOf("gemini-flash-latest", "gemini-flash-lite-latest", "gemini-2.5-flash")) {
        val request = Request.Builder().url("$GOOGLE/v1beta/models/$model:generateContent").header("x-goog-api-key", key.trim())
            .post(body.toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (res.isSuccessful) {
                val answer = runCatching {
                    val said = JSONObject(text).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                    (0 until said.length()).joinToString("") { said.getJSONObject(it).optString("text") }
                }.getOrNull()
                if (!answer.isNullOrBlank()) return answer
                last = "Gemini sent an empty answer."
            } else {
                last = complaint(res.code, text)
                if (res.code == 401 || res.code == 403) error(last)
            }
        }
    }
    error(last)
}

private fun parse(json: String): Summary? = runCatching {
    val o = JSONObject(json)
    fun places(name: String): List<Point> {
        val list = o.optJSONArray(name) ?: return emptyList()
        return (0 until list.length()).mapNotNull { list.optJSONObject(it) }.map { Point(it.optInt("at", -1), it.optString("title").trim(), it.optString("text").trim()) }
    }
    val list = o.optJSONArray("takeaways") ?: JSONArray()
    val takeaways = (0 until list.length()).map { list.optString(it).trim() }.filter { it.isNotBlank() }
    val about = o.optJSONArray("topics") ?: JSONArray()
    val topics = (0 until about.length()).map { about.optString(it).trim() }.filter { it.isNotBlank() }
    Summary(o.optString("overview").trim(), o.optString("detail").trim(), takeaways, places("chapters"), places("moments"), o.optBoolean("quick"), topics)
        .takeIf { it.overview.isNotBlank() || takeaways.isNotEmpty() }
}.getOrNull()

private fun file(context: Context, id: String): File {
    val dir = File(context.filesDir, "highlights2").apply { mkdirs() }
    val name = java.security.MessageDigest.getInstance("SHA-1").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
    return File(dir, "$name.json")
}

private fun read(context: Context, id: String): Summary? =
    file(context, id).takeIf { it.exists() }?.let { parse(it.readText()) }

/** One Wikipedia article. */
private class Reading(val title: String, val about: String, val url: String, val art: String?)

private val readings = mutableStateMapOf<String, List<Reading>>()

private fun wikipedia(query: String): Reading? {
    val url = "https://en.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=1" +
        "&prop=pageimages%7Cdescription%7Cinfo&inprop=url&pithumbsize=200&gsrsearch=" + Uri.encode(query.take(200))
    val request = Request.Builder().url(url).header("User-Agent", "Audiomix (https://github.com/Jamell-V/Audiomix)").build()
    return client.newCall(request).execute().use { res ->
        if (!res.isSuccessful) error("Wikipedia said ${res.code}")
        val pages = JSONObject(res.body?.string().orEmpty()).optJSONObject("query")?.optJSONObject("pages") ?: return null
        val page = pages.optJSONObject(pages.keys().next()) ?: return null
        Reading(page.optString("title"), page.optString("description"), page.optString("fullurl"), page.optJSONObject("thumbnail")?.optString("source"))
    }
}

/** Where to read further: Wikipedia on what is talked about, then articles, news and research. */
@Composable
private fun ReadMore(show: PodcastShow, episode: PodcastEpisode?, topics: List<String>, ink: Color, soft: Color) {
    val context = LocalContext.current
    val book = episode == null || show.genre == "Audiobook"
    val queries = remember(show.id, episode?.audio, topics) {
        val main = if (book) listOf(show.title, show.author) else if (topics.isEmpty()) listOf(show.title, episode!!.title) else listOf(show.title)
        (topics.take(5) + main).filter { it.isNotBlank() }.distinct()
    }
    val found by produceState(readings[queries.joinToString("|")], queries) {
        val name = queries.joinToString("|")
        value = readings[name]
        if (value == null) value = withContext(Dispatchers.IO) {
            val answers = queries.map { runCatching { wikipedia(it) } }
            // A list is kept only when Wikipedia was reached.
            val list = answers.mapNotNull { it.getOrNull() }.distinctBy { it.url }
            if (answers.any { it.isSuccess }) readings[name] = list
            list
        }
    }
    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
    val subject = if (book) "${show.title} ${show.author}" else topics.firstOrNull() ?: episode!!.title
    Text("On Wikipedia", color = ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 14.dp))
    val list = found
    if (list == null) Text("Finding articles", color = soft, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
    else if (list.isEmpty()) Text("No Wikipedia article came up. Try the searches below.", color = soft, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
    list?.forEach { article ->
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp).clip(cardShape).background(ink.copy(alpha = 0.06f)).clickable { open(article.url) }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Lilac.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                Text(article.title.take(1), color = ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                if (article.art != null) AsyncImage(article.art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(article.title, color = ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                if (article.about.isNotBlank()) Text(article.about, color = soft, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
    Text("More on the web", color = ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 18.dp))
    listOf(
        "Articles" to "https://www.google.com/search?q=",
        "News coverage" to "https://news.google.com/search?q=",
        "Research papers" to "https://scholar.google.com/scholar?q=",
    ).forEach { (name, search) ->
        Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(cardShape).background(ink.copy(alpha = 0.06f)).clickable { open(search + Uri.encode(subject)) }.padding(14.dp)) {
            Text(name, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(subject, color = soft, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
    Spacer(Modifier.height(12.dp))
}
