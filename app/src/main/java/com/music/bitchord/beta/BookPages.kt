package com.music.bitchord.beta

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.music.bitchord.data.PodcastShow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What sits near the top of a book's or a show's own page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ShowRow(show: PodcastShow) {
    val context = LocalContext.current
    val book = show.genre == "Audiobook"
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (book) {
            val saved = BetaStore.version.let { BookPdf.file(context, show).exists() }
            Chip(if (saved) "📖 Read PDF" else "📄 Get PDF") {
                if (saved) BetaNav.reading = show else BetaNav.page = BetaPage.GetPdf(show)
            }
        }
        Chip("Quiz") { BetaNav.page = BetaPage.Quizzes(show) }
        Chip("Quotes") { BetaNav.page = BetaPage.Quotes(show) }
        if (book) Chip("🔥 Streak") { BetaNav.page = BetaPage.Streaks }
    }
}

@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Text(
        text, color = cs.onPrimaryContainer, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.clip(CircleShape).background(cs.primaryContainer).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
internal fun ColumnScope.GetPdfPage(show: PodcastShow) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    fun open(ok: Boolean) {
        busy = null
        if (ok) { BetaStore.changed(); BetaNav.page = null; BetaNav.reading = show }
        else Toast.makeText(context, "Couldn't get that PDF. Try another.", Toast.LENGTH_SHORT).show()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { busy = "Adding…"; scope.launch { open(BookPdf.add(context, show, uri)) } }
    }
    Title(show.title, "Add the book as a PDF and read it here while you listen.")
    Pill("Choose a PDF from this phone", modifier = Modifier.fillMaxWidth()) { if (busy == null) picker.launch(arrayOf("application/pdf")) }
    Pill("Get the free classic (Project Gutenberg)", on = false, modifier = Modifier.fillMaxWidth()) {
        if (busy == null) { busy = "Making your book. This can take a minute…"; scope.launch { open(BookPdf.fromGutenberg(context, show)) } }
    }
    Pill("Find a scanned copy (Internet Archive)", on = false, modifier = Modifier.fillMaxWidth()) {
        if (busy == null) {
            busy = "Searching…"
            scope.launch {
                found = BookPdf.find(show)
                busy = null
                if (found == null) Toast.makeText(context, "Couldn't search. Check your internet.", Toast.LENGTH_SHORT).show()
            }
        }
    }
    busy?.let { Note(it) }
    found?.let { list ->
        if (list.isEmpty()) Note("No free copy found. You can add your own PDF.")
        list.forEach { (id, title) ->
            Column(
                Modifier.fillMaxWidth().clickable {
                    if (busy == null) {
                        busy = "Downloading…"
                        scope.launch { open(BookPdf.download(context, show, id) { busy = "Downloading… ${(it * 100).toInt()}%" }) }
                    }
                }.padding(vertical = 8.dp),
            ) {
                Text(title.ifBlank { id }, color = MaterialTheme.colorScheme.onSurface)
                Note("Internet Archive · $id")
            }
        }
    }
}

/** The book's pages, one under another. It opens at the page last read; two taps zoom. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PdfReader(show: PodcastShow) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val file = remember(show) { BookPdf.file(context, show) }
    Dialog(onDismissRequest = { BetaNav.reading = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var pages by remember { mutableStateOf<Pages?>(null) }
        var failed by remember { mutableStateOf(false) }
        var version by remember { mutableIntStateOf(0) }
        DisposableEffect(version) {
            val opened = runCatching { Pages(file) }.getOrNull()
            pages = opened
            failed = opened == null
            onDispose { opened?.close() }
        }
        val replace = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) scope.launch { if (BookPdf.add(context, show, uri)) { BetaStore.lastPage(show.title, 0); version++ } }
        }
        var zoom by remember { mutableStateOf(1f) }
        val list = rememberLazyListState(BetaStore.lastPage(show.title))
        LaunchedEffect(list) {
            androidx.compose.runtime.snapshotFlow { list.firstVisibleItemIndex }.distinctUntilChanged()
                .collect { BetaStore.lastPage(show.title, it) }
        }
        Column(Modifier.fillMaxSize().background(Color(0xFF202020))) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip("Back") { BetaNav.reading = null }
                Text("${list.firstVisibleItemIndex + 1} / ${pages?.count ?: 0}", color = Color.White, modifier = Modifier.weight(1f))
                Chip("Change PDF") { replace.launch(arrayOf("application/pdf")) }
            }
            if (failed) Text("This PDF can't be opened. Choose another.", color = Color.White, modifier = Modifier.padding(16.dp))
            pages?.let { open ->
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val width = maxWidth
                    Box(Modifier.horizontalScroll(rememberScrollState())) {
                        LazyColumn(Modifier.width(width * zoom).fillMaxHeight(), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(open.count) { index ->
                                val picture by produceState<Bitmap?>(null, open, index, zoom) {
                                    value = withContext(Dispatchers.IO) { open.render(index, (1080 * zoom).toInt()) }
                                }
                                val tap = Modifier.fillMaxWidth().combinedClickable(onDoubleClick = { zoom = if (zoom == 1f) 2f else 1f }, onClick = {})
                                val shown = picture
                                if (shown == null) Box(tap.aspectRatio(0.7f).background(Color.White))
                                else Image(shown.asImageBitmap(), "Page ${index + 1}", tap, contentScale = ContentScale.FillWidth)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A PDF held open. Android's renderer takes one page at a time. */
private class Pages(file: File) {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = PdfRenderer(descriptor)
    private var closed = false
    val count = renderer.pageCount

    @Synchronized
    fun render(index: Int, width: Int): Bitmap? {
        if (closed) return null
        return runCatching {
            renderer.openPage(index).use { page ->
                val height = (width.toLong() * page.height / page.width).toInt().coerceIn(1, width * 4)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }.getOrNull()
    }

    @Synchronized
    fun close() {
        closed = true
        renderer.close()
        descriptor.close()
    }
}
