package com.music.bitchord.beta

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.music.bitchord.ui.appear
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.launch

/** What a long press has picked: a place in one paragraph, and where on the screen it was. */
private data class Picked(val block: Block, val at: Int, val x: Int, val y: Int)

private val reaches = listOf("Word", "Sentence", "Paragraph")

private fun reach(text: String, at: Int, kind: Int): Pair<Int, Int> {
    val i = at.coerceIn(0, (text.length - 1).coerceAtLeast(0))
    if (kind == 2) return 0 to text.length
    var from = i
    var to = i
    if (kind == 0) {
        while (from > 0 && text[from - 1].isLetterOrDigit()) from--
        while (to < text.length && text[to].isLetterOrDigit()) to++
    } else {
        val ends = Regex("[.!?]['\"\u201D\u2019]*\\s+").findAll(text).map { it.range.last + 1 }.toList()
        from = ends.lastOrNull { it <= i } ?: 0
        to = ends.firstOrNull { it > i } ?: text.length
    }
    while (to > from && text[to - 1] == ' ') to--
    return from to to.coerceAtLeast((from + 1).coerceAtMost(text.length))
}

@Composable
internal fun Reader(story: Story, onHighlights: () -> Unit, onLook: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var article by remember(story.link) { mutableStateOf(News.ready(story)) }
    var picked by remember(story.link) { mutableStateOf<Picked?>(null) }
    var kind by remember { mutableIntStateOf(1) }
    val size = 17 * NewsLook.scale
    LaunchedEffect(story.link) { article = News.article(context, story) }
    Surface(Modifier.fillMaxSize(), color = cs.background) {
        // On TV the remote's up and down move through the article itself.
        val tv = remember { isTelevision(context) }
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val keys = remember { androidx.compose.ui.focus.FocusRequester() }
        if (tv) LaunchedEffect(story.link) { kotlinx.coroutines.delay(120); runCatching { keys.requestFocus() } }
        // OK starts marking: up and down choose a paragraph, OK opens the colours, Back stops.
        var marking by remember(story.link) { mutableStateOf<Int?>(null) }
        val words = article.blocks.indices.filter { article.blocks[it].picture == null }
        var head by remember(story.link) { mutableIntStateOf(3) }
        androidx.activity.compose.BackHandler(enabled = tv && marking != null) { marking = null }
        fun show(at: Int) {
            marking = at
            scope.launch { list.animateScrollToItem(head + words[at], -160) }
        }
        val remote = if (!tv) Modifier else Modifier
            .onPreviewKeyEvent { e ->
                if (e.key == Key.DirectionCenter || e.key == Key.Enter) {
                    if (e.type == KeyEventType.KeyUp && words.isNotEmpty()) {
                        val at = marking
                        if (at == null) {
                            // The first paragraph on screen.
                            val first = list.firstVisibleItemIndex - head
                            show(words.indexOfFirst { it >= first }.takeIf { it >= 0 } ?: words.lastIndex)
                        } else {
                            val block = article.blocks[words[at.coerceIn(0, words.lastIndex)]]
                            val screen = context.resources.displayMetrics
                            kind = 2
                            picked = Picked(block, 0, screen.widthPixels / 2, screen.heightPixels / 2)
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                marking?.let { at ->
                    val by = if (e.key == Key.DirectionDown) 1 else if (e.key == Key.DirectionUp) -1 else return@onPreviewKeyEvent false
                    if (e.type == KeyEventType.KeyDown && words.isNotEmpty()) show((at + by).coerceIn(0, words.lastIndex))
                    return@onPreviewKeyEvent true
                }
                val step = when (e.key) {
                    Key.DirectionDown -> if (list.canScrollForward) 320f else 0f
                    Key.DirectionUp -> if (list.canScrollBackward) -320f else 0f
                    else -> 0f
                }
                if (step != 0f && e.type == KeyEventType.KeyDown) scope.launch { list.animateScrollBy(step) }
                step != 0f
            }
            .focusRequester(keys)
            .focusable()
        LazyColumn(Modifier.fillMaxSize().then(remote), state = list, contentPadding = PaddingValues(start = if (tv) 160.dp else 20.dp, end = if (tv) 160.dp else 20.dp, bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Round(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                    Spacer(Modifier.weight(1f))
                    Small("Highlights", onHighlights) { Icon(Highlighter, "Highlights", tint = cs.onBackground, modifier = Modifier.size(18.dp)) }
                    Spacer(Modifier.width(8.dp))
                    Small("Reading look", onLook) { Text("Aa", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = cs.onBackground) }
                }
            }
            item { Text(story.title, fontSize = (26 * NewsLook.scale).sp, lineHeight = (32 * NewsLook.scale).sp, fontWeight = FontWeight.ExtraBold, color = cs.onBackground) }
            item { Text("${story.source} · ${ago(story.at)}", color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            head = if ((story.image?.takeIf { !ArticlePage.isAdvert(it) } ?: article.lead) != null) 4 else 3
            (story.image?.takeIf { !ArticlePage.isAdvert(it) } ?: article.lead)?.let {
                item { Picture(it, Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)), androidx.compose.ui.layout.ContentScale.FillWidth) }
            }
            items(article.blocks) { block ->
                Box(Modifier.appear()) {
                    if (block.picture != null) {
                        Column {
                            Picture(block.picture, Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)), androidx.compose.ui.layout.ContentScale.FillWidth)
                            if (block.caption.isNotBlank()) Text(block.caption, color = cs.onSurfaceVariant, fontSize = 12.sp, lineHeight = 16.sp, fontStyle = FontStyle.Italic, modifier = Modifier.padding(top = 6.dp))
                        }
                    } else {
                        val picking = picked?.takeIf { it.block === block }?.let { reach(block.text, it.at, kind) }
                        val chosen = marking?.let { words.getOrNull(it) }?.let { article.blocks[it] } === block
                        Box(if (chosen) Modifier.clip(RoundedCornerShape(12.dp)).background(cs.primary.copy(alpha = 0.16f)).padding(8.dp) else Modifier) {
                            Words(story.link, block, size, picking) { at, x, y -> picked = Picked(block, at, x, y) }
                        }
                    }
                }
            }
            item {
                Text(
                    "Read at the source", color = cs.primary, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(CircleShape).clickable {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(story.link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }.padding(vertical = 8.dp),
                )
            }
        }
    }
    picked?.let { p -> Tools(story, p, kind, { kind = it }) { picked = null } }
}

/** A paragraph drawn the way its publisher wrote it, with the reader's highlights over it. */
@Composable
private fun Words(link: String, block: Block, size: Float, picking: Pair<Int, Int>?, onHold: (Int, Int, Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val marks = Marks.all.filter { it.story.link == link }
    val text = buildAnnotatedString {
        append(block.text)
        block.spans.forEach {
            addStyle(if (it.style == 'b') SpanStyle(fontWeight = FontWeight.Bold) else SpanStyle(fontStyle = FontStyle.Italic), it.start, it.end)
        }
        picking?.let { addStyle(SpanStyle(background = cs.primary.copy(alpha = 0.28f)), it.first, it.second) }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var placed by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val hold = Modifier.onGloballyPositioned { placed = it }.pointerInput(block) {
        detectTapGestures(onLongPress = { where ->
            val at = layout?.getOffsetForPosition(where) ?: return@detectTapGestures
            val screen = placed?.takeIf { it.isAttached }?.localToWindow(where) ?: return@detectTapGestures
            onHold(at, screen.x.toInt(), screen.y.toInt())
        })
    }
    val plain = TextStyle(fontSize = size.sp, lineHeight = (size * 1.55f).sp, color = cs.onBackground, fontFamily = MaterialTheme.typography.bodyLarge.fontFamily, fontWeight = FontWeight.Normal)
    @Composable
    fun body(style: TextStyle, modifier: Modifier = Modifier) {
        val strength = if (cs.background.luminance() > 0.5f) 0.55f else 0.34f
        // A marker stroke behind the letters of each line, rounded at its ends.
        val inked = Modifier.drawBehind {
            val laid = layout ?: return@drawBehind
            marks.forEach { mark ->
                val at = Marks.place(block.text, mark) ?: return@forEach
                if (at.last >= laid.layoutInput.text.length) return@forEach
                for (line in laid.getLineForOffset(at.first)..laid.getLineForOffset(at.last)) {
                    val from = maxOf(at.first, laid.getLineStart(line))
                    val to = minOf(at.last + 1, laid.getLineEnd(line, visibleEnd = true))
                    if (to <= from) continue
                    val left = laid.getBoundingBox(from).left
                    val right = laid.getBoundingBox(to - 1).right
                    val base = laid.getLineBaseline(line)
                    val em = style.fontSize.toPx()
                    drawRoundRect(
                        Marks.colors[mark.color.coerceIn(0, 3)].copy(alpha = strength),
                        Offset(left - 2.dp.toPx(), base - em * 0.86f), Size(right - left + 4.dp.toPx(), em * 1.12f), CornerRadius(5.dp.toPx()),
                    )
                }
            }
        }
        Text(text, style = style, modifier = modifier.then(hold).then(inked), onTextLayout = { layout = it })
    }
    when (block.kind) {
        "h" -> body(plain.copy(fontSize = (size * 1.18f).sp, fontWeight = FontWeight.ExtraBold))
        "quote" -> Column(
            Modifier.fillMaxWidth().drawBehind { drawRect(cs.primary, Offset.Zero, Size(4.dp.toPx(), this.size.height)) }.padding(start = 18.dp, top = 2.dp, bottom = 2.dp),
        ) {
            Text("\u201C", color = cs.primary, fontSize = 34.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
            body(plain.copy(fontStyle = FontStyle.Italic))
        }
        "tweet" -> Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).border(1.dp, cs.onBackground.copy(alpha = 0.14f), RoundedCornerShape(18.dp)).padding(16.dp),
        ) {
            Text("POST ON X", color = cs.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
            body(plain.copy(fontSize = (size * 0.94f).sp), Modifier.padding(top = 6.dp))
        }
        else -> body(plain)
    }
}

/** The small box of tools over what was held: how much, a colour, a note, copy, share, remove. */
@Composable
private fun Tools(story: Story, picked: Picked, kind: Int, onKind: (Int) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val (from, to) = reach(picked.block.text, picked.at, kind)
    val words = picked.block.text.substring(from, to)
    val there = Marks.over(story.link, picked.block.text, from, to)
    var writing by remember(picked) { mutableStateOf(false) }
    var note by remember(picked) { mutableStateOf(there.firstOrNull { it.note.isNotBlank() }?.note.orEmpty()) }
    val spot = remember(picked) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val x = (picked.x - popupContentSize.width / 2).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                val above = picked.y - popupContentSize.height - 70
                val y = if (above > 80) above else picked.y + 70
                return IntOffset(x, y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
            }
        }
    }
    Popup(popupPositionProvider = spot, onDismissRequest = onClose, properties = PopupProperties(focusable = true)) {
        val shape = RoundedCornerShape(18.dp)
        Column(
            Modifier.padding(10.dp).width(228.dp).shadow(10.dp, shape).clip(shape).background(cs.surface)
                .border(1.dp, cs.onSurface.copy(alpha = 0.08f), shape).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Marks.colors.forEachIndexed { i, color ->
                    val on = there.any { it.color == i }
                    Box(
                        Modifier.size(30.dp).clip(CircleShape).clickable { Marks.put(context, story, picked.block.text, from, to, i, note.ifBlank { null }); onClose() },
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(if (on) 24.dp else 20.dp).clip(CircleShape).background(color).border(if (on) 2.dp else 0.dp, if (on) cs.onSurface else Color.Transparent, CircleShape)) }
                }
                Box(Modifier.width(1.dp).height(18.dp).background(cs.onSurface.copy(alpha = 0.12f)))
                // One button steps through how much is picked.
                Box(
                    Modifier.width(72.dp).height(26.dp).clip(CircleShape).background(cs.onSurface.copy(alpha = 0.07f)).clickable { onKind((kind + 1) % reaches.size) },
                    contentAlignment = Alignment.Center,
                ) { Text(reaches[kind], fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface, maxLines = 1) }
            }
            if (writing) {
                OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), placeholder = { Text("Your note", fontSize = 13.sp) }, maxLines = 4, textStyle = TextStyle(fontSize = 13.sp, color = cs.onSurface))
                Box(
                    Modifier.fillMaxWidth().height(32.dp).clip(CircleShape).background(cs.primary.copy(alpha = 0.18f))
                        .clickable { Marks.put(context, story, picked.block.text, from, to, there.firstOrNull()?.color ?: 0, note); onClose() },
                    contentAlignment = Alignment.Center,
                ) { Text("Save note", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = cs.onSurface) }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Tool(Icons.Outlined.EditNote, "Note") { writing = true }
                    Tool(Icons.Outlined.ContentCopy, "Copy") {
                        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("News", words))
                        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                        onClose()
                    }
                    Tool(Icons.Outlined.Share, "Share") { share(context, "\u201C$words\u201D\n\n${story.title}\n${story.link}"); onClose() }
                    if (there.isNotEmpty()) Tool(Icons.Outlined.Delete, "Remove") { Marks.remove(context, there); onClose() }
                }
            }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
    }
}

/** The small round buttons over a story. */
@Composable
private fun Small(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f)).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** A slim highlighter pen over its stroke, drawn as a thin line. */
private val Highlighter: ImageVector by lazy {
    ImageVector.Builder("Highlighter", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(15.5f, 3.5f); lineTo(20.5f, 8.5f); lineTo(11.5f, 17.5f); lineTo(6.5f, 12.5f); close()
            moveTo(6.5f, 12.5f); lineTo(5f, 17f); lineTo(7f, 19f); lineTo(11.5f, 17.5f)
            moveTo(4f, 21.5f); lineTo(20f, 21.5f)
        }
    }.build()
}

private fun share(context: Context, text: String) {
    runCatching {
        context.startActivity(
            Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** Every saved highlight, the latest first; a tap goes back to its story. */
@Composable
internal fun Highlights(onOpen: (Story) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var only by remember { mutableStateOf<Int?>(null) }
    val shown = Marks.all.filter { only == null || it.color == only }
    Surface(Modifier.fillMaxSize(), color = cs.background) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Round(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text("Highlights", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = cs.onBackground)
                        Text("${Marks.all.size} saved", fontSize = 12.sp, color = cs.onSurfaceVariant)
                    }
                    if (shown.isNotEmpty()) Round(Icons.Rounded.Share, "Share all") {
                        share(context, shown.joinToString("\n\n") { "\u201C${it.text}\u201D" + (if (it.note.isNotBlank()) "\nNote: ${it.note}" else "") + "\n${it.story.link}" })
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.height(30.dp).clip(CircleShape).background(cs.onBackground.copy(alpha = if (only == null) 0.16f else 0.05f)).clickable { only = null }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                        Text("All", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = cs.onBackground)
                    }
                    Marks.colors.forEachIndexed { i, color ->
                        Box(Modifier.size(30.dp).clip(CircleShape).background(color).border(if (only == i) 3.dp else 0.dp, if (only == i) cs.onBackground else Color.Transparent, CircleShape).clickable { only = i })
                    }
                }
            }
            if (shown.isEmpty()) item { Text("Open a story, hold on any words and pick a colour. They are saved here.", color = cs.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
            items(shown) { mark ->
                val shape = RoundedCornerShape(20.dp)
                Column(
                    Modifier.appear().fillMaxWidth().clip(shape).background(cs.onBackground.copy(alpha = 0.04f)).clickable { onOpen(mark.story) }
                        .drawBehind { drawRect(Marks.colors[mark.color.coerceIn(0, 3)], Offset.Zero, Size(6.dp.toPx(), size.height)) }
                        .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(mark.text, color = cs.onBackground, fontSize = 15.sp, lineHeight = 22.sp)
                    if (mark.note.isNotBlank()) Text("Note: ${mark.note}", color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${mark.story.source} · ${mark.story.title}", color = cs.onSurfaceVariant, fontSize = 12.sp, maxLines = 2, modifier = Modifier.weight(1f))
                        Box(Modifier.size(36.dp).clip(CircleShape).clickable { Marks.remove(context, listOf(mark)) }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Delete, "Remove", tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}
