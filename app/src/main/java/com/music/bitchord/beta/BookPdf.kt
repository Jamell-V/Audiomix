package com.music.bitchord.beta

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.StaticLayout
import android.text.TextPaint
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

    /** Like [text], saying how far it has got when the server says how long it is. */
    private fun long(url: String, onProgress: (Float) -> Unit): String? = runCatching {
        client.newCall(Request.Builder().url(url).header("User-Agent", "Audiomix").header("Accept-Encoding", "identity").build()).execute().use { response ->
            check(response.isSuccessful)
            val body = response.body!!
            val total = body.contentLength()
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(32_768)
            body.byteStream().use { input ->
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (total > 0) onProgress(out.size().toFloat() / total)
                }
            }
            out.toString("UTF-8")
        }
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

    /** This book's whole text from Project Gutenberg's free library, or null if it isn't there. */
    private fun gutenberg(show: PodcastShow, onProgress: (Float) -> Unit = {}): String? = runCatching {
        val search = "https://gutendex.com/books?search=" + URLEncoder.encode("${words(show.title)} ${words(show.author.substringAfterLast(' '))}", "UTF-8")
        val formats = JSONObject(text(search)!!).getJSONArray("results").getJSONObject(0).getJSONObject("formats")
        val link = formats.keys().asSequence().first { it.startsWith("text/plain") }
        val book = long(formats.getString(link), onProgress)!!.replace("\r", "")
        // Lines are wrapped in these files; only blank lines end a paragraph.
        book.substringAfter("*** START OF", book).substringAfter('\n').substringBefore("*** END OF")
    }.getOrNull()

    private fun unwrap(s: String) = s.replace(Regex("(?<!\n)\n(?!\n)"), " ")

    /** The words of chapter [chapter] (from 0) of this book, or null if the book isn't there. */
    suspend fun chapterText(show: PodcastShow, chapter: Int): String? = withContext(Dispatchers.IO) {
        val book = gutenberg(show) ?: return@withContext null
        // A contents list also says "Chapter": only long stretches are real chapters.
        val chapters = book.split(Regex("(?m)^\\s*(?=(CHAPTER|Chapter) )")).filter { it.length > 2_000 }
        unwrap((chapters.getOrNull(chapter) ?: book.drop(2_000).take(12_000)).take(20_000))
    }

    /** Gets this book from a free library: Gutenberg's text first, then a scan from the Internet Archive. */
    suspend fun fetch(context: Context, show: PodcastShow, onProgress: (Float) -> Unit): Boolean {
        if (fromGutenberg(context, show, onProgress)) return true
        onProgress(0f)
        return find(show).orEmpty().take(3).any { (id, _) -> download(context, show, id, onProgress) }
    }

    /** Lays the free text out as pages, so it opens in the same reader as any PDF. */
    private suspend fun fromGutenberg(context: Context, show: PodcastShow, onProgress: (Float) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val book = gutenberg(show) { onProgress(0.6f * it) }?.let { unwrap(it).replace(Regex("\n{3,}"), "\n\n").trim() } ?: return@withContext false
        val part = File(context.cacheDir, "made.pdf")
        runCatching {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14f; typeface = Typeface.SERIF; color = Color.BLACK }
            val layout = StaticLayout.Builder.obtain(book, 0, book.length, paint, 360).setLineSpacing(3f, 1f).build()
            val pdf = PdfDocument()
            var line = 0
            var number = 1
            while (line < layout.lineCount) {
                val top = layout.getLineTop(line)
                var end = line
                while (end < layout.lineCount && layout.getLineBottom(end) - top <= 560) end++
                if (end == line) end++
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(420, 620, number++).create())
                page.canvas.translate(30f, 30f - top)
                page.canvas.clipRect(0, top, 360, layout.getLineBottom(end - 1))
                layout.draw(page.canvas)
                pdf.finishPage(page)
                line = end
                onProgress(0.6f + 0.4f * line / layout.lineCount)
            }
            part.outputStream().use { pdf.writeTo(it) }
            pdf.close()
            keep(part, file(context, show))
        }.getOrDefault(false)
    }
}
