package com.music.bitchord.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import java.io.FilterOutputStream
import java.io.OutputStream

/**
 * Audiomix: the song being heard has the connection to itself. Everything saved
 * ahead waits until that song is well in hand, so it never has to stop and load
 * because something else was downloading beside it.
 */
object NetworkTurn {
    /** How far ahead of the listener the playing song must be before others may download. */
    private const val AHEAD_MS = 120_000L

    @Volatile var songFirst = false
        private set

    /** The song being heard. */
    @Volatile var playingId: String? = null
        private set

    fun update(player: Player?) {
        val item = player?.currentMediaItem
        playingId = item?.mediaId
        songFirst = player != null && item != null && player.playWhenReady &&
            (player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY) &&
            run {
                val left = if (player.duration == C.TIME_UNSET) Long.MAX_VALUE else player.duration - player.currentPosition
                val inHand = player.bufferedPosition - player.currentPosition
                inHand < minOf(AHEAD_MS, left - 3_000L)
            }
    }

    fun over() {
        songFirst = false
        playingId = null
    }

    /** Returns once the playing song no longer needs the connection. */
    suspend fun wait() {
        while (songFirst) delay(500)
    }

    /** [sink], holding back whatever is being downloaded into it while the playing song needs the connection. */
    fun behind(sink: OutputStream): OutputStream = object : FilterOutputStream(sink) {
        override fun write(b: ByteArray, off: Int, len: Int) {
            block()
            out.write(b, off, len)
        }
    }

    /** As [wait], for a download's own thread. */
    fun block() {
        while (songFirst) Thread.sleep(500)
    }
}
