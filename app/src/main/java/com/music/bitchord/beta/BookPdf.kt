package com.music.bitchord.beta

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.music.bitchord.data.PodcastShow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** The PDF kept with each audiobook, and the free texts that can be fetched for one. */
object BookPdf {
    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    }

    private fun key(show: PodcastShow) = show.title.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(60).ifBlank { show.id.toString() }

    fun file(context: Context, show: PodcastShow) = File(File(context.filesDir, "book_pdfs").apply { mkdirs() }, key(show) + ".pdf")

    /** Puts [from] in place only if it opens as a PDF, so a broken file never replaces a good one. */
    private fun keep(from: File, to: File): Boolean {
        val good = runCatching {
            ParcelFileDescriptor.open(from, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { it.pageCount > 0 } }
        }.getOrDefault(false)
        if (good) from.renameTo(to) else from.delete()
        return good
    }

    suspend fun add(context: Context, show: PodcastShow, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val part = File(context.cacheDir, "picked.pdf")
        runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input -> part.outputStream().use { input.copyTo(it) } }
            keep(part, file(context, show))
        }.getOrDefault(false)
    }

    private fun text(url: String): String? = runCatching {
        client.newCall(Request.Builder().url(url).header("User-Agent", "Audiomix").build()).execute()
            .use { if (it.isSuccessful) it.body?.string() else null }
    }.getOrNull()

    private fun words(s: String) = s.replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim()

    /** Openly readable copies on the Internet Archive, as identifier to title. Null when it can't be reached. */
    suspend fun find(show: PodcastShow): List<Pair<String, String>>? = withContext(Dispatchers.IO) {
        val query = "title:(${words(show.title)}) AND creator:(${words(show.author.substringAfterLast(' '))}) " +
            "AND mediatype:texts AND format:(\"Text PDF\") AND NOT access-restricted-item:true"
        val url = "https://archive.org/advancedsearch.php?q=" + URLEncoder.encode(query, "UTF-8") +
            "&fl%5B%5D=identifier&fl%5B%5D=title&sort%5B%5D=downloads+desc&rows=8&output=json"
        runCatching {
            val docs = JSONObject(text(url)!!).getJSONObject("response").getJSONArray("docs")
            List(docs.length()) { docs.getJSONObject(it).let { d -> d.getString("identifier") to d.optString("title") } }
        }.getOrNull()
    }

    suspend fun download(context: Context, show: PodcastShow, id: String, onProgress: (Float) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val part = File(context.cacheDir, "fetched.pdf")
        runCatching {
            val files = JSONObject(text("https://archive.org/metadata/$id")!!).getJSONArray("files")
            val name = (0 until files.length()).map { files.getJSONObject(it) }
                .first { it.optString("name").endsWith(".pdf", true) && it.optString("private") != "true" }
                .getString("name")
            val url = "https://archive.org/download/$id/" + Uri.encode(name, "/")
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                check(response.isSuccessful)
                val body = response.body!!
                val total = body.contentLength()
                check(total < 200_000_000)
                body.byteStream().use { input ->
                    part.outputStream().use { out ->
                        val buffer = ByteArray(65_536)
                        var done = 0L
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            done += n
                            if (total > 0) onProgress(done.toFloat() / total)
                        }
                    }
                }
            }
            keep(part, file(context, show))
        }.getOrDefault(false)
    }

    /** The words of chapter [chapter] (from 0) of this book, from Project Gutenberg, or null if it isn't there. */
    suspend fun chapterText(show: PodcastShow, chapter: Int): String? = withContext(Dispatchers.IO) {
        runCatching {
            val search = "https://gutendex.com/books?search=" + URLEncoder.encode("${words(show.title)} ${words(show.author.substringAfterLast(' '))}", "UTF-8")
            val formats = JSONObject(text(search)!!).getJSONArray("results").getJSONObject(0).getJSONObject("formats")
            val link = formats.keys().asSequence().first { it.startsWith("text/plain") }
            var book = text(formats.getString(link))!!.replace("\r", "")
            book = book.substringAfter("*** START OF", book).substringBefore("*** END OF")
            // A contents list also says "Chapter": only long stretches are real chapters.
            val chapters = book.split(Regex("(?m)^\\s*(?=(CHAPTER|Chapter) )")).filter { it.length > 2_000 }
            val part = chapters.getOrNull(chapter) ?: book.drop(2_000).take(12_000)
            // Lines are wrapped in these files; only blank lines end a paragraph.
            part.take(20_000).replace(Regex("(?<!\n)\n(?!\n)"), " ")
        }.getOrNull()
    }
}
