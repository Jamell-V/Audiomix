package com.music.bitchord.ui.replay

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

/** How a word or a card comes in; [p] runs 0 to 1. Always a short, soft way in. */
internal fun GraphicsLayerScope.arrive(motion: Int, p: Float) {
    val left = 1f - p
    alpha = p.coerceIn(0f, 1f)
    when (motion) {
        0 -> translationY = left * 22f * density
        1 -> translationY = -left * 18f * density
        2 -> translationX = -left * 24f * density
        3 -> translationX = left * 24f * density
        4 -> { scaleX = 0.94f + 0.06f * p; scaleY = scaleX }
        else -> { scaleX = 1.05f - 0.05f * p; scaleY = scaleX; translationY = left * 10f * density }
    }
}

/**
 * One page giving way to the next; [off] is how far it stands from the middle, -1 to 1. The page
 * only fades, settles and lags a little behind the finger: nothing spins, tips or jumps.
 */
internal fun GraphicsLayerScope.turnPage(turn: Int, off: Float) {
    val away = abs(off)
    alpha = (1f - away * away * 0.7f - away * 0.3f).coerceIn(0f, 1f)
    val lag = when (turn % 3) { 0 -> 0.22f; 1 -> 0.12f; else -> 0.32f }
    val shrink = when (turn % 3) { 0 -> 0.05f; 1 -> 0.10f; else -> 0.02f }
    translationY = off * size.height * lag
    scaleX = 1f - away * shrink
    scaleY = scaleX
}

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

private const val PLACES = 12

/**
 * The ground of page [page]: a deep, quiet colour of its own with one soft thing on it, breathing
 * very slowly. Every page of an opening gets a different design and colour, and the next opening
 * deals them all again. Always dark enough for white words.
 */
@Composable
internal fun StoryGround(mix: StoryMix, page: Int, ms: () -> Float, still: Boolean, alpha: () -> Float) {
    Canvas(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha() }) {
        val w = size.width
        val h = size.height
        val time = if (still) 3f else ms() / 1000f
        // The designs go round in this opening's own order, so neighbours never match.
        val design = (0 until PLACES).shuffled(Random(mix.seed + page / PLACES))[page % PLACES]
        val dice = Random(mix.seed * 31 + page)
        val hue = (mix.hue + page * 47f + dice.nextFloat() * 20f) % 360f
        val glow = Color.hsv(hue, 0.45f, 0.80f)
        val near = Color.hsv((hue + 40f) % 360f, 0.40f, 0.75f)
        val deep = 0.10f + dice.nextFloat() * 0.08f
        drawRect(Brush.verticalGradient(listOf(Color.hsv(hue, 0.50f, deep + 0.04f), Color.hsv((hue + 25f) % 360f, 0.55f, deep * 0.45f))))
        val breathe = sin(time * 0.35f)
        val sway = sin(time * 0.22f + page)
        val side = if (dice.nextBoolean()) 1f else 0f
        val x = w * (0.15f + 0.7f * dice.nextFloat())
        when (design) {
            0 -> pool(glow, x + sway * w * 0.04f, h * 0.18f, w * (0.95f + 0.05f * breathe), 0.26f)
            1 -> {
                pool(glow, w * side, h * 0.10f, w * 0.90f, 0.24f)
                pool(near, w * (1f - side), h * 0.90f, w * (0.90f + 0.05f * breathe), 0.18f)
            }
            2 -> drawRect(
                Brush.linearGradient(
                    listOf(glow.copy(alpha = 0.22f), Color.Transparent, near.copy(alpha = 0.14f)),
                    Offset(w * side + sway * w * 0.2f, 0f), Offset(w * (1f - side), h),
                ),
            )
            3 -> {
                // A great moon coming up from the foot.
                val c = Offset(w * 0.5f, h * 1.22f - breathe * h * 0.008f)
                drawCircle(glow.copy(alpha = 0.16f), w * 1.05f, c)
                drawCircle(glow.copy(alpha = 0.08f), w * 1.25f, c)
            }
            4 -> {
                val c = Offset(w * side, 0f)
                for (k in 1..4) drawCircle(glow.copy(alpha = 0.13f - k * 0.022f), w * (0.28f * k + 0.01f * breathe), c, style = Stroke(w * 0.004f))
                pool(glow, c.x, c.y, w * 0.8f, 0.18f)
            }
            5 -> {
                // Two quiet hills.
                for (k in 0 until 2) {
                    val base = h * (0.78f + k * 0.08f)
                    val path = Path().apply {
                        moveTo(0f, h)
                        lineTo(0f, base + h * 0.03f * sway)
                        cubicTo(w * 0.3f, base - h * 0.07f, w * 0.65f, base + h * 0.06f, w, base - h * 0.03f * sway)
                        lineTo(w, h)
                        close()
                    }
                    drawPath(path, (if (k == 0) glow else near).copy(alpha = 0.12f))
                }
            }
            6 -> {
                pool(glow, x, h * 0.30f, w, 0.18f)
                for (k in 0 until 28) {
                    val glint = 0.10f + 0.18f * (0.5f + 0.5f * sin(time * 0.7f + k))
                    drawCircle(Color.White.copy(alpha = glint), 1.5f + dice.nextFloat() * 2f, Offset(w * dice.nextFloat(), h * dice.nextFloat()))
                }
            }
            7 -> {
                // Two soft panes leaning on the corners.
                rotate(18f + sway * 2f, Offset(w * side, h * 0.08f)) {
                    drawRoundRect(glow.copy(alpha = 0.10f), Offset(w * side - w * 0.4f, -h * 0.10f), Size(w * 0.8f, w * 0.8f), CornerRadius(w * 0.24f))
                }
                rotate(-14f - sway * 2f, Offset(w * (1f - side), h * 0.95f)) {
                    drawRoundRect(near.copy(alpha = 0.09f), Offset(w * (1f - side) - w * 0.45f, h * 0.80f), Size(w * 0.9f, w * 0.9f), CornerRadius(w * 0.28f))
                }
            }
            8 -> {
                // A light from above.
                val path = Path().apply {
                    moveTo(w * 0.38f, 0f); lineTo(w * 0.62f, 0f); lineTo(w * (1.02f + 0.03f * sway), h * 0.82f); lineTo(w * (-0.02f + 0.03f * sway), h * 0.82f); close()
                }
                drawPath(path, Brush.verticalGradient(listOf(glow.copy(alpha = 0.20f), Color.Transparent), 0f, h * 0.82f))
            }
            9 -> drawRect(Brush.verticalGradient(0.55f to Color.Transparent, 1f to glow.copy(alpha = 0.26f + 0.03f * breathe)))
            10 -> {
                // A halo behind the middle of the page.
                val c = Offset(w * 0.5f, h * 0.40f)
                pool(glow, c.x, c.y, w * 0.85f, 0.20f)
                drawCircle(near.copy(alpha = 0.12f), w * (0.48f + 0.012f * breathe), c, style = Stroke(w * 0.006f))
                drawCircle(near.copy(alpha = 0.06f), w * (0.60f + 0.016f * breathe), c, style = Stroke(w * 0.004f))
            }
            else -> {
                val y = h * (0.30f + 0.4f * dice.nextFloat())
                pool(glow, w * (side * 1.2f - 0.1f), y + sway * h * 0.02f, w * 0.85f, 0.24f)
                pool(near, w * (1.1f - side * 1.2f), y + h * 0.28f, w * 0.65f, 0.14f)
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
        for (k in 0 until 10) {
            val x = w * dice.nextFloat() + sin(time * 0.9f + k) * w * 0.025f
            val speed = h * (0.03f + dice.nextFloat() * 0.07f)
            val travelled = (dice.nextFloat() * h + time * speed) % h
            val y = if (kind == 2) h - travelled else travelled
            val r = w * (0.008f + dice.nextFloat() * 0.014f)
            val c = colours[k % 3].copy(alpha = 0.32f * life)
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
