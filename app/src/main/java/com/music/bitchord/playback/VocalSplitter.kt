package com.music.bitchord.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Removes a centred voice one slice of pitch at a time.
 *
 * The old way cancelled the whole middle of the stereo picture, which took the
 * snare, the hats and much of the band with it. This looks at each frequency of
 * each short window separately and only turns down what behaves like a singer:
 *
 *  - placed in the middle (the same in both ears), so instruments to the sides stay;
 *  - inside the range a voice lives in, so bass, kick and air stay;
 *  - holding a note rather than striking, so drum hits stay.
 *
 * What is taken is the same from both sides, so the stereo width is unchanged.
 * Output is [latency] frames behind the input.
 */
class VocalSplitter(private val sampleRate: Int) {

    private val size = if (sampleRate > 64_000) 8192 else 4096
    private val hop = size / 4
    private val half = size / 2
    val latency = size

    private val window = FloatArray(size) { (0.5 - 0.5 * cos(2.0 * PI * it / size)).toFloat() }
    private val cosines = FloatArray(half) { cos(-2.0 * PI * it / size).toFloat() }
    private val sines = FloatArray(half) { sin(-2.0 * PI * it / size).toFloat() }

    private val inLeft = FloatArray(size)
    private val inRight = FloatArray(size)
    private val outLeft = FloatArray(size)
    private val outRight = FloatArray(size)
    private val lr = FloatArray(size)
    private val li = FloatArray(size)
    private val rr = FloatArray(size)
    private val ri = FloatArray(size)

    private val magnitude = FloatArray(half + 1)
    private val steady = FloatArray(half + 1)
    private val mask = FloatArray(half + 1)
    private val smooth = FloatArray(half + 1)
    private val sort = FloatArray(SPREAD * 2 + 1)

    private var at = 0
    private var filled = 0

    var left = 0f
        private set
    var right = 0f
        private set

    /** Takes one frame in and puts the frame from [latency] frames ago, without the voice, in [left] and [right]. */
    fun push(l: Float, r: Float) {
        left = outLeft[at]
        right = outRight[at]
        outLeft[at] = 0f
        outRight[at] = 0f
        inLeft[at] = l
        inRight[at] = r
        at = (at + 1) % size
        if (++filled == hop) {
            filled = 0
            slice()
        }
    }

    fun clear() {
        inLeft.fill(0f); inRight.fill(0f); outLeft.fill(0f); outRight.fill(0f)
        steady.fill(0f); mask.fill(0f)
        at = 0; filled = 0; left = 0f; right = 0f
    }

    private fun slice() {
        for (i in 0 until size) {
            val from = (at + i) % size
            lr[i] = inLeft[from] * window[i]; li[i] = 0f
            rr[i] = inRight[from] * window[i]; ri[i] = 0f
        }
        fft(lr, li)
        fft(rr, ri)
        val perBin = sampleRate.toFloat() / size

        for (k in 0..half) {
            val mr = (lr[k] + rr[k]) * 0.5f
            val mi = (li[k] + ri[k]) * 0.5f
            magnitude[k] = kotlin.math.sqrt(mr * mr + mi * mi)
        }

        for (k in 0..half) {
            val hz = k * perBin
            val range = ramp(hz, 110f, 200f) * (1f - ramp(hz, 9_000f, 13_000f))
            // The middle of the stereo picture: 1 when both ears hear the same thing.
            val pl = lr[k] * lr[k] + li[k] * li[k]
            val pr = rr[k] * rr[k] + ri[k] * ri[k]
            val cross = lr[k] * rr[k] + li[k] * ri[k]
            val alike = if (pl + pr > 1e-12f) (2f * cross / (pl + pr)).coerceIn(0f, 1f) else 0f
            val centred = ramp(alike, 0.45f, 0.9f)
            // A held note stands as a narrow peak that lasts; a drum hit is broad and sudden.
            val lasting = steady[k]
            val broad = middleOfNeighbours(k)
            val tonal = lasting * lasting / (lasting * lasting + broad * broad + 1e-12f)
            val sudden = ramp(magnitude[k] / (lasting + 1e-6f), 2.5f, 6f)
            val voice = ramp(tonal, 0.15f, 0.6f) * (1f - 0.8f * sudden)
            val wanted = range * centred * (0.25f + 0.75f * voice)
            // Quick to take the voice, slower to let go, so it never flutters.
            mask[k] += (wanted - mask[k]) * if (wanted > mask[k]) 0.8f else 0.45f
        }
        for (k in 0..half) steady[k] += (magnitude[k] - steady[k]) * 0.3f
        for (k in 0..half) {
            smooth[k] = (mask[max(0, k - 1)] + 2f * mask[k] + mask[min(half, k + 1)]) * 0.25f
        }

        for (k in 0..half) {
            val gain = smooth[k] * DEPTH
            val vr = (lr[k] + rr[k]) * 0.5f * gain
            val vi = (li[k] + ri[k]) * 0.5f * gain
            lr[k] -= vr; li[k] -= vi; rr[k] -= vr; ri[k] -= vi
            if (k in 1 until half) {
                val m = size - k
                lr[m] = lr[k]; li[m] = -li[k]; rr[m] = rr[k]; ri[m] = -ri[k]
            }
        }
        inverse(lr, li)
        inverse(rr, ri)
        // Hann in and Hann out at quarter hops add up to 1.5.
        for (i in 0 until size) {
            val to = (at + i) % size
            outLeft[to] += lr[i] * window[i] / 1.5f
            outRight[to] += rr[i] * window[i] / 1.5f
        }
    }

    /** The middle value of the loudness around bin [k]: what is there without the peaks. */
    private fun middleOfNeighbours(k: Int): Float {
        var n = 0
        var j = k - SPREAD * 3
        while (j <= k + SPREAD * 3) {
            val value = magnitude[j.coerceIn(0, half)]
            var p = n
            while (p > 0 && sort[p - 1] > value) { sort[p] = sort[p - 1]; p-- }
            sort[p] = value
            n++
            j += 3
        }
        return sort[n / 2]
    }

    private fun ramp(x: Float, from: Float, to: Float): Float = ((x - from) / (to - from)).coerceIn(0f, 1f)

    private fun inverse(re: FloatArray, im: FloatArray) {
        for (i in 0 until size) im[i] = -im[i]
        fft(re, im)
        for (i in 0 until size) re[i] /= size.toFloat()
    }

    private fun fft(re: FloatArray, im: FloatArray) {
        var j = 0
        for (i in 1 until size) {
            var bit = size shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var len = 2
        while (len <= size) {
            val step = size / len
            var i = 0
            while (i < size) {
                for (k in 0 until len / 2) {
                    val wr = cosines[k * step]
                    val wi = sines[k * step]
                    val a = i + k
                    val b = a + len / 2
                    val tr = re[b] * wr - im[b] * wi
                    val ti = re[b] * wi + im[b] * wr
                    re[b] = re[a] - tr; im[b] = im[a] - ti
                    re[a] += tr; im[a] += ti
                }
                i += len
            }
            len = len shl 1
        }
    }

    private companion object {
        const val SPREAD = 8

        /** A hair under full removal, so a faint guide voice stays. */
        const val DEPTH = 0.97f
    }
}
