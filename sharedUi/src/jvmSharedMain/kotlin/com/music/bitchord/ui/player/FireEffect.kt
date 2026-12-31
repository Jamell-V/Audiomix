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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.sin

/** Whether the fire plays when a fire button is tapped; the app keeps it between runs. */
object FireEffect {
    var enabled by mutableStateOf(true)

    /** Runs [burn] once from 0 to 1, if the effect is on: the icon dissolves, flares and is back. */
    suspend fun play(burn: Animatable<Float, *>) {
        if (!enabled) return
        burn.snapTo(0f)
        burn.animateTo(1f, tween(7000, easing = LinearEasing))
    }

    /** Taking a like back: no fire, the fill drains out of the icon. Runs [burn] from -1 to 0. */
    suspend fun putOut(burn: Animatable<Float, *>) {
        if (!enabled) {
            burn.snapTo(1f)
            return
        }
        burn.snapTo(-1f)
        burn.animateTo(0f, tween(4500, easing = LinearEasing))
        burn.snapTo(1f)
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
 * from 0 to 1 the icon dissolves and a fire of the very same shape burns up inside it; from -1
 * to 0 its fill drains away. Nothing is ever drawn outside the icon, so the button never moves.
 */
@Composable
fun FireIcon(
    burn: Float, filled: Boolean, tint: Color, description: String?, modifier: Modifier = Modifier,
    /** The outline's weight, and whether the resting icon is softly filled, as the song menu draws it. */
    line: Float = 1.7f, shaded: Boolean = false,
) {
    val flame = remember { PathParser().parsePathString(OUTLINE).toPath() }
    Canvas(modifier.semantics { if (description != null) contentDescription = description }) {
        val unit = size.minDimension / 24f
        fun outline(color: Color, alpha: Float, effect: PathEffect? = null) = drawPath(
            flame, color, alpha = alpha,
            style = Stroke(width = line, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect),
        )
        scale(unit, unit, pivot = Offset.Zero) {
            when {
                burn >= 1f -> {
                    if (filled) drawPath(flame, tint) else if (shaded) drawPath(flame, tint, alpha = 0.26f)
                    outline(tint, 1f)
                }
                burn < 0f -> drain(flame, burn + 1f, tint, shaded, ::outline)
                else -> {
                    // The icon breaks into pieces and is gone almost at once.
                    val gone = (burn / 0.22f).coerceIn(0f, 1f)
                    if (gone < 1f) {
                        outline(
                            lerp(tint, Flame, gone), 1f - gone,
                            PathEffect.dashPathEffect(floatArrayOf(4f - 3.6f * gone, 0.2f + 3.6f * gone), gone * 6f),
                        )
                    }
                    // Then the same shape catches from the foot, burns, and settles back.
                    val catch = ((burn - 0.08f) / 0.24f).coerceIn(0f, 1f)
                    val settle = ((burn - 0.74f) / 0.26f).coerceIn(0f, 1f)
                    if (catch > 0f) blaze(flame, burn, catch, 1f - settle)
                    if (settle > 0f) {
                        if (filled) drawPath(flame, tint, alpha = settle) else if (shaded) drawPath(flame, tint, alpha = 0.26f * settle)
                        outline(tint, settle)
                    }
                }
            }
        }
    }
}

/** The unlike: the solid fill sinks out of the icon, the line stays, and a few ashes drop inside it. */
private fun DrawScope.drain(
    flame: Path, p: Float, tint: Color, shaded: Boolean,
    outline: (Color, Float, PathEffect?) -> Unit,
) {
    val fall = (p / 0.72f).coerceIn(0f, 1f)
    val level = 2f + 21f * fall * fall
    val squeeze = 1f - 0.16f * kotlin.math.sin(p * Math.PI).toFloat()
    scale(squeeze, squeeze, pivot = Offset(12f, 13f)) {
        if (shaded) drawPath(flame, tint, alpha = 0.26f)
        clipPath(flame) {
            drawRect(tint, topLeft = Offset(0f, level), size = Size(24f, 24f - level))
            repeat(6) { i ->
                val life = (p * 1.6f - i * 0.11f).coerceIn(0f, 1f)
                if (life > 0f && life < 1f) {
                    drawCircle(
                        tint, radius = 1.1f * (1f - life),
                        center = Offset(8f + (i * 3.7f) % 8f, level - 3f + 6f * life), alpha = 1f - life,
                    )
                }
            }
        }
        outline(tint, 1f, null)
    }
}

/**
 * Fire cut to the icon's own shape: the whole silhouette alight, with hotter copies of the
 * same shape licking inside it. [catch] is how far up it has reached, [alpha] how strong it is.
 */
private fun DrawScope.blaze(flame: Path, t: Float, catch: Float, alpha: Float) {
    fun flicker(speed: Float, phase: Float) = 0.65f * sin(t * speed + phase) + 0.35f * sin(t * speed * 1.73f + phase * 2.1f)

    val top = 22.5f - 21.5f * catch
    clipPath(flame) {
        clipRect(left = 0f, top = top, right = 24f, bottom = 24f) {
            drawPath(flame, Brush.verticalGradient(listOf(Color(0xFFD62A0C), Ember, Flame), startY = 2f, endY = 22f), alpha = alpha)
            fun inner(color: Color, wide: Float, tall: Float, speed: Float, phase: Float) =
                scale(wide * (1f + 0.09f * flicker(speed, phase)), tall * (1f + 0.13f * flicker(speed * 1.3f, phase + 2f)), pivot = Offset(12f, 21.6f)) {
                    drawPath(flame, color, alpha = alpha)
                }
            inner(Flame, 0.80f, 0.80f, 34f, 1f)
            inner(Glow, 0.57f, 0.60f, 47f, 3f)
            inner(Color(0xFFFFF3C4), 0.33f, 0.36f, 59f, 5f)
        }
    }
    drawPath(
        flame, Ember, alpha = alpha * catch,
        style = Stroke(width = 1.2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}
