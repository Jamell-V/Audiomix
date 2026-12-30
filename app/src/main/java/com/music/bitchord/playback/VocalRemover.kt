package com.music.bitchord.playback

import com.music.bitchord.playback.audio.AudioBlock
import com.music.bitchord.playback.audio.FloatAudioProcessor
import com.music.bitchord.ui.Customize
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Sing mode: turns the lead vocal down and leaves the backing as it was.
 *
 * The song is looked at pitch by pitch, about ninety times a second. A lead vocal
 * sounds the same in both speakers, so only the pitches that do are turned down,
 * and only in the range a voice lives in. Anything panned to a side, the bass and
 * the kick below the voice, and the air above it are left exactly as recorded.
 * A sudden hit (a snare, a clap) is spared, since voices rise more gently.
 * The level comes from the Sing setting. Mono songs pass through untouched.
 *
 * Max is for no voice at all: it takes anything even loosely central, hits included,
 * and also turns down the sides where a voice's echo and doubles sit. It costs some
 * of the instruments that share those pitches.
 */
class VocalRemover : FloatAudioProcessor {

    private var channelCount = 0

    /** How much is taken out right now; glides to the setting so nothing clicks. */
    private var amount = 0f

    /** Whether the frame is being filled; it is cleared only when starting from off. */
    private var running = false

    private val inLeft = FloatArray(SIZE)
    private val inRight = FloatArray(SIZE)
    private val outLeft = FloatArray(SIZE)
    private val outRight = FloatArray(SIZE)
    private val re = FloatArray(SIZE)
    private val im = FloatArray(SIZE)
    private val reach = FloatArray(SIZE / 2 + 1)
    private val before = FloatArray(SIZE / 2 + 1)
    private val mask = FloatArray(SIZE / 2 + 1)
    /** How much each pitch belongs to the heart of a voice, for Max. */
    private val core = FloatArray(SIZE / 2 + 1)
    private var at = 0
    private var filled = 0
    private var strength = 0f

    private val window = FloatArray(SIZE) { sqrt(0.5 - 0.5 * cos(2.0 * PI * it / SIZE)).toFloat() }
    private val cosines = FloatArray(SIZE / 2) { cos(2.0 * PI * it / SIZE).toFloat() }
    private val sines = FloatArray(SIZE / 2) { sin(2.0 * PI * it / SIZE).toFloat() }

    override fun configure(sampleRate: Int, channelCount: Int) {
        this.channelCount = channelCount
        val step = sampleRate.toFloat() / SIZE
        for (k in reach.indices) {
            val hz = k * step
            reach[k] = when {
                hz < 140f -> 0f
                hz < 260f -> (hz - 140f) / 120f
                hz < 8_000f -> 1f
                hz < 13_000f -> 1f - (hz - 8_000f) / 5_000f
                else -> 0f
            }
        }
        for (k in core.indices) {
            val hz = k * step
            core[k] = when {
                hz < 200f -> 0f
                hz < 350f -> (hz - 200f) / 150f
                hz < 3_500f -> 1f
                hz < 6_000f -> 1f - (hz - 3_500f) / 2_500f
                else -> 0f
            }
        }
        amount = 0f
        clear()
    }

    override fun process(block: AudioBlock) {
        if (block.frameCount == 0 || channelCount != 2) return
        val target = STRENGTHS[Customize.karaoke.value.coerceIn(0, STRENGTHS.lastIndex)]
        if (target == 0f && amount <= 0.0005f) {
            amount = 0f
            running = false
            return
        }
        // Once only: audio arrives in chunks shorter than a frame, so clearing on every
        // chunk until the fade began would mean it never began.
        if (!running) {
            clear()
            running = true
        }
        val samples = block.samples
        var index = 0
        repeat(block.frameCount) {
            val left = samples[index]
            val right = samples[index + 1]
            val wasLeft = outLeft[at]
            val wasRight = outRight[at]
            outLeft[at] = 0f
            outRight[at] = 0f
            inLeft[at] = left
            inRight[at] = right
            at = (at + 1) and MASK
            if (filled < SIZE) filled++
            if (at % HOP == 0) turn()
            // The worked-on song runs one frame behind; fade over to it once it is there.
            if (filled >= SIZE) amount += ((if (target == 0f) 0f else 1f) - amount) * GLIDE
            strength += (target - strength) * GLIDE
            samples[index] = left + (wasLeft - left) * amount
            samples[index + 1] = right + (wasRight - right) * amount
            index += 2
        }
    }

    /** Works on the newest [SIZE] samples and adds the result to what goes out next. */
    private fun turn() {
        // Left in the real half, right in the imaginary: one transform does both.
        for (i in 0 until SIZE) {
            val from = (at + i) and MASK
            re[i] = inLeft[from] * window[i]
            im[i] = inRight[from] * window[i]
        }
        transform(false)
        var rise = 0f
        var all = 0f
        for (k in 0..SIZE / 2) {
            val j = (SIZE - k) and MASK
            val lr = (re[k] + re[j]) * 0.5f
            val li = (im[k] - im[j]) * 0.5f
            val rr = (im[k] + im[j]) * 0.5f
            val ri = (re[j] - re[k]) * 0.5f
            val power = lr * lr + li * li + rr * rr + ri * ri
            val alike = if (power > 1e-12f) (2f * (lr * rr + li * ri) / power).coerceIn(0f, 1f) else 0f
            // The higher levels also take what is only nearly in the middle, such as a
            // voice with a little echo on it.
            val sharp = alike * alike
            val full = strength >= 0.97f
            val middle = when {
                full -> ((alike - 0.15f) / 0.35f).coerceIn(0f, 1f)
                strength >= 0.8f -> sharp * alike
                else -> sharp * sharp
            }
            mask[k] = middle * reach[k]
            val loud = sqrt(power)
            if (reach[k] > 0f) {
                if (loud > before[k]) rise += loud - before[k]
                all += loud
            }
            before[k] = loud
        }
        val full = strength >= 0.97f
        val spare = if (!full && all > 0f && rise / all > HIT) 0.35f else 1f
        for (k in 0..SIZE / 2) {
            val j = (SIZE - k) and MASK
            val take = (mask[k] * strength * spare).coerceIn(0f, 1f)
            // At Max, what is left in a voice's main range is turned down too, sides and all.
            val keep = if (full) 1f - SIDE_CUT * core[k] else 1f
            if (take <= 0f && keep >= 1f) continue
            val lr = (re[k] + re[j]) * 0.5f
            val li = (im[k] - im[j]) * 0.5f
            val rr = (im[k] + im[j]) * 0.5f
            val ri = (re[j] - re[k]) * 0.5f
            val cr = (lr + rr) * 0.5f * take
            val ci = (li + ri) * 0.5f * take
            val nlr = (lr - cr) * keep
            val nli = (li - ci) * keep
            val nrr = (rr - cr) * keep
            val nri = (ri - ci) * keep
            re[k] = nlr - nri
            im[k] = nli + nrr
            if (j != k) {
                re[j] = nlr + nri
                im[j] = nrr - nli
            }
        }
        transform(true)
        // Windowed twice, four frames overlapping, adds up to two.
        for (i in 0 until SIZE) {
            val to = (at + i) and MASK
            outLeft[to] += re[i] * window[i] * 0.5f
            outRight[to] += im[i] * window[i] * 0.5f
        }
    }

    private fun transform(back: Boolean) {
        var j = 0
        for (i in 1 until SIZE) {
            var bit = SIZE shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                re[i] = re[j].also { re[j] = re[i] }
                im[i] = im[j].also { im[j] = im[i] }
            }
        }
        var length = 2
        while (length <= SIZE) {
            val half = length / 2
            val stride = SIZE / length
            var start = 0
            while (start < SIZE) {
                for (k in 0 until half) {
                    val c = cosines[k * stride]
                    val s = if (back) sines[k * stride] else -sines[k * stride]
                    val a = start + k
                    val b = a + half
                    val xr = re[b] * c - im[b] * s
                    val xi = re[b] * s + im[b] * c
                    re[b] = re[a] - xr
                    im[b] = im[a] - xi
                    re[a] += xr
                    im[a] += xi
                }
                start += length
            }
            length *= 2
        }
        if (back) {
            for (i in 0 until SIZE) {
                re[i] /= SIZE
                im[i] /= SIZE
            }
        }
    }

    private fun clear() {
        inLeft.fill(0f)
        inRight.fill(0f)
        outLeft.fill(0f)
        outRight.fill(0f)
        before.fill(0f)
        at = 0
        filled = 0
        strength = 0f
    }

    override fun flush() {
        running = false
        amount = 0f
        clear()
    }

    override fun reset() {
        channelCount = 0
        flush()
    }

    private companion object {
        /** Off, Low, Medium, High, Max. */
        val STRENGTHS = floatArrayOf(0f, 0.5f, 0.72f, 0.9f, 1f)

        /** How far Max turns down what is off centre where a voice is strongest. */
        const val SIDE_CUT = 0.75f

        /** Per-frame step towards the setting: about 20 ms to settle. */
        const val GLIDE = 0.004f

        /** How much of the sound must be newly arrived to count as a hit. */
        const val HIT = 0.45f

        const val SIZE = 2048
        const val MASK = SIZE - 1
        const val HOP = SIZE / 4
    }
}
