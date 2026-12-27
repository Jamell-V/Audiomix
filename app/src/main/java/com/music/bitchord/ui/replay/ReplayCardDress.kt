package com.music.bitchord.ui.replay

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.random.Random

/** Audiomix: how the card that opens the Replay is dressed on this visit. */
internal class ReplayCardDress private constructor(random: Random, before: ReplayCardDress?) {
    val hue: Float = ((before?.hue ?: (random.nextFloat() * 360f)) + 60f + random.nextFloat() * 240f) % 360f
    val gap: Float = listOf(35f, -40f, 80f, -80f, 150f)[random.nextInt(5)]
    val arrangement: Int = fresh(random, 5, before?.arrangement)
    private val pattern: Int = fresh(random, 5, before?.pattern)
    val corner: Int = listOf(12, 18, 26, 36)[random.nextInt(4)]
    val title: String = listOf("Your Replay", "Your story", "Press play on you", "Your music, retold", "Play it back", "The Replay", "Look what you played")[random.nextInt(7)]
    val button: String = listOf("Swipe through it", "Open the story", "Show me", "Let's go", "Unwrap it", "Play my Replay")[random.nextInt(6)]

    private fun fresh(random: Random, n: Int, before: Int?): Int {
        val v = random.nextInt(n)
        return if (v == before) (v + 1 + random.nextInt(n - 1)) % n else v
    }

    /** Where a cover stands: [side] is -1, 0 or 1; [spread] opens it out, [float] breathes. */
    fun place(scope: GraphicsLayerScope, side: Float, spread: Float, float: Float) = with(scope) {
        val dp = density
        val bob = (if (side == 0f) float * 5f else -float * 3f) * dp
        when (arrangement) {
            // Fanned.
            0 -> { translationX = side * 78f * dp * spread; translationY = bob; rotationZ = side * 10f * spread + float * 1.2f }
            // Stacked and leaning.
            1 -> { translationX = side * 34f * dp * spread; translationY = bob - kotlin.math.abs(side) * 8f * dp; rotationZ = side * 17f * spread - float }
            // Stepping up.
            2 -> { translationX = side * 92f * dp * spread; translationY = side * -34f * dp * spread + bob }
            // Circles in a row.
            3 -> { translationX = side * 88f * dp * spread; translationY = bob * 1.8f; rotationZ = float * 6f }
            // Turned like open doors.
            else -> { translationX = side * 84f * dp * spread; translationY = bob; rotationY = -side * 38f * spread; cameraDistance = 14f * dp }
        }
    }

    /** The slow shapes drifting behind the covers. */
    fun backdrop(scope: DrawScope, ink: Color, float: Float) = with(scope) {
        val w = size.width
        val h = size.height
        val soft = ink.copy(alpha = 0.10f)
        when (pattern) {
            0 -> {
                drawCircle(soft, w * 0.42f, Offset(w * (0.16f + 0.04f * float), h * 0.2f))
                drawCircle(soft, w * 0.34f, Offset(w * (0.86f - 0.04f * float), h * 0.56f))
            }
            1 -> for (k in 1..6) drawCircle(soft, w * 0.12f * k + float * 8f, Offset(w / 2f, h * 0.3f), style = Stroke(w * 0.025f))
            2 -> for (k in 0 until 18) drawCircle(soft, w * (0.015f + (k % 4) * 0.012f), Offset(w * ((k * 0.37f) % 1f), h * ((k * 0.61f) % 1f) + float * 6f * (1 + k % 3)))
            3 -> rotate(-24f + float * 3f) {
                for (k in -2..7) drawRoundRect(soft, Offset(k * w * 0.2f, -h * 0.3f), Size(w * 0.08f, h * 1.6f), CornerRadius(w * 0.04f))
            }
            else -> for (k in 0 until 7) rotate(k * 26f + float * 9f, Offset(w * ((k * 0.43f) % 1f), h * ((k * 0.29f) % 1f))) {
                drawRoundRect(soft, Offset(w * ((k * 0.43f) % 1f) - w * 0.08f, h * ((k * 0.29f) % 1f) - w * 0.08f), Size(w * 0.16f, w * 0.16f), CornerRadius(w * 0.04f))
            }
        }
    }

    companion object {
        private var last: ReplayCardDress? = null
        fun deal(): ReplayCardDress = ReplayCardDress(Random(System.nanoTime()), last).also { last = it }
    }
}
