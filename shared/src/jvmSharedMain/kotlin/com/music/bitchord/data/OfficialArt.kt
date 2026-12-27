package com.music.bitchord.data

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Audiomix: the published cover of a song, audiobook or show, where one can be matched with
 * confidence, for where YouTube only has a frame of a video. With no sure match the video's
 * own picture stays, rather than a wrong cover.
 */
object OfficialArt {
    /** Videos the long-form search listed: true for an audiobook, false for a show. */
    val longForm = ConcurrentHashMap<String, Boolean>()

    private val video = Regex("""ytimg\.com/vi(?:_webp)?/([\w-]{11})/""")
    private val asked = Semaphore(8)
    private val later = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val waiting = java.util.concurrent.atomic.AtomicInteger()
    private val oneAtATime = Semaphore(1)

    /** The frame's cover when it has been found before; never asks. */
    fun knownFrame(url: String): String? = video.find(url)?.groupValues?.get(1)?.let { known["frame|$it"]?.ifEmpty { null } }

    /** Looks for a frame's cover behind everything else; a crowd of them is let go. */
    fun lookLater(url: String) {
        val id = video.find(url)?.groupValues?.get(1) ?: return
        if (known.containsKey("frame|$id")) return
        if (waiting.incrementAndGet() > 12) {
            waiting.decrementAndGet()
            return
        }
        later.launch {
            try {
                oneAtATime.withPermit { forFrame(url) }
            } finally {
                waiting.decrementAndGet()
            }
        }
    }
    private val file by lazy { File(System.getProperty("java.io.tmpdir") ?: ".", "audiomix_covers2") }
    private val known by lazy {
        ConcurrentHashMap<String, String>().also { map ->
            runCatching {
                file.readLines().forEach { line -> line.split('\t', limit = 2).takeIf { it.size == 2 }?.let { map[it[0]] = it[1] } }
            }
        }
    }

    fun cached(kind: String, title: String, artist: String): String? = known["$kind|$title|$artist"]?.ifEmpty { null }

    /** [kind] is "song", "podcast" (where [title] is the show's name) or "audiobook". */
    suspend fun find(kind: String, title: String, artist: String): String? = remember("$kind|$title|$artist") {
        when (kind) {
            "podcast" -> showCover(title)
            "audiobook" -> bookCover(title)
            else -> songCover(title, artist)
        }
    }

    /** The official cover for the video frame at [url], or null to keep the frame. */
    suspend fun forFrame(url: String): String? {
        val id = video.find(url)?.groupValues?.get(1) ?: return null
        return remember("frame|$id") { lookUp(id) }
    }

    /** "" is a search that found no cover. A failed request is not remembered. */
    private suspend fun remember(key: String, search: () -> String): String? {
        known[key]?.let { return it.ifEmpty { null } }
        return withContext(Dispatchers.IO) {
            asked.withPermit {
                val found = runCatching(search).getOrNull() ?: return@withPermit null
                known[key] = found
                val line = key.replace('\t', ' ').replace('\n', ' ') + "\t" + found + "\n"
                runCatching { synchronized(this@OfficialArt) { file.appendText(line) } }
                found.ifEmpty { null }
            }
        }
    }

    private fun lookUp(id: String): String {
        val about = get("https://www.youtube.com/oembed?format=json&url=" + enc("https://www.youtube.com/watch?v=$id"))
        val title = about.text("title")
        val author = about.text("author_name").removeSuffix(" - Topic").removeSuffix("VEVO").trim()
        val book = longForm[id] ?: title.contains(Regex("audio ?book", RegexOption.IGNORE_CASE))
        return when {
            book -> bookCover(title)
            longForm[id] == false -> showCover(author)
            else -> songCover(title, author)
        }
    }

    private fun songCover(title: String, author: String): String {
        val dash = title.split(Regex(" [-–—] "), limit = 2)
        val artist = plain(if (dash.size == 2) dash[0] else author.substringBefore(','))
        val track = plain(dash.last())
        if (artist.isEmpty() || track.isEmpty()) return ""
        val hits = get("https://api.deezer.com/search?limit=8&q=" + enc("$artist $track"))["data"]!!.jsonArray
        val hit = hits.map { it.jsonObject }.firstOrNull {
            val by = plain(it["artist"]!!.jsonObject.text("name"))
            plain(it.text("title")) == track && by.isNotEmpty() && (" $artist ".contains(" $by ") || " $by ".contains(" $artist "))
        }
        return hit?.get("album")?.jsonObject?.text("cover_xl").orEmpty()
    }

    private fun bookCover(title: String): String {
        val apple = runCatching { appleBookCover(title) }
        apple.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        // Apple turns away a crowd of questions; Open Library has the classics too.
        val main = plain(title.split('|', '[', '(', '–', '—', ':').first().split(" - ", " by ").first())
        if (main.isEmpty()) return apple.getOrThrow()
        val doc = get("https://openlibrary.org/search.json?limit=5&fields=title,cover_i&title=" + enc(main))["docs"]!!.jsonArray
            .map { it.jsonObject }.firstOrNull { it["cover_i"] != null && plain(it.text("title")).startsWith(main) }
        return doc?.let { "https://covers.openlibrary.org/b/id/${it.text("cover_i")}-L.jpg" } ?: apple.getOrThrow()
    }

    private fun appleBookCover(title: String): String {
        val whole = " ${plain(title)} "
        val main = title.split('|', '[', '(', '–', '—', ':').first().split(" - ", " by ").first()
        val term = plain(main).ifEmpty { plain(title) }
        if (term.isEmpty()) return ""
        val hit = itunes("audiobook", term).firstOrNull {
            val name = plain(it.text("collectionName").substringBefore(':'))
            val writer = plain(it.text("artistName")).substringAfterLast(' ')
            // The whole book name must be in the video's title, with its author or a long name.
            name.length >= 5 && whole.contains(" $name ") && (whole.contains(" $writer ") || name.count { c -> c == ' ' } >= 2)
        }
        return hit?.text("artworkUrl100")?.replace("100x100bb", "600x600bb").orEmpty()
    }

    private fun showCover(author: String): String {
        val name = plain(author)
        if (name.isEmpty()) return ""
        val hit = itunes("podcast", name).firstOrNull { plain(it.text("collectionName")) == name }
        return hit?.text("artworkUrl600").orEmpty()
    }

    private fun itunes(media: String, term: String): List<JsonObject> =
        get("https://itunes.apple.com/search?limit=15&media=$media&term=" + enc(term))["results"]!!.jsonArray.map { it.jsonObject }

    /** Names compared bare: no brackets, video labels, featured artists or punctuation. */
    private fun plain(s: String): String = s.lowercase()
        .replace(Regex("""\([^)]*\)|\[[^\]]*]"""), " ")
        .replace(Regex("""\b(official|music|video|audio ?book|audio|lyrics?|visuali[sz]er|full|hd|4k)\b"""), " ")
        .replace(Regex("""\b(feat|ft)\b\.?.*$"""), " ")
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.content.orEmpty()

    private fun get(url: String): JsonObject {
        val at = URL(url).openConnection() as HttpURLConnection
        at.connectTimeout = 3_000
        at.readTimeout = 4_000
        try {
            return Json.parseToJsonElement(at.inputStream.bufferedReader().use { it.readText() }).jsonObject
        } finally {
            at.disconnect()
        }
    }
}
