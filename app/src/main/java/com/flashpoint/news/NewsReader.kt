package com.flashpoint.news

import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.CircularProgressIndicator
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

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

/**
 * The phone's own "bold text" setting thickens every letter, which made Normal look like
 * Bold. An article read as Normal is drawn at its true weight.
 */
@Composable
private fun TrueWeight(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val resolver = remember(context) {
        if (android.os.Build.VERSION.SDK_INT < 31) null else androidx.compose.ui.text.font.createFontFamilyResolver(
            context.createConfigurationContext(
                android.content.res.Configuration(context.resources.configuration).apply { fontWeightAdjustment = 0 },
            ),
        )
    }
    if (resolver == null || NewsLook.bold) content()
    else CompositionLocalProvider(androidx.compose.ui.platform.LocalFontFamilyResolver provides resolver, content = content)
}

@Composable
internal fun Reader(story: Story, list: LazyListState, onOpen: (Story) -> Unit, onAgency: () -> Unit, onHighlights: () -> Unit, onLook: () -> Unit, onBack: () -> Unit) {
    TrueWeight { ReaderPage(story, list, onOpen, onAgency, onHighlights, onLook, onBack) }
}

@Composable
private fun ReaderPage(story: Story, list: LazyListState, onOpen: (Story) -> Unit, onAgency: () -> Unit, onHighlights: () -> Unit, onLook: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var article by remember(story.link) { mutableStateOf(News.ready(story)) }
    var picked by remember(story.link) { mutableStateOf<Picked?>(null) }
    var kind by remember { mutableIntStateOf(1) }
    val size = 18 * NewsLook.scale
    val scope = rememberCoroutineScope()
    var following by remember(story.link) { mutableStateOf(false) }
    // A red word was tapped: its story opens here, or in the browser when the page has none to read.
    val follow: (String) -> Unit = { url ->
        if (!following) {
            following = true
            scope.launch {
                val next = runCatching { News.linked(context, url, story.source) }.getOrNull()
                following = false
                if (next != null) onOpen(next)
                else runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
    }
    var loading by remember(story.link) { mutableStateOf(true) }
    LaunchedEffect(story.link) {
        val got = News.article(context, story)
        if (got.blocks.any { it.picture == null }) article = got
        loading = false
    }
    val page = if (NewsLook.paper == 0) Modifier.prismPage(cs.background) else Modifier.background(cs.background)
    Surface(Modifier.fillMaxSize(), color = cs.background) {
        Box(Modifier.fillMaxSize().then(page).statusBarsPadding().navigationBarsPadding(), contentAlignment = Alignment.TopCenter) {
        // One centred column with even margins, its lines ragged on the right.
        LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), state = list, contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Round(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                    Spacer(Modifier.weight(1f))
                    Small("Highlights", onHighlights) { Icon(Highlighter, "Highlights", tint = cs.onBackground, modifier = Modifier.size(18.dp)) }
                    Spacer(Modifier.width(8.dp))
                    Small("Reading look", onLook) { Text("Aa", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = cs.onBackground) }
                }
            }
            item { Text(story.title, fontSize = (27 * NewsLook.scale).sp, lineHeight = (34 * NewsLook.scale).sp, fontWeight = FontWeight.Bold, fontFamily = NewsLook.headline(), color = cs.onBackground) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Underlined: it opens the agency's own page.
                    Text(
                        story.source, color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline,
                        modifier = Modifier.weight(1f, fill = false).clickable(onClick = onAgency).padding(vertical = 6.dp),
                    )
                    ago(story.at).takeIf { it.isNotEmpty() }?.let { Text(" · $it", color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                }
            }
            article.writer.takeIf { name -> name.isNotBlank() && article.blocks.none { ArticlePage.signature.matches(it.text) && name in it.text } }?.let {
                item { Text("By $it", color = cs.onBackground, fontSize = 13.sp, fontWeight = FontWeight.Bold, style = slant) }
            }
            (story.image?.takeIf { !ArticlePage.isAdvert(it) } ?: article.lead)?.let {
                item { Picture(it, Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)), androidx.compose.ui.layout.ContentScale.FillWidth) }
                if (article.caption.isNotBlank()) item { Text(article.caption, color = cs.onSurfaceVariant, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal, style = slant) }
                if ("tass.com" in story.link && "wikimedia" in it) item { Text("File photo \u00B7 Wikimedia Commons", fontSize = 11.sp, color = cs.onSurfaceVariant) }
            }
            items(article.blocks) { block ->
                Box(Modifier.appear()) {
                    if (block.picture != null) {
                        Column {
                            Picture(block.picture, Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)), androidx.compose.ui.layout.ContentScale.FillWidth)
                            if (block.caption.isNotBlank()) Text(block.caption, color = cs.onSurfaceVariant, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal, style = slant, modifier = Modifier.padding(top = 6.dp))
                        }
                    } else {
                        val picking = picked?.takeIf { it.block === block }?.let { reach(block.text, it.at, kind) }
                        Words(story.link, block, size, picking, follow) { at, x, y -> picked = Picked(block, at, x, y) }
                    }
                }
            }
            if (article.blocks.none { it.picture == null }) item {
                if (loading) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = cs.primary, strokeWidth = 2.dp)
                    Text("Loading the full story\u2026", Modifier.padding(start = 12.dp), color = cs.onSurfaceVariant)
                } else Text("The full story couldn't load. Check your internet and open it again.", color = cs.onSurfaceVariant)
            }
            if (article.blocks.any { it.picture == null }) item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                    val vote = NewsLook.vote(story.link)
                    Choose("Like", if (vote == 1) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, vote == 1) { NewsLook.setVote(context, story, 1) }
                    Choose("Dislike", if (vote == -1) Icons.Rounded.ThumbDown else Icons.Outlined.ThumbDown, vote == -1) { NewsLook.setVote(context, story, -1) }
                }
            }
        }
        TopArrow(list, Modifier.align(Alignment.BottomEnd))
        if (following) CircularProgressIndicator(Modifier.align(Alignment.Center).size(34.dp), color = cs.primary, strokeWidth = 3.dp)
        }
    }
    picked?.let { p -> Tools(story, p, kind, { kind = it }) { picked = null } }
}

@Composable
private fun Choose(label: String, icon: ImageVector, on: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.height(44.dp).clip(CircleShape).background(if (on) cs.primary.copy(alpha = 0.2f) else cs.onBackground.copy(alpha = 0.06f))
            .clickable(onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, tint = cs.onBackground, modifier = Modifier.size(18.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = cs.onBackground)
    }
}

/** A gentle lean, softer than a true italic. */
private val slant = TextStyle(textGeometricTransform = androidx.compose.ui.text.style.TextGeometricTransform(skewX = -0.12f))

/** A paragraph drawn the way its publisher wrote it, with the reader's highlights over it. */
@Composable
private fun Words(link: String, block: Block, size: Float, picking: Pair<Int, Int>?, onLink: (String) -> Unit, onHold: (Int, Int, Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val marks = Marks.all.filter { it.story.link == link }
    // A deep brick red for links, softer on dark pages.
    val red = if (cs.background.luminance() > 0.5f) Color(0xFFA8323A) else Color(0xFFE58B84)
    val text = buildAnnotatedString {
        append(block.text)
        block.spans.forEach {
            val look = when (it.style) {
                'a' -> SpanStyle(color = red, fontWeight = FontWeight.SemiBold)
                'b' -> if (block.kind != "h" && it.end - it.start > block.text.length * 0.6f) SpanStyle() else SpanStyle(fontWeight = FontWeight.Bold)
                else -> SpanStyle(fontStyle = FontStyle.Italic)
            }
            addStyle(look, it.start, it.end)
        }
        if (ArticlePage.signature.matches(block.text)) addStyle(SpanStyle(fontWeight = FontWeight.Bold, textGeometricTransform = slant.textGeometricTransform), 0, length)
        picking?.let { addStyle(SpanStyle(background = cs.primary.copy(alpha = 0.28f)), it.first, it.second) }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var placed by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val hold = Modifier.onGloballyPositioned { placed = it }.pointerInput(block) {
        detectTapGestures(onTap = { where ->
            val laid = layout ?: return@detectTapGestures
            val at = laid.getOffsetForPosition(where)
            val line = laid.getLineForVerticalPosition(where.y)
            if (where.x <= laid.getLineRight(line)) {
                block.spans.firstOrNull { it.style == 'a' && at >= it.start && at < it.end }?.let { onLink(it.url) }
            }
        }, onLongPress = { where ->
            val at = layout?.getOffsetForPosition(where) ?: return@detectTapGestures
            val screen = placed?.takeIf { it.isAttached }?.localToWindow(where) ?: return@detectTapGestures
            onHold(at, screen.x.toInt(), screen.y.toInt())
        })
    }
    val plain = TextStyle(fontSize = size.sp, lineHeight = (size * 1.6f).sp, lineBreak = LineBreak.Paragraph, textAlign = TextAlign.Start, color = cs.onBackground, fontFamily = MaterialTheme.typography.bodyLarge.fontFamily, fontWeight = if (NewsLook.bold) FontWeight.Bold else FontWeight.Normal)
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
        "h" -> body(plain.copy(fontSize = (size * 1.18f).sp, lineHeight = (size * 1.6f).sp, fontWeight = FontWeight.Bold, fontFamily = NewsLook.headline() ?: plain.fontFamily))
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
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
