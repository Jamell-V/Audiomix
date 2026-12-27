package com.music.bitchord.ui.replay

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val TAU = (2.0 * PI).toFloat()

/**
 * Audiomix: what one opening of the Replay story looks, moves and reads like. Every open deals a
 * new one: colours from anywhere on the wheel, a moving ground, a page turn, a way for words to
 * arrive, a cover shape and card corners, the main ones never the same as the time before.
 */
internal class StoryMix private constructor(val seed: Long, before: StoryMix?) {
    private val random = Random(seed)
    val hue: Float
    val accent: Color
    val second: Color
    val ground: Int
    val turn: Int
    val motion: Int
    val cover: Int
    val list: Int
    val corner: Int
    val face: Int

    init {
        var h = random.nextFloat() * 360f
        // Well away from last time's colour.
        if (before != null && abs(((h - before.hue + 540f) % 360f) - 180f) < 70f) h = (h + 140f) % 360f
        hue = h
        accent = Color.hsv(h, 0.42f + random.nextFloat() * 0.24f, 0.48f + random.nextFloat() * 0.16f)
        val gap = listOf(35f, -40f, 90f, -90f, 150f, 180f)[random.nextInt(6)]
        second = Color.hsv((h + gap + 360f) % 360f, 0.38f + random.nextFloat() * 0.24f, 0.55f + random.nextFloat() * 0.2f)
        ground = fresh(GROUNDS, before?.ground)
        turn = fresh(TURNS, before?.turn)
        motion = fresh(MOTIONS, before?.motion)
        cover = fresh(COVERS, before?.cover)
        list = fresh(LISTS, before?.list)
        corner = listOf(14, 22, 28, 36, 44)[random.nextInt(5)]
        face = random.nextInt(3)
    }

    private fun fresh(n: Int, before: Int?): Int {
        val v = random.nextInt(n)
        return if (v == before) (v + 1 + random.nextInt(n - 1)) % n else v
    }

    companion object {
        const val GROUNDS = 8
        const val TURNS = 6
        const val MOTIONS = 6
        const val COVERS = 6
        const val LISTS = 4

        var current: StoryMix = StoryMix(1L, null)
            private set
        private var dealt = false

        fun deal(): StoryMix {
            current = StoryMix(System.nanoTime() xor (System.currentTimeMillis() shl 17), current.takeIf { dealt })
            dealt = true
            return current
        }
    }
}

/** How a word or a card comes in; [p] runs 0 to 1. */
internal fun GraphicsLayerScope.arrive(motion: Int, p: Float) {
    val left = 1f - p
    alpha = p.coerceIn(0f, 1f)
    when (motion) {
        0 -> translationY = left * 36f * density
        1 -> translationY = -left * 36f * density
        2 -> translationX = -left * 90f * density
        3 -> translationX = left * 90f * density
        4 -> { scaleX = 0.7f + 0.3f * p; scaleY = scaleX }
        else -> { scaleX = 1f + 0.35f * left; scaleY = scaleX; rotationZ = -left * 4f }
    }
}

/** One page giving way to the next; [off] is how far it stands from the middle, -1 to 1. */
internal fun GraphicsLayerScope.turnPage(turn: Int, off: Float) {
    val away = abs(off)
    alpha = 1f - away * 0.9f
    when (turn) {
        0 -> { scaleX = 1f - away * 0.14f; scaleY = scaleX; translationY = off * size.height * 0.22f }
        1 -> { rotationX = -off * 55f; cameraDistance = 14f * density }
        2 -> { translationY = off * size.height * 0.75f; alpha = 1f - away }
        3 -> { translationY = off * size.height; scaleX = 1f + off * 0.35f; scaleY = scaleX; alpha = 1f - away }
        4 -> { rotationZ = off * 16f; translationX = off * size.width * 0.35f; scaleX = 1f - away * 0.2f; scaleY = scaleX }
        else -> { translationX = -off * size.width * 0.8f; translationY = off * size.height * 0.55f }
    }
}

private val Anchors = listOf(
    listOf(Offset(0.10f, 0.06f), Offset(0.95f, 0.30f), Offset(0.05f, 0.80f), Offset(0.85f, 0.98f)),
    listOf(Offset(0.85f, 0.10f), Offset(0.10f, 0.45f), Offset(0.90f, 0.72f), Offset(0.20f, 0.96f)),
    listOf(Offset(0.50f, -0.02f), Offset(0.98f, 0.62f), Offset(0.02f, 0.62f), Offset(0.50f, 1.02f)),
    listOf(Offset(0.05f, 0.28f), Offset(0.80f, 0.04f), Offset(0.30f, 1.00f), Offset(0.96f, 0.70f)),
)

/** A round shape whose edge slowly swells and sinks. */
internal fun swell(cx: Float, cy: Float, r: Float, phase: Float): Path {
    val n = 8
    val points = List(n) { i ->
        val a = i * TAU / n
        val rr = r * (1f + 0.12f * sin(phase * 0.8f + i * 2.1f) + 0.06f * sin(phase * 1.3f + i * 3.7f))
        Offset(cx + rr * cos(a), cy + rr * sin(a))
    }
    fun mid(a: Offset, b: Offset) = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
    return Path().apply {
        val start = mid(points[n - 1], points[0])
        moveTo(start.x, start.y)
        for (i in 0 until n) {
            val next = mid(points[i], points[(i + 1) % n])
            quadraticTo(points[i].x, points[i].y, next.x, next.y)
        }
        close()
    }
}

private fun DrawScope.pool(c: Color, x: Float, y: Float, r: Float, a: Float) {
    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = a), c.copy(alpha = 0f)), Offset(x, y), r), r, Offset(x, y))
}

/** The moving ground behind every page; [position] is where the pager stands, so it flows with the swipe. */
@Composable
internal fun StoryGround(mix: StoryMix, position: () -> Float, ms: () -> Float, still: Boolean) {
    val a = mix.accent
    val b = mix.second
    val shades = listOf(lerp(a, Color.White, 0.10f), lerp(b, Color.White, 0.15f), a, lerp(b, Color.Black, 0.2f))
    val top = lerp(a, Color.Black, 0.78f)
    val bottom = lerp(b, Color.Black, 0.88f)
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val time = if (still) 3f else ms() / 1000f
        val at = position().coerceAtLeast(0f)
        val step = at.toInt()
        val f = FastOutSlowInEasing.transform((at - step).coerceIn(0f, 1f))
        val shift = mix.seed.mod(4)
        fun anchor(k: Int): Offset {
            val from = Anchors[(step + shift) % 4][k]
            val to = Anchors[(step + 1 + shift) % 4][k]
            return Offset(from.x + (to.x - from.x) * f, from.y + (to.y - from.y) * f)
        }
        drawRect(Brush.verticalGradient(listOf(top, bottom)))
        // The same scatter on every frame of this opening.
        val dice = Random(mix.seed)
        when (mix.ground) {
            0 -> shades.forEachIndexed { k, c ->
                val o = anchor(k)
                val cx = w * (o.x + 0.08f * sin(time * 0.4f + k * 1.7f))
                val cy = h * (o.y + 0.04f * sin(time * 0.31f + k * 2.3f))
                val r = w * (0.50f + 0.06f * sin(time * 0.55f + k))
                drawPath(
                    swell(cx, cy, r, time + k * 3f + at * 2f),
                    Brush.radialGradient(0f to c.copy(alpha = 0.55f), 0.7f to c.copy(alpha = 0.28f), 1f to c.copy(alpha = 0.04f), center = Offset(cx, cy), radius = r * 1.2f),
                )
            }
            1 -> {
                // Waves rolling up from the foot.
                pool(shades[1], w * anchor(0).x, h * 0.12f, w * 0.9f, 0.3f)
                for (k in 0 until 5) {
                    val base = h * (0.56f + k * 0.09f)
                    val path = Path().apply {
                        moveTo(0f, h)
                        lineTo(0f, base)
                        var x = 0f
                        while (x <= w + 24f) {
                            lineTo(x, base + sin(x / w * TAU * (1f + k * 0.25f) + time * (0.5f + k * 0.12f) + at * 1.6f + k) * h * 0.028f)
                            x += 24f
                        }
                        lineTo(w, h)
                        close()
                    }
                    drawPath(path, shades[k % 4].copy(alpha = 0.22f))
                }
            }
            2 -> {
                // Rings spreading from a point that travels with the pages.
                val o = anchor(1)
                val gap = w * 0.13f
                val grow = (time * gap * 0.35f) % gap
                for (k in 0 until 14) {
                    drawCircle(shades[k % 4].copy(alpha = (0.30f - k * 0.02f).coerceAtLeast(0f)), k * gap + grow, Offset(w * o.x, h * o.y), style = Stroke(gap * 0.45f))
                }
                pool(shades[1], w * anchor(2).x, h * anchor(2).y, w, 0.3f)
            }
            3 -> {
                // Bubbles drifting upwards.
                pool(shades[2], w * anchor(0).x, h * anchor(0).y, w, 0.35f)
                for (k in 0 until 22) {
                    val r = w * (0.03f + dice.nextFloat() * 0.13f)
                    val x = w * dice.nextFloat() + sin(time * 0.6f + k) * w * 0.03f
                    val y = h * 1.2f - ((dice.nextFloat() * h * 1.4f + time * (18f + dice.nextFloat() * 40f) + at * h * 0.18f) % (h * 1.4f))
                    drawCircle(shades[k % 4].copy(alpha = 0.18f), r, Offset(x, y))
                    drawCircle(Color.White.copy(alpha = 0.10f), r, Offset(x, y), style = Stroke(2f))
                }
            }
            4 -> for (k in 0 until 5) {
                // Aurora ribbons swaying from the top.
                val x0 = w * (k * 0.22f - 0.05f)
                val path = Path().apply {
                    moveTo(x0, -h * 0.05f)
                    cubicTo(
                        x0 + w * 0.35f * sin(time * 0.35f + k + at), h * 0.3f,
                        x0 - w * 0.35f * sin(time * 0.28f + k * 2f + at), h * 0.65f,
                        x0 + w * 0.2f * sin(time * 0.4f + k * 3f), h * 1.05f,
                    )
                }
                for (layer in 3 downTo 1) drawPath(path, shades[k % 4].copy(alpha = 0.09f), style = Stroke(w * 0.07f * layer))
            }
            5 -> {
                // A night of slow stars.
                pool(shades[0], w * anchor(0).x, h * anchor(0).y, w * 0.9f, 0.38f)
                pool(shades[1], w * anchor(3).x, h * anchor(3).y, w * 0.9f, 0.32f)
                for (k in 0 until 80) {
                    val x = w * dice.nextFloat()
                    val y = (h * dice.nextFloat() + time * 5f + at * 90f * (1 + k % 3)) % h
                    val glint = 0.35f + 0.55f * (0.5f + 0.5f * sin(time * 1.4f + k))
                    drawCircle(Color.White.copy(alpha = glint * 0.6f), 1.2f + dice.nextFloat() * 3f, Offset(x, y))
                }
            }
            6 -> {
                // Soft beams turning from a corner.
                val o = anchor(2)
                val centre = Offset(w * o.x, h * o.y)
                rotate(time * 4f + at * 24f, centre) {
                    for (k in 0 until 14) {
                        val angle = k * TAU / 14f
                        val path = Path().apply {
                            moveTo(centre.x, centre.y)
                            lineTo(centre.x + cos(angle) * h * 1.6f, centre.y + sin(angle) * h * 1.6f)
                            lineTo(centre.x + cos(angle + 0.2f) * h * 1.6f, centre.y + sin(angle + 0.2f) * h * 1.6f)
                            close()
                        }
                        drawPath(path, shades[k % 2].copy(alpha = 0.12f))
                    }
                }
                pool(shades[2], centre.x, centre.y, w * 0.8f, 0.5f)
            }
            else -> {
                // Big soft tiles leaning and shifting.
                val cell = w * 0.42f
                for (k in 0 until 12) {
                    val x = (k % 3) * cell * 0.95f - cell * 0.2f
                    val y = (k / 3) * h * 0.27f - h * 0.03f + sin(time * 0.5f + k) * h * 0.012f
                    rotate(sin(time * 0.3f + k + at) * 14f, Offset(x + cell / 2, y + cell / 2)) {
                        drawRoundRect(shades[(k + step) % 4].copy(alpha = 0.16f), Offset(x, y), Size(cell, cell), CornerRadius(cell * 0.3f))
                    }
                }
            }
        }
    }
}

/** What drifts over a page: 0 nothing, 1 confetti, 2 hearts, 3 sparkles, 4 notes, 5 snowfall. */
@Composable
internal fun StorySprinkle(kind: Int, seed: Long, t: Float) {
    if (kind == 0) return
    val mix = StoryMix.current
    val colours = listOf(lerp(mix.accent, Color.White, 0.55f), lerp(mix.second, Color.White, 0.45f), Color.White)
    Canvas(Modifier.fillMaxSize().graphicsLayer { clip = false }) {
        val dice = Random(seed)
        val w = size.width
        val h = size.height
        val finished = t > 60_000f
        val time = if (finished) 4f else t / 1000f
        val life = if (finished) 0.5f else (time / 0.8f).coerceIn(0f, 1f)
        for (k in 0 until 24) {
            val x = w * dice.nextFloat() + sin(time * 0.9f + k) * w * 0.025f
            val speed = h * (0.03f + dice.nextFloat() * 0.07f)
            val travelled = (dice.nextFloat() * h + time * speed) % h
            val y = if (kind == 2) h - travelled else travelled
            val r = w * (0.008f + dice.nextFloat() * 0.014f)
            val c = colours[k % 3].copy(alpha = 0.5f * life)
            when (kind) {
                1 -> rotate(time * 40f + k * 31f, Offset(x, y)) { drawRoundRect(c, Offset(x - r, y - r * 0.5f), Size(r * 2.2f, r), CornerRadius(r * 0.4f)) }
                2 -> {
                    val s = r * 2.2f
                    val path = Path().apply {
                        moveTo(x, y + s * 0.7f)
                        cubicTo(x - s * 1.3f, y - s * 0.1f, x - s * 0.5f, y - s, x, y - s * 0.35f)
                        cubicTo(x + s * 0.5f, y - s, x + s * 1.3f, y - s * 0.1f, x, y + s * 0.7f)
                    }
                    drawPath(path, c)
                }
                3 -> {
                    val s = r * (1.4f + sin(time * 2.2f + k))
                    drawLine(c, Offset(x - s, y), Offset(x + s, y), 3f)
                    drawLine(c, Offset(x, y - s), Offset(x, y + s), 3f)
                }
                4 -> {
                    drawCircle(c, r, Offset(x, y))
                    drawLine(c, Offset(x + r * 0.85f, y), Offset(x + r * 0.85f, y - r * 3.4f), r * 0.35f)
                    drawLine(c, Offset(x + r * 0.85f, y - r * 3.4f), Offset(x + r * 2.2f, y - r * 2.6f), r * 0.45f)
                }
                else -> drawCircle(c, r * 0.6f, Offset(x, y))
            }
        }
    }
}
