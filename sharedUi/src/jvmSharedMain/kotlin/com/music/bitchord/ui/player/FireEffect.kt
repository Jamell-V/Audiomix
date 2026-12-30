package com.music.bitchord.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Whether the flames play when a fire button is tapped; the app keeps it between runs. */
object FireEffect {
    var enabled by mutableStateOf(true)

    /** Runs [burn] once from 0 to 1, if the effect is on. */
    suspend fun play(burn: Animatable<Float, *>) {
        if (!enabled) return
        burn.snapTo(0f)
        burn.animateTo(1f, tween(1500, easing = LinearEasing))
    }
}

private val Ember = Color(0xFFE8391A)
private val Flame = Color(0xFFFF7A1A)
private val Glow = Color(0xFFFFC53D)

/** Tongues of flame licking up round the button, and a few sparks; [t] runs 0 to 1. */
@Composable
fun FireFlames(t: Float, scale: Float = 1f) {
    Canvas(Modifier.requiredSize(140.dp).graphicsLayer { scaleX = scale; scaleY = scale }) {
        val cx = size.width / 2
        val cy = size.height / 2
        val r = 24.dp.toPx()
        // Up fast, as petrol catches, then dying away.
        val heat = if (t < 0.18f) t / 0.18f else 1f - (t - 0.18f) / 0.82f
        drawCircle(
            Brush.radialGradient(listOf(Flame.copy(alpha = 0.55f * heat), Color.Transparent), center = center, radius = r * 2.1f),
            radius = r * 2.1f,
        )
        for (i in 0 until 15) {
            val a = (-25f + i * (230f / 14)) * (PI.toFloat() / 180f)
            val x = cx + cos(a) * r * 0.92f
            val y = cy + sin(a) * r * 0.92f
            val flick = 0.75f + 0.25f * sin(t * 38f + i * 2.4f)
            val h = (20 + (i * 7 % 5) * 6).dp.toPx() * heat * flick
            val w = 6.5.dp.toPx() * (0.6f + 0.4f * heat)
            val sway = sin(t * 24f + i * 1.7f) * 5.dp.toPx()
            val tongue = Path().apply {
                moveTo(x - w, y)
                quadraticTo(x - w * 0.7f, y - h * 0.45f, x + sway, y - h)
                quadraticTo(x + w * 0.9f, y - h * 0.4f, x + w, y)
                quadraticTo(x, y + w, x - w, y)
                close()
            }
            drawPath(
                tongue,
                Brush.verticalGradient(
                    listOf(Glow.copy(alpha = 0f), Glow.copy(alpha = 0.75f * heat), Flame.copy(alpha = 0.8f * heat), Ember.copy(alpha = 0.55f * heat)),
                    startY = y - h, endY = y + w,
                ),
            )
        }
        for (i in 0 until 12) {
            val life = (t * 1.5f - i * 0.04f).coerceIn(0f, 1f)
            if (life <= 0f || life >= 1f) continue
            val x = cx + ((i * 37 % 25) - 12) * 2.2.dp.toPx() + sin(life * 9f + i) * 4.dp.toPx()
            val y = cy + r * 0.4f - life * (48 + i * 29 % 20).dp.toPx()
            drawCircle(lerp(Glow, Ember, life).copy(alpha = 1f - life), radius = 2.2.dp.toPx() * (1f - life * 0.6f), center = androidx.compose.ui.geometry.Offset(x, y))
        }
    }
}
