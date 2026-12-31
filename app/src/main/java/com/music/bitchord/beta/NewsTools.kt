package com.music.bitchord.beta

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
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
import kotlin.math.absoluteValue
import kotlin.math.sin

private val paper = Color(0xFFE2E4FB)
private val inkDark = Color(0xFF26273A)
private val chosen = Color(0x1F26273A)

/** A saved mark on one line of text: a marker stroke, an underline, a strike through or a wave. */
internal fun DrawScope.ink(mark: Mark, strength: Float, left: Float, right: Float, base: Float, em: Float) {
    val color = Marks.color(mark.color)
    val thick = 2.dp.toPx()
    when (mark.style) {
        1 -> drawLine(color, Offset(left, base + em * 0.2f), Offset(right, base + em * 0.2f), thick, StrokeCap.Round)
        2 -> drawLine(color, Offset(left, base - em * 0.3f), Offset(right, base - em * 0.3f), thick, StrokeCap.Round)
        3 -> drawPath(wave(left, right, base + em * 0.22f, 1.8.dp.toPx(), 8.dp.toPx()), color, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
        else -> drawRoundRect(
            color.copy(alpha = strength), Offset(left - 2.dp.toPx(), base - em * 0.86f),
            Size(right - left + 4.dp.toPx(), em * 1.12f), CornerRadius(5.dp.toPx()),
        )
    }
}

private fun wave(left: Float, right: Float, y: Float, height: Float, length: Float) = Path().apply {
    moveTo(left, y)
    var x = left
    while (x < right) {
        x = minOf(x + length / 8f, right)
        lineTo(x, y + height * sin((x - left) / length * 2f * Math.PI.toFloat()))
    }
}

/** The box of tools over what was held: line style, colour, then words that swipe sideways. */
@Composable
internal fun Tools(story: Story, picked: Picked, kind: Int, onKind: (Int) -> Unit, onAll: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val (from, to) = reach(picked.block.text, picked.at, if (picked.whole) 2 else kind)
    val words = picked.block.text.substring(from, to)
    val there = Marks.over(story.link, picked.block.text, from, to)
    var writing by remember(picked) { mutableStateOf(false) }
    var note by remember(picked) { mutableStateOf(there.firstOrNull { it.note.isNotBlank() }?.note.orEmpty()) }
    var style by remember(picked) { mutableStateOf(there.firstOrNull()?.style ?: Marks.lastStyle) }
    val color = there.firstOrNull()?.color ?: Marks.lastColor
    fun mark(c: Int = color, s: Int = style) = Marks.put(context, story, picked.block.text, from, to, c, note.ifBlank { null }, s)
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
    val wide = (LocalConfiguration.current.screenWidthDp - 24).coerceAtMost(340).dp
    Popup(popupPositionProvider = spot, onDismissRequest = onClose, properties = PopupProperties(focusable = true)) {
        val shape = RoundedCornerShape(30.dp)
        Column(
            Modifier.padding(10.dp).width(wide).shadow(10.dp, shape).clip(shape).background(paper).padding(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("Highlight style", "Underline", "Strike through", "Wavy underline", "Send to another app").forEachIndexed { i, name ->
                    Box(
                        Modifier.size(width = 52.dp, height = 40.dp).clip(RoundedCornerShape(14.dp)).background(if (i == style && i < 4) chosen else Color.Transparent)
                            .semantics { contentDescription = name }
                            .clickable {
                                if (i == 4) { share(context, "\u201C$words\u201D\n\n${story.title}\n${story.link}"); onClose() }
                                else { style = i; mark(s = i) }
                            },
                        contentAlignment = Alignment.Center,
                    ) { StyleMark(i) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Marks.order.forEach { i ->
                    Box(
                        Modifier.size(width = 52.dp, height = 34.dp).clip(CircleShape).semantics { contentDescription = "Colour ${i + 1}" }
                            .clickable { mark(c = i); onClose() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(width = if (there.any { it.color == i }) 52.dp else 46.dp, height = if (there.any { it.color == i }) 32.dp else 26.dp).clip(CircleShape).background(Marks.colors[i]))
                    }
                }
            }
            if (writing) {
                OutlinedTextField(
                    note, { note = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), placeholder = { Text("Your note", fontSize = 13.sp, color = inkDark.copy(alpha = 0.6f)) },
                    maxLines = 4, shape = RoundedCornerShape(18.dp), textStyle = TextStyle(fontSize = 13.sp, color = inkDark),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = inkDark.copy(alpha = 0.4f), unfocusedBorderColor = inkDark.copy(alpha = 0.2f), cursorColor = inkDark),
                )
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(36.dp).clip(CircleShape).background(chosen)
                        .clickable { mark(); onClose() },
                    contentAlignment = Alignment.Center,
                ) { Text("Save note", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = inkDark) }
            } else {
                fun copy() = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("News", words))
                fun done(run: () -> Unit): () -> Unit = { run(); onClose() }
                val pages: List<List<Pair<String, () -> Unit>>> = listOf(
                    listOf(
                        "Copy" to done { copy(); Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show() },
                        if (there.isEmpty()) "Highlight" to done { mark() } else "Remove" to done { Marks.remove(context, there) },
                        "Note" to { writing = true },
                        "Dict." to done { web(context, "https://www.google.com/search?q=" + Uri.encode("define $words")) },
                    ),
                    listOf(
                        "Select all" to onAll,
                        (if (kind == 0 && !picked.whole) "Sentence" else "Word") to { onKind(if (kind == 0 && !picked.whole) 1 else 0) },
                        "Share" to done { share(context, "\u201C$words\u201D\n\n${story.title}\n${story.link}") },
                        "Search" to done { web(context, "https://www.google.com/search?q=" + Uri.encode(words)) },
                    ),
                    listOf(
                        "Ask ChatGPT" to done { ask(context, "ChatGPT", "com.openai.chatgpt", "https://chatgpt.com/?q=", words) },
                        "Ask Gemini" to done { ask(context, "Gemini", "com.google.android.apps.bard", "https://gemini.google.com/app", words) },
                        "Ask Claude" to done { ask(context, "Claude", "com.anthropic.claude", "https://claude.ai/new?q=", words) },
                    ),
                    listOf(
                        "Translate" to done { translate(context, words) },
                        "Read aloud" to done { Voice.say(context, words) },
                    ),
                )
                val pager = rememberPagerState { pages.size }
                HorizontalPager(pager, Modifier.fillMaxWidth().height(36.dp)) { page ->
                    // Words fade as they travel, so none is ever seen sliced at the edge.
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp).graphicsLayer {
                            alpha = (1f - ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue * 2f).coerceIn(0f, 1f)
                        },
                        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        pages[page].forEach { (label, run) ->
                            Box(Modifier.height(36.dp).clip(CircleShape).clickable(onClick = run).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                                Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = inkDark, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
                Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(pages.size) { Box(Modifier.size(5.dp).clip(CircleShape).background(inkDark.copy(alpha = if (it == pager.currentPage) 0.6f else 0.18f))) }
                }
            }
        }
    }
}

/** A letter T wearing each line style, and linked dots for sending on. */
@Composable
private fun StyleMark(style: Int) {
    Canvas(Modifier.size(24.dp)) {
        val u = size.width / 24f
        fun at(x: Float, y: Float) = Offset(x * u, y * u)
        fun line(a: Offset, b: Offset, color: Color = inkDark) = drawLine(color, a, b, 2f * u, StrokeCap.Round)
        if (style == 4) {
            line(at(6f, 12f), at(17f, 6f)); line(at(6f, 12f), at(17f, 18f))
            listOf(at(6f, 12f), at(17f, 6f), at(17f, 18f)).forEach { drawCircle(inkDark, 3.2f * u, it) }
            return@Canvas
        }
        if (style == 0) drawRoundRect(inkDark, at(2f, 2f), Size(20f * u, 20f * u), CornerRadius(5f * u))
        val letter = if (style == 0) paper else inkDark
        val top = when (style) { 0 -> 7f; 2 -> 4f; else -> 3f }
        val foot = when (style) { 0 -> 17f; 2 -> 20f; else -> 15f }
        line(at(7f, top), at(17f, top), letter)
        line(at(12f, top), at(12f, foot), letter)
        when (style) {
            1 -> line(at(5f, 21f), at(19f, 21f))
            2 -> line(at(4f, 12f), at(20f, 12f))
            3 -> drawPath(wave(4f * u, 20f * u, 20.5f * u, 1.7f * u, 7f * u), inkDark, style = Stroke(1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private fun web(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(context, "No browser found", Toast.LENGTH_SHORT).show() }
}

/** Hands the words to an assistant's own app; without the app, its website opens. */
private fun ask(context: Context, name: String, app: String, site: String, words: String) {
    val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clip.setPrimaryClip(ClipData.newPlainText("News", words))
    fun send(intent: Intent) = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    val text = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words)
    if (send(Intent(text).setPackage(app))) return
    // On many phones Gemini lives inside the Google app.
    if (name == "Gemini") {
        context.packageManager.queryIntentActivities(Intent(text).setPackage("com.google.android.googlequicksearchbox"), 0)
            .firstOrNull { "gemini" in it.loadLabel(context.packageManager).toString().lowercase() || "robin" in it.activityInfo.name.lowercase() }
            ?.let { if (send(Intent(text).setClassName(it.activityInfo.packageName, it.activityInfo.name))) return }
    }
    val opened = context.packageManager.getLaunchIntentForPackage(app)?.let(::send) == true
    if (!opened) web(context, if (site.endsWith("=")) site + Uri.encode(words.take(1500)) else site)
    if (opened || !site.endsWith("=")) Toast.makeText(context, "Copied. Paste it into $name", Toast.LENGTH_LONG).show()
}

private fun translate(context: Context, words: String) {
    val app = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT, words)
        .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true).setPackage("com.google.android.apps.translate").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(app) }.isFailure) web(context, "https://translate.google.com/?sl=auto&tl=en&text=" + Uri.encode(words.take(1500)))
}

/** The phone's own reading voice. */
private object Voice {
    private var engine: TextToSpeech? = null
    private var ready = false

    fun say(context: Context, words: String) {
        val now = engine
        if (now != null && ready) { now.speak(words, TextToSpeech.QUEUE_FLUSH, null, "news"); return }
        now?.shutdown()
        engine = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) engine?.speak(words, TextToSpeech.QUEUE_FLUSH, null, "news")
            else Toast.makeText(context.applicationContext, "No reading voice on this phone", Toast.LENGTH_SHORT).show()
        }
    }
}
