package com.music.bitchord.ui.components

import com.music.bitchord.ui.LiveRadio
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

val LiveRed = Color(0xFFE5484D)

/**
 * A live station's bar: red, in the look picked in Settings, with a beating head. The head sits at
 * the end while live; with [seek] it can be dragged back into what has been kept since tuning in.
 */
@Composable
fun LiveBar(flow: Int, modifier: Modifier = Modifier, year: Int = -1, seek: Boolean = false) {
    val beat by rememberInfiniteTransition(label = "live").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "beat",
    )
    val styled = flow > 0 || (year in 0..11 && year != 4)
    var held by remember { mutableStateOf<Float?>(null) }
    val span = LiveRadio.span
    val windable = seek && span >= 5
    val place = held ?: if (span >= 5) (1f - LiveRadio.behind.toFloat() / span).coerceIn(0f, 1f) else 1f
    val touch = if (!windable) Modifier else Modifier
        .pointerInput(Unit) { detectTapGestures { LiveRadio.rewind?.invoke(it.x / size.width) } }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { held = (it.x / size.width).coerceIn(0f, 1f) },
                onDragEnd = { held?.let { to -> LiveRadio.rewind?.invoke(to) }; held = null },
                onDragCancel = { held = null },
            ) { change, _ ->
                change.consume()
                held = (change.position.x / size.width).coerceIn(0f, 1f)
            }
        }
    Box(modifier.height(24.dp).then(touch), contentAlignment = Alignment.CenterStart) {
        if (styled && place > 0.04f) {
            // Drawn past the end and cut there, so the style's own head never shows: only the red one does.
            Box(Modifier.fillMaxWidth(place).height(24.dp).padding(end = 6.dp).clipToBounds(), contentAlignment = Alignment.CenterStart) {
                val long = Modifier.layout { measurable, limits ->
                    val drawn = measurable.measure(Constraints.fixedWidth(limits.maxWidth + 32.dp.roundToPx()))
                    layout(limits.maxWidth, drawn.height) { drawn.place(0, 0) }
                }
                if (flow > 0) {
                    FlowBar(flow, { 1f }, LiveRed, long.height(24.dp), tone = LiveRed)
                } else {
                    com.music.bitchord.ui.screens.YearProgressBar(
                        style = year, progress = { 1f }, color = LiveRed, track = LiveRed.copy(alpha = 0.25f), modifier = long,
                    )
                }
            }
        }
        Canvas(Modifier.matchParentSize()) {
            val r = 6.dp.toPx()
            val head = Offset((size.width * place - r).coerceIn(r, size.width - r), size.height / 2f)
            if (place < 1f) drawLine(LiveRed.copy(alpha = 0.28f), head, Offset(size.width - r, head.y), 3.dp.toPx(), StrokeCap.Round)
            if (!styled) drawLine(LiveRed, Offset(0f, head.y), head, 4.dp.toPx(), StrokeCap.Round)
            drawCircle(LiveRed.copy(alpha = (1f - beat) * 0.55f), r * (1f + beat * 1.2f), head)
            drawCircle(LiveRed, r * (1.1f - beat * 0.2f), head)
        }
    }
}
