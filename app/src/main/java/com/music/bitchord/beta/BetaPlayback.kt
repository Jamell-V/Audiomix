package com.music.bitchord.beta

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.toMediaItem

/** The player as Live Radio reaches it. */
object BetaPlayback {
    private var player: Player? = null
    private val main = Handler(Looper.getMainLooper())

    fun attach(context: Context, of: Player) {
        player = of
        of.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                val item = player.currentMediaItem
                // Music has taken over, so the station is no longer taken in.
                if (item != null && !Radio.isRadio(item.mediaId)) RadioTape.stop()
                Radio.follow(
                    item?.mediaId, item?.mediaMetadata?.title?.toString(), item?.mediaMetadata?.artworkUri?.toString(),
                    player.playWhenReady && player.playbackState != Player.STATE_IDLE,
                    player.playbackState == Player.STATE_BUFFERING, player.playerError != null,
                )
            }
        })
        com.music.bitchord.ui.LiveRadio.rewind = ::rewind
        main.post(object : Runnable {
            override fun run() {
                val p = player ?: return
                if (p === of) {
                    keepTime(p)
                    main.postDelayed(this, 500)
                }
            }
        })
    }

    /** Where the listening is against what has been kept, and the song heard there. */
    private fun keepTime(p: Player) {
        val air = com.music.bitchord.ui.LiveRadio
        val tape = RadioTape.now
        val id = p.currentMediaItem?.mediaId
        if (id == null || tape == null || id.substringBefore('#') != tape.url) {
            air.span = 0
            air.behind = 0
            return
        }
        val clock = System.currentTimeMillis()
        // While it reopens the player has no position yet.
        if (p.playbackState != Player.STATE_READY) return
        val behind = ((clock - RadioTape.hearing(p.currentPosition)) / 1000).toInt().coerceAtLeast(0)
        air.span = ((clock - tape.timeAt(tape.first)) / 1000).toInt()
        air.behind = if (behind < 12) 0 else minOf(behind, air.span)
        air.heard(id, RadioTape.titleHeard(p.currentPosition))
    }

    /** Goes to a place in what is kept, by opening the station again from there. */
    private fun rewind(fraction: Float) {
        main.post {
            val p = player ?: return@post
            val id = p.currentMediaItem?.mediaId ?: return@post
            if (RadioTape.now?.url != id.substringBefore('#')) return@post
            RadioTape.wind(fraction)
            p.stop()
            p.seekTo(p.currentMediaItemIndex, 0L)
            p.prepare()
            p.play()
        }
    }

    /** Adds stations around [first] once it is the one playing. */
    fun queueAround(first: String, before: List<Song>, after: List<Song>) {
        var tries = 0
        main.post(object : Runnable {
            override fun run() {
                val p = player ?: return
                if (p.currentMediaItem?.mediaId == first) {
                    p.addMediaItems(after.map { it.toMediaItem() })
                    p.addMediaItems(0, before.map { it.toMediaItem() })
                } else if (++tries < 40) main.postDelayed(this, 250)
            }
        })
    }

    /** The next station in the queue, or the one before. */
    fun skip(forward: Boolean) {
        main.post { player?.let { if (forward) it.seekToNextMediaItem() else it.seekToPreviousMediaItem(); it.prepare(); it.play() } }
    }

    fun toggleRadio() {
        main.post {
            val p = player ?: return@post
            if (p.playWhenReady && p.playerError == null) p.pause() else { p.prepare(); p.play() }
        }
    }

    fun stopRadio() {
        main.post { player?.let { if (Radio.isRadio(it.currentMediaItem?.mediaId)) { it.stop(); it.clearMediaItems() }; RadioTape.stop() } }
    }

    fun detach() {
        player = null
    }
}
