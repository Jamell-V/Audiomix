package com.music.bitchord.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The spinner's colour: the search field's shade of the chosen Material colour, deepened enough to see. */
@Composable
fun spinnerColor(): Color = lerp(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.primary, 0.35f)

/** A cycling ring in the Material colour, with round ends, that stretches and gathers as it turns. */
@Composable
fun SoftSpinner(size: Dp = 30.dp, stroke: Dp = 3.dp) {
    val move = rememberInfiniteTransition(label = "spin")
    val turn by move.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "turn")
    val sweep by move.animateFloat(40f, 260f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sweep")
    val ink = spinnerColor()
    Canvas(Modifier.size(size)) {
        val w = stroke.toPx()
        val at = Offset(w / 2, w / 2)
        val across = Size(this.size.width - w, this.size.height - w)
        drawArc(ink.copy(alpha = 0.22f), 0f, 360f, false, at, across, style = Stroke(w))
        rotate(turn - sweep / 2) {
            drawArc(ink, 0f, sweep, false, at, across, style = Stroke(w, cap = StrokeCap.Round))
        }
    }
}

/** The ring centred on a line of its own. */
@Composable
fun SoftSpinnerLine(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) { SoftSpinner() }
}
