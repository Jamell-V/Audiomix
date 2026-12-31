package com.music.bitchord.beta

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.music.bitchord.data.PodcastShow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
    if (book) HighlightsCard(show, null)
    else HighlightsAhead(show)
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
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

/** Books being fetched, by title, and how far each has got; 0 while that isn't known. */
private val fetching = mutableStateMapOf<String, Float>()
private val jobs = HashMap<String, Job>()
private val fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

/**
 * "PDF" in a ring, beside download. A tap fetches the book and opens it; the line turns while
 * it looks, then runs round the ring as it arrives. Holding adds a PDF of your own.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PdfButton(show: PodcastShow) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val key = show.title
    val fraction = fetching[key]
    val saved = BetaStore.version.let { BookPdf.file(context, show).exists() }
    val shown by animateFloatAsState(fraction ?: 0f, tween(300), label = "pdf")
    val turn by rememberInfiniteTransition(label = "wait").animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "turn",
    )
    val own = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            if (BookPdf.add(context, show, uri)) { BetaStore.changed(); BetaNav.reading = show }
            else Toast.makeText(context, "That file couldn't be opened as a PDF", Toast.LENGTH_SHORT).show()
        }
    }
    val ink = MaterialTheme.colorScheme.onBackground
    val accent = com.music.bitchord.ui.components.PrismViolet
    val ring = when {
        fraction != null -> Modifier.drawWithContent {
            drawContent()
            val wide = 3.dp.toPx()
            val at = Offset(wide / 2, wide / 2)
            val box = Size(size.width - wide, size.height - wide)
            val unknown = fraction <= 0f
            drawArc(ink.copy(alpha = 0.18f), 0f, 360f, false, at, box, style = Stroke(wide))
            drawArc(accent, (if (unknown) turn else 0f) - 90f, if (unknown) 90f else 360f * shown.coerceIn(0.02f, 1f), false, at, box, style = Stroke(wide, cap = StrokeCap.Round))
        }
        saved -> Modifier.border(2.dp, accent, CircleShape)
        else -> Modifier.border(1.5.dp, ink.copy(alpha = 0.35f), CircleShape)
    }
    Box(
        Modifier.size(38.dp).clip(CircleShape).then(ring).combinedClickable(
            onLongClick = { own.launch(arrayOf("application/pdf")) },
            onClick = {
                when {
                    fraction != null -> { jobs.remove(key)?.cancel(); fetching.remove(key) }
                    saved -> BetaNav.reading = show
                    else -> {
                        fetching[key] = 0f
                        jobs[key] = fetchScope.launch {
                            val got = BookPdf.fetch(context, show) { f -> fetchScope.launch { if (fetching.containsKey(key)) fetching[key] = f } }
                            fetching.remove(key)
                            jobs.remove(key)
                            if (got) { BetaStore.changed(); BetaNav.reading = show }
                            else Toast.makeText(context, "No free copy found. Hold PDF to add your own.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            },
        ),
        contentAlignment = Alignment.Center,
    ) {
        Text("PDF", color = if (fraction != null || saved) accent else ink, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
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
