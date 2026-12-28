package com.music.bitchord.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Audiomix: the animated progress bars; 0 everywhere else means the standard one. */
val FLOW_BAR_NAMES = listOf("Standard", "Aurora glow", "Waves", "Squiggle", "Pearl string", "Twin ribbons")

private const val TAU = (2 * PI).toFloat()

/**
 * One of the animated progress bars, in the chosen Material colour. It only draws:
 * dragging is left to whatever it is laid over. It flows while the song moves and
 * settles flat a moment after it stops.
 */
@Composable
fun FlowBar(
    style: Int,
    progress: () -> Float,
    ink: Color,
    modifier: Modifier = Modifier,
    /** Where a finger is, while one is on the bar. */
    held: () -> Float? = { null },
    /** A colour to draw in instead of the theme's. */
    tone: Color? = null,
) {
    val latest by rememberUpdatedState(progress)
    var at by remember { mutableFloatStateOf(progress().coerceIn(0f, 1f)) }
    var phase by remember { mutableFloatStateOf(0f) }
    var life by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        var seen = latest()
        var still = 2f
        while (true) withFrameNanos { now ->
            val passed = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
            last = now
            val to = latest().coerceIn(0f, 1f)
            still = if (to != seen) 0f else still + passed
            seen = to
            // Glides to each reading; a seek jumps.
            at = if (abs(to - at) > 0.02f) to else at + (to - at) * (passed * 6f).coerceAtMost(1f)
            val want = if (still < 1.2f) 1f else 0f
            life += (want - life) * (passed * 3f).coerceAtMost(1f)
            phase = (phase + passed * (0.25f + 0.75f * life)) % 1000f
        }
    }
    // White ink means a dark surface: the colour is lifted to stay bright on it.
    val dark = ink.luminance() > 0.5f
    val base = tone ?: PrismViolet
    val accent = tone ?: if (dark) lerp(base, Color.White, 0.46f) else lerp(base, Color.White, 0.18f)
    val light = lerp(accent, Color.White, 0.55f)
    Canvas(modifier.graphicsLayer {}) {
        val finger = held()
        val f = (finger ?: at).coerceIn(0f, 1f)
        val grown = if (finger != null) 1.35f else 1f
        when (style) {
            1 -> aurora(f, accent, light, ink, phase, life, grown)
            2 -> waves(f, accent, light, ink, phase, life, grown)
            3 -> squiggle(f, accent, ink, phase, life, grown)
            4 -> pearls(f, accent, light, ink, phase, life, grown)
            else -> ribbons(f, accent, light, ink, phase, life, grown)
        }
    }
}

private fun DrawScope.track(from: Float, ink: Color, thick: Float) {
    if (from < size.width) {
        drawLine(ink.copy(alpha = 0.16f), Offset(from, center.y), Offset(size.width, center.y), thick, StrokeCap.Round)
    }
}

/** A fine line lit from within: colours drifting along it and a head that breathes. */
private fun DrawScope.aurora(f: Float, accent: Color, light: Color, ink: Color, phase: Float, life: Float, grown: Float) {
    val y = center.y
    val x = size.width * f
    val thick = 4.dp.toPx()
    track(x, ink, thick * 0.7f)
    val run = 140.dp.toPx()
    val shift = (phase * run * 0.5f) % run
    val flow = Brush.linearGradient(
        0f to accent, 0.5f to light, 1f to accent,
        start = Offset(shift, y), end = Offset(shift + run, y),
        tileMode = androidx.compose.ui.graphics.TileMode.Repeated,
    )
    if (x > 0.5f) {
        for (ring in 3 downTo 1) {
            drawLine(flow, Offset(0f, y), Offset(x, y), thick + ring * 3.dp.toPx(), StrokeCap.Round, alpha = 0.07f)
        }
        drawLine(flow, Offset(0f, y), Offset(x, y), thick, StrokeCap.Round)
    }
    val breath = 1f + 0.18f * sin(phase * TAU * 0.6f) * life
    val halo = 13.dp.toPx() * breath * grown
    drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.42f), Color.Transparent), Offset(x, y), halo), halo, Offset(x, y))
    drawCircle(Color.White, 4.dp.toPx() * grown, Offset(x, y))
}

/** Three see-through swells rolling over one another in the played part. */
private fun DrawScope.waves(f: Float, accent: Color, light: Color, ink: Color, phase: Float, life: Float, grown: Float) {
    val y = center.y
    val x = size.width * f
    track(x, ink, 2.dp.toPx())
    val floor = y + 1.dp.toPx()
    val tall = size.height * 0.34f
    fun swell(colour: Color, alpha: Float, length: Float, speed: Float, height: Float) {
        val path = Path().apply { moveTo(0f, floor) }
        var p = 0f
        while (p <= x) {
            // Flat at both ends, so it rises out of the line and settles into the head.
            val ease = (p / 28.dp.toPx()).coerceAtMost(1f) * ((x - p) / 22.dp.toPx()).coerceIn(0f, 1f)
            val lift = (0.55f + 0.45f * sin(p / length * TAU - phase * speed * TAU)) * height * ease * life
            path.lineTo(p, floor - 2.dp.toPx() - lift)
            p += 3f
        }
        path.lineTo(x, floor)
        path.close()
        drawPath(path, colour.copy(alpha = alpha))
    }
    swell(accent, 0.24f, 96.dp.toPx(), 0.4f, tall)
    swell(light, 0.24f, 70.dp.toPx(), -0.3f, tall * 0.75f)
    swell(accent, 0.36f, 52.dp.toPx(), 0.55f, tall * 0.5f)
    if (x > 0.5f) drawLine(accent, Offset(0f, y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
    drawCircle(light.copy(alpha = 0.28f), 9.dp.toPx() * grown, Offset(x, y))
    drawCircle(light, 5.5.dp.toPx() * grown, Offset(x, y))
}

/** A smooth running squiggle up to an upright handle. */
private fun DrawScope.squiggle(f: Float, accent: Color, ink: Color, phase: Float, life: Float, grown: Float) {
    val y = center.y
    val thick = 4.dp.toPx()
    val gap = 6.dp.toPx()
    val x = (size.width * f).coerceIn(2.dp.toPx(), size.width - 2.dp.toPx())
    track(x + gap, ink, thick)
    val path = Path().apply { moveTo(0f, y) }
    val length = 32.dp.toPx()
    val amp = 2.6.dp.toPx() * life
    var p = 0f
    val end = x - gap
    while (p <= end) {
        val ease = (p / 18.dp.toPx()).coerceAtMost(1f)
        path.lineTo(p, y + sin(p / length * TAU - phase * TAU * 0.6f) * amp * ease)
        p += 2f
    }
    if (end > 0f) drawPath(path, accent, style = Stroke(thick, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawCircle(accent.copy(alpha = 0.25f), 10.dp.toPx() * grown, Offset(x, y))
    drawCircle(accent, 6.dp.toPx() * grown, Offset(x, y))
}

/** A string of pearls, a slow swell running along the played ones. */
private fun DrawScope.pearls(f: Float, accent: Color, light: Color, ink: Color, phase: Float, life: Float, grown: Float) {
    val y = center.y
    val x = size.width * f
    val rim = 5.dp.toPx()
    val count = (size.width / 11.dp.toPx()).toInt().coerceAtLeast(2)
    val step = (size.width - rim * 2) / (count - 1)
    for (i in 0 until count) {
        val at = rim + i * step
        if (at <= x) {
            val swell = sin(i * 0.55f - phase * TAU * 0.5f)
            val r = 3.4.dp.toPx() + 1.1.dp.toPx() * swell * life
            drawCircle(lerp(accent, light, (at / x).coerceIn(0f, 1f)), r, Offset(at, y))
        } else {
            drawCircle(ink.copy(alpha = 0.16f), 2.2.dp.toPx(), Offset(at, y))
        }
    }
    val head = Offset(x.coerceIn(rim, size.width - rim), y)
    val halo = 12.dp.toPx() * grown
    drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.45f), Color.Transparent), head, halo), halo, head)
    drawCircle(Color.White, 6.dp.toPx() * grown, head)
}

/** Two ribbons winding round each other up to a soft bead. */
private fun DrawScope.ribbons(f: Float, accent: Color, light: Color, ink: Color, phase: Float, life: Float, grown: Float) {
    val y = center.y
    val x = size.width * f
    track(x, ink, 2.dp.toPx())
    val length = 56.dp.toPx()
    val amp = 4.5.dp.toPx() * life
    fun ribbon(colour: Color, side: Float) {
        val path = Path().apply { moveTo(0f, y) }
        var p = 0f
        while (p <= x) {
            val ease = (p / 24.dp.toPx()).coerceAtMost(1f) * ((x - p) / 24.dp.toPx()).coerceIn(0f, 1f)
            path.lineTo(p, y + side * sin(p / length * TAU - phase * TAU * 0.55f) * amp * ease)
            p += 2f
        }
        path.lineTo(x, y)
        drawPath(path, colour, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    if (x > 0.5f) {
        ribbon(accent.copy(alpha = 0.45f), -1f)
        ribbon(accent, 1f)
    }
    drawCircle(light.copy(alpha = 0.28f), 10.dp.toPx() * grown, Offset(x, y))
    drawCircle(light, 6.dp.toPx() * grown, Offset(x, y))
}

/**
 * Two dots for a stretch with no words: they ride a soft wave and fill with light,
 * one after the other, as the break goes by. After Prism's gap dots (GPL-3.0-or-later).
 */
@Composable
fun WaitingDots(through: () -> Float, colour: Color, moving: Boolean, modifier: Modifier = Modifier) {
    val turn = if (moving) {
        rememberInfiniteTransition(label = "waiting").animateFloat(
            0f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart), label = "wave",
        ).value
    } else {
        0f
    }
    Canvas(modifier) {
        val r = 6.dp.toPx()
        val stride = 22.dp.toPx()
        val done = through().coerceIn(0f, 1f)
        repeat(2) { i ->
            val wave = if (moving) sin((turn - i * 0.22f) * TAU) else 0f
            val c = Offset(r * 1.4f + i * stride, center.y - wave * 4.dp.toPx())
            val lit = (done * 2f - i).coerceIn(0f, 1f)
            val grow = 1f + 0.16f * wave
            drawCircle(colour.copy(alpha = 0.3f), r * grow, c)
            if (lit > 0f) drawCircle(colour, r * grow * lit, c)
        }
    }
}
