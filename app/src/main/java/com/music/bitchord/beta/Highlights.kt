package com.music.bitchord.beta

import android.content.Context
import android.content.Intent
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

/** One thing worth knowing: where it is heard (-1 when there is no time), a heading and a few words. */
private class Point(val at: Int, val title: String, val text: String)

private class Highlights(val overview: String, val points: List<Point>)

/** What is being made, by key, and what it is doing now. */
private val working = mutableStateMapOf<String, String>()
private val failed = mutableStateMapOf<String, String>()
private val made = mutableStateMapOf<String, Highlights>()
private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
private val jobs = HashMap<String, Job>()

private val Lilac = Color(0xFF9A8FD1)
private val Sage = Color(0xFF7FB7A4)

/** Listening to a whole episode takes the model a while. */
private val client by lazy {
    Http.client.newBuilder().readTimeout(5, TimeUnit.MINUTES).writeTimeout(5, TimeUnit.MINUTES).callTimeout(0, TimeUnit.SECONDS).build()
}

/**
 * The Highlights card. With an [episode] the audio itself is listened to; without one it is
 * about the whole book, from what the model knows of it.
 */
@Composable
internal fun HighlightsCard(show: PodcastShow, episode: PodcastEpisode?) {
    val context = LocalContext.current.applicationContext
    val key by AppSettings.geminiApiKey.collectAsStateWithLifecycle()
    var detailed by remember { mutableStateOf(false) }
    val book = show.genre == "Audiobook"
    val id = (episode?.audio ?: "book:${show.title}|${show.author}") + if (detailed) "|detailed" else "|short"
    LaunchedEffect(id) {
        if (made[id] == null) withContext(Dispatchers.IO) { read(context, id) }?.let { made[id] = it }
    }
    val ink = MaterialTheme.colorScheme.onBackground
    val soft = ink.copy(alpha = 0.68f)
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).clip(shape)
            .background(Brush.linearGradient(listOf(Lilac.copy(alpha = 0.22f), Sage.copy(alpha = 0.12f))))
            .border(1.dp, Brush.linearGradient(listOf(Lilac.copy(alpha = 0.55f), Sage.copy(alpha = 0.25f))), shape)
            .animateContentSize().padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Lilac, Sage))), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(if (episode == null) "Book highlights" else "Highlights", color = ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    when {
                        episode == null -> "The big ideas, without spoiling the listen"
                        book -> "What this part covers"
                        else -> "What this episode says"
                    },
                    color = soft, fontSize = 12.sp,
                )
            }
        }
        if (key.isBlank()) {
            KeyField(ink, soft)
            return@Column
        }
        Row(Modifier.padding(top = 14.dp).fillMaxWidth().clip(CircleShape).background(ink.copy(alpha = 0.08f)).padding(3.dp)) {
            listOf("Short", "Detailed").forEachIndexed { i, name ->
                val on = detailed == (i == 1)
                Box(
                    Modifier.weight(1f).clip(CircleShape).background(if (on) ink.copy(alpha = 0.16f) else Color.Transparent)
                        .clickable { detailed = i == 1 }.padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(name, color = if (on) ink else soft, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            }
        }
        val doing = working[id]
        val got = made[id]
        when {
            doing != null -> Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = Lilac, strokeWidth = 2.5.dp, modifier = Modifier.size(20.dp))
                Text(doing, color = ink, fontSize = 14.sp, modifier = Modifier.padding(start = 12.dp).weight(1f))
                Text("Cancel", color = soft, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { jobs.remove(id)?.cancel(); working.remove(id) }.padding(6.dp))
            }
            got != null -> Result(got, show, episode, ink, soft)
            else -> {
                failed[id]?.let { Text(it, color = soft, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 12.dp)) }
                Box(
                    Modifier.padding(top = 14.dp).fillMaxWidth().clip(CircleShape).background(ink)
                        .clickable { start(context, id, key, show, episode, detailed) }.padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (failed[id] != null) "Try again" else "Get highlights",
                        color = MaterialTheme.colorScheme.background, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
                    )
                }
                if (episode != null) Text(
                    "Uses data: the audio is downloaded and sent to Google Gemini. Best on Wi-Fi.",
                    color = soft, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun Result(got: Highlights, show: PodcastShow, episode: PodcastEpisode?, ink: Color, soft: Color) {
    val play = rememberCoroutineScope()
    if (got.overview.isNotBlank()) Text(got.overview, color = ink, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 16.dp))
    got.points.forEach { point ->
        val timed = episode != null && point.at >= 0
        Row(
            Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = timed) {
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
            },
        ) {
            Box(Modifier.padding(top = 7.dp).size(7.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Lilac, Sage))))
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                if (point.title.isNotBlank()) Text(point.title, color = ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                if (point.text.isNotBlank()) Text(point.text, color = soft, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 2.dp))
                if (timed) Row(
                    Modifier.padding(top = 6.dp).clip(CircleShape).background(ink.copy(alpha = 0.10f)).padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.PlayArrow, "Play from here", tint = ink, modifier = Modifier.size(15.dp))
                    Text(clock(point.at), color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 3.dp))
                }
            }
        }
    }
    Text(
        if (episode == null) "Made by AI from what it knows about this book. It can be wrong." else "Made by AI. It can get details wrong.",
        color = soft, fontSize = 11.sp, modifier = Modifier.padding(top = 16.dp),
    )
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
private fun start(context: Context, id: String, key: String, show: PodcastShow, episode: PodcastEpisode?, detailed: Boolean) {
    failed.remove(id)
    working[id] = "Starting"
    jobs[id] = scope.launch {
        try {
            val answer = withContext(Dispatchers.IO) {
                val say: (String) -> Unit = { line -> scope.launch { if (working.containsKey(id)) working[id] = line } }
                val audio = episode?.let { upload(context, key, it.audio, say) }
                try {
                    say(if (audio == null) "Thinking about the book" else "Listening. This can take a minute or two")
                    val answer = ask(key, prompt(show, episode, detailed), audio)
                    parse(answer)?.also { file(context, id).writeText(answer) }
                } finally {
                    audio?.let { remove(key, it.name) }
                }
            } ?: error("The answer came back unreadable.")
            made[id] = answer
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed[id] = e.message?.take(200) ?: "That didn't work."
        } finally {
            working.remove(id)
            jobs.remove(id)
        }
    }
}

private fun prompt(show: PodcastShow, episode: PodcastEpisode?, detailed: Boolean): String {
    val what = when {
        episode == null -> "the audiobook \u201C${show.title}\u201D by ${show.author}. Give its main ideas, characters and themes without spoiling the ending"
        show.genre == "Audiobook" -> "this recording, \u201C${episode.title}\u201D from the audiobook \u201C${show.title}\u201D by ${show.author}"
        else -> "this recording, the podcast episode \u201C${episode.title}\u201D from \u201C${show.title}\u201D"
    }
    val length = if (detailed) "Be detailed: an overview of 4 to 6 sentences, then 10 to 20 points in the order they come, each with 2 to 4 sentences of real substance."
    else "Be short: an overview of 2 sentences, then 5 to 7 points of one sentence each."
    return "Write highlights of $what. $length Skip adverts, sponsor messages and greetings. Only say what is true of it; never invent. " +
        "Write in plain English with no emojis. " +
        (if (episode == null) "" else "For each point give \"at\": the number of seconds from the start of the recording where it begins. ") +
        "Answer ONLY with JSON like {\"overview\": \"...\", \"points\": [{\"at\": 0, \"title\": \"...\", \"text\": \"...\"}]}." +
        if (episode == null) " Leave \"at\" out. If you don't know this book, say so in the overview and give no points." else ""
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

private fun parse(answer: String): Highlights? = runCatching {
    val o = JSONObject(answer.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
    val list = o.optJSONArray("points") ?: JSONArray()
    val points = (0 until list.length()).map { i ->
        val p = list.getJSONObject(i)
        Point(p.optInt("at", -1), p.optString("title").trim(), p.optString("text").trim())
    }
    Highlights(o.optString("overview").trim(), points).takeIf { it.overview.isNotBlank() || points.isNotEmpty() }
}.getOrNull()

private fun file(context: Context, id: String): File {
    val dir = File(context.filesDir, "highlights").apply { mkdirs() }
    val name = java.security.MessageDigest.getInstance("SHA-1").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
    return File(dir, "$name.json")
}

private fun read(context: Context, id: String): Highlights? =
    file(context, id).takeIf { it.exists() }?.let { parse(it.readText()) }
