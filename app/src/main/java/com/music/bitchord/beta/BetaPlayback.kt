package com.music.bitchord.beta

import android.content.Context
import com.music.bitchord.playback.toMediaItem
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.podcasts.PodcastNav
import kotlin.math.sqrt

/**
 * Audiomix Beta: the player as the new features reach it, and the two motion
 * gestures. The sensor is only listened to while music plays with a gesture on,
 * or while waiting for a phone laid face down to be picked up again.
 */
object BetaPlayback : SensorEventListener {
    private var player: Player? = null
    private var manager: SensorManager? = null
    private val main = Handler(Looper.getMainLooper())
    private var listening = false
    private var shakes = 0
    private var firstShake = 0L
    private var lastSkip = 0L
    private var downSince = 0L
    private var pausedByFlip = false
    private var wasUp = false

    private val tick = object : Runnable {
        override fun run() {
            refresh()
            main.postDelayed(this, 1_500)
        }
    }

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
        manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        main.removeCallbacks(tick)
        main.post(tick)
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
        main.removeCallbacks(tick)
        stop()
        player = null
    }

    fun position(): Long = player?.currentPosition ?: 0L

    /** Plays [song] and, once it is the one playing, goes to [at]. */
    fun playFrom(song: Song, at: Long) {
        PodcastNav.start(listOf(song), 0)
        var tries = 0
        main.postDelayed(object : Runnable {
            override fun run() {
                val p = player ?: return
                if (p.currentMediaItem?.mediaId == song.videoId && p.playbackState == Player.STATE_READY) p.seekTo(at)
                else if (++tries < 60) main.postDelayed(this, 250)
            }
        }, 250)
    }

    private fun refresh() {
        val p = player ?: return
        val wanted = (BetaStore.shake && p.isPlaying) || (BetaStore.flip && (p.isPlaying || pausedByFlip))
        if (wanted && !listening) {
            val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            listening = manager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME, main) == true
        } else if (!wanted) {
            stop()
        }
    }

    private fun stop() {
        if (listening) manager?.unregisterListener(this)
        listening = false
        downSince = 0L
        wasUp = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        val p = player ?: return
        val (x, y, z) = event.values
        val now = SystemClock.elapsedRealtime()
        if (BetaStore.shake && p.isPlaying) {
            // Two hard jolts close together: one bump in a pocket is not a shake.
            val force = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
            if (force > 2.4f && now - lastSkip > 1_500) {
                if (now - firstShake > 700) { firstShake = now; shakes = 1 }
                else if (now - firstShake > 120 && ++shakes >= 3) {
                    shakes = 0
                    lastSkip = now
                    p.seekToNext()
                }
            }
        }
        if (BetaStore.flip) {
            // Only a turn from face up to face down pauses, never a phone that already lay that way.
            if (z > 4f) {
                wasUp = true
                downSince = 0L
                if (pausedByFlip) { pausedByFlip = false; p.play() }
            } else if (z < -8.5f && wasUp && p.isPlaying) {
                if (downSince == 0L) downSince = now
                else if (now - downSince > 600) { pausedByFlip = true; wasUp = false; downSince = 0L; p.pause() }
            } else {
                downSince = 0L
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    // ── Study timer ──

    /** Deadline of the current block on the phone's running clock, or null when off. */
    var studyEnds by mutableStateOf<Long?>(null)
        private set
    var studyBreak by mutableStateOf(false)
        private set
    var studyRound by mutableStateOf(0)
        private set
    private var next: Runnable? = null

    const val ROUNDS = 4

    fun startStudy(focusMinutes: Int, breakMinutes: Int) {
        stopStudy()
        fun block(round: Int, resting: Boolean) {
            if (round > ROUNDS) { stopStudy(); player?.pause(); return }
            studyRound = round
            studyBreak = resting
            val length = (if (resting) breakMinutes else focusMinutes) * 60_000L
            studyEnds = SystemClock.elapsedRealtime() + length
            if (resting) player?.pause() else if (round > 1) player?.play()
            val after = Runnable { if (resting) block(round + 1, false) else block(round, true) }
            next = after
            main.postDelayed(after, length)
        }
        block(1, false)
    }

    fun stopStudy() {
        next?.let(main::removeCallbacks)
        next = null
        studyEnds = null
        studyRound = 0
    }
}
