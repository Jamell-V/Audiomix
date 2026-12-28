package com.music.bitchord.ui.components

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

/** A live station's bar: red, full, in the look picked in Settings, with a head that beats at its end. */
@Composable
fun LiveBar(flow: Int, modifier: Modifier = Modifier, year: Int = -1) {
    val beat by rememberInfiniteTransition(label = "live").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "beat",
    )
    val styled = flow > 0 || (year in 0..11 && year != 4)
    Box(modifier.height(24.dp), contentAlignment = Alignment.Center) {
        if (styled) {
            // Drawn past the end and cut there, so the style's own head never shows: only the red one does.
            Box(Modifier.matchParentSize().padding(end = 6.dp).clipToBounds(), contentAlignment = Alignment.CenterStart) {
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
            val end = Offset(size.width - r, size.height / 2f)
            if (!styled) drawLine(LiveRed, Offset(0f, end.y), end, 4.dp.toPx(), StrokeCap.Round)
            drawCircle(LiveRed.copy(alpha = (1f - beat) * 0.55f), r * (1f + beat * 1.2f), end)
            drawCircle(LiveRed, r * (1.1f - beat * 0.2f), end)
        }
    }
}
