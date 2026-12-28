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
                Radio.follow(
                    item?.mediaId, item?.mediaMetadata?.title?.toString(), item?.mediaMetadata?.artworkUri?.toString(),
                    player.playWhenReady && player.playbackState != Player.STATE_IDLE,
                    player.playbackState == Player.STATE_BUFFERING, player.playerError != null,
                )
            }
        })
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
        main.post { player?.let { if (Radio.isRadio(it.currentMediaItem?.mediaId)) { it.stop(); it.clearMediaItems() } } }
    }

    fun detach() {
        player = null
    }
}
