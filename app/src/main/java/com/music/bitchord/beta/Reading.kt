package com.music.bitchord.beta

import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.music.bitchord.data.PodcastEpisode
import com.music.bitchord.data.PodcastShow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

/** Something to read inside the app. [wiki] ones come from Wikipedia; [page] ones are shown as web pages. */
private class Piece(
    val title: String,
    val about: String,
    val url: String,
    val site: String,
    val art: String? = null,
    val wiki: Boolean = false,
    val page: Boolean = false,
)

private class Found(val wiki: List<Piece>, val web: List<Piece>)

private val kept = mutableStateMapOf<String, Found>()

private const val WIKI = "https://en.wikipedia.org/w/api.php?action=query&format=json"

/** Sites that are not articles. */
private val skipped = listOf(
    "wikipedia.org", "youtube.com", "youtu.be", "facebook.com", "instagram.com", "tiktok.com", "twitter.com", "x.com",
    "reddit.com", "spotify.com", "podcasts.apple.com", "pinterest.com", "linkedin.com", "google.com", "bing.com",
)

private fun wikiPage(url: String): JSONObject? {
    val pages = News.fetch(url)?.let { JSONObject(it).optJSONObject("query")?.optJSONObject("pages") } ?: return null
    return if (pages.keys().hasNext()) pages.optJSONObject(pages.keys().next()) else null
}

private fun wikipedia(query: String): Piece? = runCatching {
    val page = wikiPage(
        "$WIKI&generator=search&gsrlimit=1&prop=pageimages%7Cdescription%7Cinfo&inprop=url&pithumbsize=800&gsrsearch=" + Uri.encode(query.take(200)),
    ) ?: return null
    Piece(
        page.optString("title"), page.optString("description"), page.optString("fullurl"), "Wikipedia",
        page.optJSONObject("thumbnail")?.optString("source"), wiki = true,
    )
}.getOrNull()

/** Articles and news found by a search feed, each with its publisher's own address. */
private fun searched(url: String): List<Piece> = runCatching {
    val feed = Jsoup.parse(News.fetch(url) ?: return emptyList(), "", Parser.xmlParser())
    feed.select("item").mapNotNull { item ->
        val link = item.selectFirst("link")?.text()?.trim().orEmpty()
        val real = Uri.parse(link).let { u -> if (u.host.orEmpty().endsWith("bing.com")) u.getQueryParameter("url") else link } ?: return@mapNotNull null
        val host = Uri.parse(real).host?.removePrefix("www.") ?: return@mapNotNull null
        if (skipped.any { host == it || host.endsWith(".$it") }) return@mapNotNull null
        Piece(
            item.selectFirst("title")?.text().orEmpty(),
            Jsoup.parse(item.selectFirst("description")?.text().orEmpty()).text(),
            real.replaceFirst("http://", "https://"), host,
            item.selectFirst("News|Image")?.text()?.replaceFirst("http://", "https://"),
        ).takeIf { it.title.isNotBlank() }
    }
}.getOrDefault(emptyList())

private suspend fun gather(names: List<String>, subjects: List<String>): Found = coroutineScope {
    val wiki = names.map { async(Dispatchers.IO) { wikipedia(it) } }
    val web = subjects.map { subject ->
        async(Dispatchers.IO) {
            val q = Uri.encode(subject.take(120))
            searched("https://www.bing.com/search?format=rss&adlt=strict&setlang=en&q=$q").take(5) +
                searched("https://www.bing.com/news/search?format=rss&adlt=strict&setlang=en&q=$q").take(4)
        }
    }
    Found(wiki.awaitAll().filterNotNull().distinctBy { it.url }, web.awaitAll().flatten().distinctBy { it.url }.take(20))
}

/** Where to read further, all of it inside the app: Wikipedia on what is talked about, then other articles. */
@Composable
internal fun ReadMore(show: PodcastShow, episode: PodcastEpisode?, topics: List<String>, ink: Color, soft: Color) {
    val book = episode == null || show.genre == "Audiobook"
    val names = remember(show.id, episode?.audio, topics) {
        val main = if (book) listOf(show.title, show.author) else if (topics.isEmpty()) listOf(show.title, episode!!.title) else listOf(show.title)
        (topics.take(5) + main).filter { it.isNotBlank() }.distinct()
    }
    val subjects = remember(show.id, episode?.audio, topics) {
        when {
            book -> listOf("${show.title} ${show.author}")
            topics.isNotEmpty() -> topics.take(3)
            else -> listOf(episode!!.title)
        }
    }
    val id = (names + subjects).joinToString("|")
    var again by remember { mutableIntStateOf(0) }
    var looking by remember(id) { mutableStateOf(kept[id] == null) }
    LaunchedEffect(id, again) {
        if (kept[id] != null) return@LaunchedEffect
        looking = true
        val got = gather(names, subjects)
        // Nothing at all usually means no connection, so it is asked again next time.
        if (got.wiki.isNotEmpty() || got.web.isNotEmpty()) kept[id] = got
        looking = false
    }
    var open by remember { mutableStateOf<Piece?>(null) }
    open?.let { piece -> InAppReader(piece) { open = null } }
    val found = kept[id]
    when {
        found == null && looking -> Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(color = soft, strokeWidth = 2.5.dp, modifier = Modifier.size(18.dp))
            Text("Finding articles", color = soft, fontSize = 13.sp, modifier = Modifier.padding(start = 10.dp))
        }
        found == null -> Column(Modifier.clickable { again++ }.padding(vertical = 12.dp)) {
            Text("No articles came up. Check your internet, then tap to try again.", color = soft, fontSize = 13.sp)
        }
    }
    if (found != null && found.wiki.isNotEmpty()) {
        ReadHeading("Wikipedia", ink)
        found.wiki.forEach { PieceRow(it, ink, soft) { open = it } }
    }
    if (found != null && found.web.isNotEmpty()) {
        ReadHeading("Articles and news", ink)
        found.web.forEach { PieceRow(it, ink, soft) { open = it } }
    }
    ReadHeading("Search further", ink)
    listOf("Research papers" to "https://scholar.google.com/scholar?q=", "More articles" to "https://www.google.com/search?q=").forEach { (name, search) ->
        val piece = Piece(name, subjects.first(), search + Uri.encode(subjects.first()), name, page = true)
        PieceRow(piece, ink, soft) { open = piece }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun ReadHeading(text: String, ink: Color) =
    Text(text, color = ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 18.dp, bottom = 2.dp))

@Composable
private fun PieceRow(piece: Piece, ink: Color, soft: Color, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(18.dp)).background(ink.copy(alpha = 0.06f)).clickable(onClick = onClick).padding(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF9A8FD1).copy(alpha = 0.24f)), contentAlignment = Alignment.Center) {
        Text(piece.site.take(1).uppercase(), color = ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        val art = piece.art ?: if (piece.page) null else "https://www.google.com/s2/favicons?sz=128&domain=" + Uri.parse(piece.url).host
        if (art != null) AsyncImage(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
    Column(Modifier.padding(start = 12.dp).weight(1f)) {
        Text(piece.title, color = ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (piece.about.isNotBlank()) Text(piece.about, color = soft, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        if (!piece.wiki && !piece.page) Text(piece.site, color = soft, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
    }
}

/** A Wikipedia article as headings and paragraphs, without its lists of sources. */
private fun wikiBlocks(title: String): List<Block> = runCatching {
    val text = wikiPage("$WIKI&prop=extracts&explaintext=1&redirects=1&titles=" + Uri.encode(title))?.optString("extract").orEmpty()
    val dropped = setOf("references", "external links", "see also", "further reading", "notes", "bibliography", "sources", "citations")
    val out = ArrayList<Block>()
    var skip = false
    text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
        if (line.startsWith("==")) {
            val name = line.trim('=', ' ')
            // A dropped section takes its smaller headings with it.
            if (!line.startsWith("===")) skip = name.lowercase() in dropped
            if (!skip) out += Block(name, null, "h")
        } else if (!skip) out += Block(line, null)
    }
    // A heading with nothing under it says nothing.
    out.filterIndexed { i, b -> b.kind != "h" || out.getOrNull(i + 1)?.kind == "p" || out.getOrNull(i + 1)?.kind == "h" }
}.getOrDefault(emptyList())

/** The article's words, or nothing when the page doesn't give them up. */
private fun webBlocks(url: String): List<Block> {
    val page = News.fetch(url) ?: return emptyList()
    val blocks = ArticlePage.read(page, url)
    return if (blocks.filter { it.picture == null }.sumOf { it.text.length } < 600) emptyList() else blocks
}

@Composable
private fun InAppReader(piece: Piece, onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        val ink = MaterialTheme.colorScheme.onBackground
        val soft = ink.copy(alpha = 0.68f)
        var asPage by remember { mutableStateOf(piece.page) }
        val blocks by produceState<List<Block>?>(null, piece.url) {
            if (piece.page) return@produceState
            val read = withContext(Dispatchers.IO) { if (piece.wiki) wikiBlocks(piece.title) else webBlocks(piece.url) }
            value = read
            if (read.isEmpty()) asPage = true
        }
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink)
                }
                Text(piece.site, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
            }
            val words = blocks
            if (asPage) AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = WebViewClient()
                        loadUrl(piece.url)
                    }
                },
                onRelease = { it.destroy() },
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            else if (words == null) Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = soft, strokeWidth = 3.dp)
            }
            else LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 40.dp)) {
                item { Text(piece.title, color = ink, fontSize = 27.sp, lineHeight = 33.sp, fontWeight = FontWeight.ExtraBold) }
                if (piece.about.isNotBlank() && piece.wiki) item { Text(piece.about, color = soft, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp)) }
                if (piece.art != null && piece.wiki) item {
                    AsyncImage(piece.art, null, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(16.dp)))
                }
                items(words) { block ->
                    if (block.picture != null) Column(Modifier.padding(top = 18.dp)) {
                        AsyncImage(block.picture, null, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)))
                        if (block.caption.isNotBlank()) Text(block.caption, color = soft, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 6.dp))
                    } else if (block.kind == "h") Text(block.text, color = ink, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 24.dp))
                    else Text(block.text, color = ink, fontSize = 16.sp, lineHeight = 26.sp, modifier = Modifier.padding(top = 14.dp))
                }
                item {
                    Text(
                        if (piece.wiki) "From Wikipedia, shared under CC BY-SA." else "From ${piece.site}.",
                        color = soft, fontSize = 12.sp, modifier = Modifier.padding(top = 24.dp),
                    )
                    if (!piece.wiki) Text(
                        "Show the original page", color = ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { asPage = true }.padding(vertical = 12.dp),
                    )
                }
            }
        }
    }
}
