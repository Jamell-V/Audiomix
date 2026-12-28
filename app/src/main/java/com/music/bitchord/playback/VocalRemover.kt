package com.music.bitchord.playback

import com.music.bitchord.playback.audio.AudioBlock
import com.music.bitchord.playback.audio.FloatAudioProcessor
import com.music.bitchord.ui.Customize

/**
 * Sing mode: takes the lead vocal out of the song and leaves the backing.
 * The work is done by [VocalSplitter]; this fits it into the audio chain and
 * fades it in and out, so turning Sing on or off never clicks.
 */
class VocalRemover : FloatAudioProcessor {

    private var channelCount = 0
    private var splitter: VocalSplitter? = null
    private var amount = 0f
    private var primed = 0

    override fun configure(sampleRate: Int, channelCount: Int) {
        this.channelCount = channelCount
        splitter = if (channelCount == 2 && sampleRate > 0) VocalSplitter(sampleRate) else null
        amount = 0f
        primed = 0
    }

    override fun process(block: AudioBlock) {
        val split = splitter ?: return
        if (block.frameCount == 0 || channelCount != 2) return
        val target = if (Customize.karaoke.value == 1) 1f else 0f
        if (target == 0f && amount <= 0.0005f) {
            if (primed != 0) flush()
            return
        }
        val samples = block.samples
        var index = 0
        repeat(block.frameCount) {
            val left = samples[index]
            val right = samples[index + 1]
            split.push(left, right)
            // Until the splitter has a full window it has nothing to say: keep the song as it is.
            if (primed < split.latency) primed++ else {
                amount += (target - amount) * GLIDE
                samples[index] = left + (split.left - left) * amount
                samples[index + 1] = right + (split.right - right) * amount
            }
            index += 2
        }
    }

    override fun flush() {
        splitter?.clear()
        amount = 0f
        primed = 0
    }

    override fun reset() {
        channelCount = 0
        splitter = null
        amount = 0f
        primed = 0
    }

    private companion object {
        /** Per-frame step towards the setting. */
        const val GLIDE = 0.0006f
    }
}
