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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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
fun FireIcon(burn: Float, filled: Boolean, tint: Color, description: String?, modifier: Modifier = Modifier) {
    val flame = remember { PathParser().parsePathString(OUTLINE).toPath() }
    Canvas(modifier.semantics { if (description != null) contentDescription = description }) {
        val rise = when {
            burn >= 1f -> 0f
            burn < 0.3f -> burn / 0.3f
            burn < 0.65f -> 1f
            else -> (1f - burn) / 0.35f
        }
        val heat = rise * rise * (3f - 2f * rise)
        val unit = size.minDimension / 24f
        scale(unit, unit, pivot = Offset.Zero) {
            if (filled) drawPath(flame, tint, alpha = 1f - heat)
            if (heat > 0f) {
                clipPath(flame) {
                    // The fire's surface, rolling as it climbs.
                    val level = 23f - 23f * heat
                    val body = Path().apply {
                        moveTo(0f, 24f)
                        var x = 0f
                        while (x <= 24f) {
                            lineTo(x, level + 1.5f * sin(x * 0.6f + burn * 34f) + 0.9f * sin(x * 1.4f - burn * 52f))
                            x += 1f
                        }
                        lineTo(24f, 24f)
                        close()
                    }
                    drawPath(body, Brush.verticalGradient(listOf(Glow, Flame, Ember), startY = level, endY = 23f))
                    // A bright heart that flickers at the foot.
                    val tall = 10f * heat * (0.85f + 0.15f * sin(burn * 60f))
                    val lean = 1.4f * sin(burn * 41f)
                    val heart = Path().apply {
                        moveTo(12f + lean, 21f - tall)
                        quadraticTo(16.5f, 18.5f, 12f, 21.5f)
                        quadraticTo(7.5f, 18.5f, 12f + lean, 21f - tall)
                        close()
                    }
                    drawPath(heart, Color(0xFFFFF0B0), alpha = 0.9f * heat)
                }
            }
            // The lines melt into pieces in the fire's colour, then join up again.
            drawPath(
                flame,
                lerp(tint, Flame, heat),
                alpha = if (filled && heat == 0f) 1f else 1f - 0.55f * heat,
                style = Stroke(
                    width = 1.7f,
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
