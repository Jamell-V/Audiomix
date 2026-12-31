package com.music.bitchord.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.sin

/** Whether the fire plays when a fire button is tapped; the app keeps it between runs. */
object FireEffect {
    var enabled by mutableStateOf(true)

    /** Runs [burn] once from 0 to 1, if the effect is on. */
    suspend fun play(burn: Animatable<Float, *>) {
        if (!enabled) return
        burn.snapTo(0f)
        burn.animateTo(1f, tween(1800, easing = LinearEasing))
    }
}

private val Ember = Color(0xFFE8391A)
private val Flame = Color(0xFFFF7A1A)
private val Glow = Color(0xFFFFC53D)

/** The flame's outline, on a 24 by 24 field (path from Lucide, ISC). */
private const val OUTLINE =
    "M8.5 14.5A2.5 2.5 0 0 0 11 12c0-1.38-.5-2-1-3-1.072-2.143-.224-4.054 2-6 .5 2.5 2 4.9 4 6.5 2 1.6 3 3.5 3 5.5" +
        "a7 7 0 1 1-14 0c0-1.153.433-2.294 1-3a2.5 2.5 0 0 0 2.5 2.5z"

/**
 * The fire button's icon. At rest it is drawn in line, or solid once liked. While [burn] runs
 * from 0 to 1 the lines break up, fire fills the flame from the foot, and the lines come back.
 * Nothing is ever drawn outside the icon, so the button never moves.
 */
@Composable
fun FireIcon(
    burn: Float, filled: Boolean, tint: Color, description: String?, modifier: Modifier = Modifier,
    /** The outline's weight, and whether the resting icon is softly filled, as the song menu draws it. */
    line: Float = 1.7f, shaded: Boolean = false,
) {
    val flame = remember { PathParser().parsePathString(OUTLINE).toPath() }
    Canvas(modifier.semantics { if (description != null) contentDescription = description }) {
        val rise = when {
            burn >= 1f -> 0f
            burn < 0.2f -> burn / 0.2f
            burn < 0.72f -> 1f
            else -> (1f - burn) / 0.28f
        }
        val heat = rise * rise * (3f - 2f * rise)
        val unit = size.minDimension / 24f
        scale(unit, unit, pivot = Offset.Zero) {
            if (filled) drawPath(flame, tint, alpha = 1f - heat)
            else if (shaded) drawPath(flame, tint, alpha = 0.26f * (1f - heat))
            if (heat > 0f) blaze(burn, heat)
            // The lines melt into pieces in the fire's colour, then join up again.
            drawPath(
                flame,
                lerp(tint, Flame, heat),
                alpha = 1f - 0.9f * heat,
                style = Stroke(
                    width = line,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = if (heat > 0.02f) {
                        PathEffect.dashPathEffect(floatArrayOf(4.2f - 3.4f * heat, 3.2f * heat), burn * 36f)
                    } else {
                        null
                    },
                ),
            )
        }
    }
}

/**
 * A live flame on the 24 by 24 field: a glow, tongues that lick and sway at their own pace,
 * hotter colours toward the middle, a touch of blue at the foot and sparks flying off.
 */
private fun DrawScope.blaze(t: Float, heat: Float) {
    fun flicker(speed: Float, phase: Float) = 0.65f * sin(t * speed + phase) + 0.35f * sin(t * speed * 1.73f + phase * 2.1f)

    /** One tongue standing on [foot]: round below, drawn out to a tip that whips from side to side. */
    fun tongue(x: Float, foot: Float, half: Float, tall: Float, sway: Float, curl: Float) = Path().apply {
        val tipX = x + sway
        val tipY = foot - tall
        moveTo(x, foot)
        cubicTo(x - half * 1.3f, foot, x - half * 1.15f, foot - tall * 0.34f, x - half * 0.55f + curl, foot - tall * 0.52f)
        quadraticTo(x - half * 0.05f + curl, foot - tall * 0.72f, tipX, tipY)
        quadraticTo(x + half * 0.2f - curl, foot - tall * 0.66f, x + half * 0.72f - curl, foot - tall * 0.47f)
        cubicTo(x + half * 1.3f, foot - tall * 0.27f, x + half * 1.25f, foot, x, foot)
        close()
    }

    fun paint(path: Path, top: Float, colors: List<Color>, alpha: Float = 1f) =
        drawPath(path, Brush.verticalGradient(colors, startY = top, endY = 22.5f), alpha = alpha * heat)

    drawCircle(
        Brush.radialGradient(listOf(Flame.copy(alpha = 0.5f), Color.Transparent), center = Offset(12f, 15f), radius = 11.5f),
        radius = 11.5f, center = Offset(12f, 15f), alpha = heat * (0.85f + 0.15f * flicker(47f, 0f)),
    )
    val grow = 0.35f + 0.65f * heat
    val outer = listOf(Color(0x00E8391A), Ember, Color(0xFFD62A0C))
    // The side licks, then the main body over them.
    listOf(-1f, 1f).forEach { side ->
        val tall = (13f + 2.8f * flicker(39f, side * 2f)) * grow
        paint(tongue(12f + side * 4.8f, 22f, 3.2f, tall, side * 1.2f + 1.3f * flicker(31f, side), 0.6f * side), 22f - tall, outer)
    }
    val tall = (19.5f + 1.4f * flicker(33f, 1f)) * grow
    paint(tongue(12f, 22.4f, 6.6f, tall, 2.2f * flicker(27f, 0.5f), 0.9f * flicker(44f, 3f)), 22f - tall, outer)
    val mid = (14.5f + 2.2f * flicker(46f, 4f)) * grow
    paint(tongue(12f, 22.2f, 4.7f, mid, 1.9f * flicker(36f, 2f), -0.8f * flicker(29f, 1f)), 22f - mid, listOf(Color(0x66FF7A1A), Flame, Color(0xFFFF5A0E)))
    val inner = (10f + 2f * flicker(57f, 2f)) * grow
    paint(tongue(12f, 21.8f, 3.1f, inner, 1.4f * flicker(49f, 5f), 0.5f * flicker(61f, 0f)), 22f - inner, listOf(Color(0x99FFC53D), Glow, Color(0xFFFFB02E)))
    val core = (5.6f + 1.2f * flicker(71f, 1f)) * grow
    paint(tongue(12f, 21.5f, 1.8f, core, 0.7f * flicker(63f, 2f), 0f), 22f - core, listOf(Color(0xFFFFE27A), Color(0xFFFFF8DC)))
    drawOval(
        Color(0xFF5AA9FF), topLeft = Offset(9.8f, 20.6f), size = Size(4.4f, 1.6f), alpha = 0.4f * heat,
    )
    // Sparks: each leaves the fire, drifts and dies, then another takes its place.
    repeat(5) { i ->
        val life = (t * (3.1f + i * 0.37f) + i * 0.23f) % 1f
        val x = 12f + (i - 2) * 2.3f + 1.6f * sin(life * 7f + i)
        drawCircle(
            lerp(Glow, Ember, life), radius = 0.75f * (1f - life * 0.6f),
            center = Offset(x, 13f - 12f * life), alpha = heat * (1f - life),
        )
    }
}
