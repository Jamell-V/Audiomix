package com.music.bitchord.ui.player

import android.content.Context
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.music.bitchord.data.Http
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.innertube.InnerTubeXResolver
import com.music.bitchord.data.innertube.PrismDirect
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.ChunkedDataSource
import com.music.bitchord.playback.MusicOnlyPlayback
import com.music.bitchord.playback.toSong
import com.music.bitchord.ui.rememberIsForeground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import com.music.bitchord.data.innertube.StreamResolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.hls.HlsMediaSource
import kotlinx.coroutines.channels.Channel
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A music video's picture, the way the web player's videoDeck plays one: a
 * second ExoPlayer, video only and silent, held to the main player's clock.
 *
 * The audio is untouched — it stays in [com.music.bitchord.playback.PlaybackService]
 * with everything that runs on it (the cache, the EQ, crossfade, Listen
 * Together) — and stays the clock. The picture follows it: its rate nudged a
 * few percent for small drift, a seek for a large one. It streams only while a
 * surface wants it, so a music video playing with the screen off or the player
 * shut costs no more data than the song.
 *
 * Surfaces take turns holding the one decoder, the last one mounted in front —
 * the full player over the mini player, the landscape player over either — as
 * only one of them is ever on screen at a time.
 */
@OptIn(UnstableApi::class)
object MusicVideoEngine {

    private const val TAG = "MusicVideo"

    private const val NEWPIPE_ID = "newpipe"
    private const val HLS_ID = "prism-hls"
    private const val MUXED_ID = "prism-muxed"

    /** Links the video server only hands out to an ordinary request, the way it does the sound. */
    private val plainLinks = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
    private const val WAY_TIMEOUT_MS = 20_000L
    private const val FIRST_FRAME_TIMEOUT_MS = 12_000L

    /** Past this the picture jumps to the audio; under it, its rate is nudged. */
    private const val SEEK_DRIFT_MS = 700L
    private const val IGNORE_DRIFT_MS = 25L
    private const val SYNC_EVERY_MS = 250L

    /** No second seek inside this, while the first is still landing. */
    private const val SEEK_COOLDOWN_MS = 2_000L

    /** A newly loaded picture this far off the sound is put right at once. */
    private const val ALIGN_DRIFT_MS = 200L

    /** How long a small picture waits for an HD one to answer. */
    private const val HD_WAIT_MS = 2_500L

    /** How long the picture outlives its last surface: a rotation, a sheet reopened. */
    private const val RELEASE_GRACE_MS = 4_000L

    /** Bounded ranges, for the same reason as the audio — see [ChunkedDataSource]. */
    private const val CHUNK_BYTES = 1L * 1024 * 1024

    /** A googlevideo URL lives about six hours; a resolved stream is reused well inside that. */
    private const val STREAM_TTL_MS = 60 * 60 * 1000L

    private val scope = MainScope()

    private var controller: Player? = null
    private var player: ExoPlayer? = null
    private class Surface(val view: TextureView, val priority: Int)

    private val surfaces = ArrayList<Surface>()

    /** The surface in front: the highest priority, the latest of equals. */
    private fun top(): TextureView? = surfaces.lastOrNull { s -> surfaces.none { it.priority > s.priority } }?.view

    /** The video loaded (or loading) into [player]. */
    private var loadedId: String? = null
    private var loadJob: Job? = null
    private var syncJob: Job? = null
    private var releaseJob: Job? = null
    private var lastSeekAt = 0L
    private var seekStartedAt = 0L

    /** The loaded picture has not yet been lined up with the sound. */
    private var needsAlign = false
    val testUrls = HashMap<String, String>()
    private var lastReport = 0L

    /** Links being found now, so two askers share one search. */
    private val searching = HashMap<String, kotlinx.coroutines.Deferred<InnerTubeXResolver.VideoStream?>>()

    /** How far ahead of the audio a seek is aimed: what the last one took to land. */
    private var seekLeadMs = 250L

    /** Resolved streams by video: the stream, the height it was asked at, and when. */
    private val streams = LinkedHashMap<String, Triple<InnerTubeXResolver.VideoStream, Int, Long>>()

    /**
     * Tracks with no picture to show, so a track change back to one doesn't ask
     * again — until the session changes, which can open an age gate.
     */
    private val noPicture = HashSet<String>()

    /** Clients whose picture googlevideo refused mid-playback, by video. */
    private val refused = HashMap<String, MutableSet<String>>()

    private var watchJob: Job? = null

    private val lastError = HashMap<String, String>()

    /** The client that minted the loaded picture, for [refused]. */
    private var loadedProfile: String? = null

    init {
        // Signing in is what opens an age gate, so every "no picture" verdict
        // and every URL minted for the old session is owed a fresh ask.
        scope.launch {
            InnerTubeXResolver.sessionGeneration.drop(1).collect {
                noPicture.clear()
                streams.clear()
                refused.clear()
                refresh()
            }
        }
        scope.launch {
            AppSettings.preferMusicOnly.drop(1).collect { refresh() }
        }
    }

    private val _shownVideoId = MutableStateFlow<String?>(null)

    /** The video whose frames are on screen now, once its first one has landed. */
    val shownVideoId: StateFlow<String?> = _shownVideoId.asStateFlow()

    private val _frameOn = MutableStateFlow<TextureView?>(null)

    /** The surface the last frame was drawn to. */
    internal val frameOn: StateFlow<TextureView?> = _frameOn.asStateFlow()

    private val _quality = MutableStateFlow(MusicVideoQualityUi())

    /** The heights the loaded video offers, the held one, and the one on screen. */
    val quality: StateFlow<MusicVideoQualityUi> = _quality.asStateFlow()

    private var prefs: android.content.SharedPreferences? = null

    /** What the loaded stream was asked for, so a failed high one can step down once. */
    private var loadedCap = 0

    /** Videos whose held height wouldn't decode here, played at [AUTO_HEIGHT] instead. */
    private val stepDown = HashSet<String>()

    private val _playing = MutableStateFlow(false)

    /** Whether the audio the picture follows is playing — what keeps the screen awake. */
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    private val _aspect = MutableStateFlow(16f / 9f)

    /** The picture's width over its height. */
    val aspect: StateFlow<Float> = _aspect.asStateFlow()

    private val controllerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = refresh()
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playing.value = isPlaying
            sync()
        }
        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = sync()
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            // A seek on the audio: follow it at once rather than on the next tick.
            lastSeekAt = 0L
            sync()
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            _frameOn.value = top()
            _shownVideoId.value = loadedId
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            val width = videoSize.width * videoSize.pixelWidthHeightRatio
            if (width > 0f && videoSize.height > 0) {
                _aspect.value = width / videoSize.height
                _quality.value = _quality.value.copy(activeHeight = videoSize.height)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val id = loadedId
            if (playbackState == Player.STATE_BUFFERING && id != null && _shownVideoId.value == id &&
                System.currentTimeMillis() - lastSeekAt > 3_000L && ++stalls >= 3 && slowed.add(id) && loadedCap > SLOW_HEIGHT
            ) {
                load(id)
                return
            }
            if (playbackState == Player.STATE_READY && seekStartedAt > 0L) {
                val took = System.currentTimeMillis() - seekStartedAt
                seekLeadMs = ((seekLeadMs + took) / 2).coerceIn(0L, 1_500L)
                seekStartedAt = 0L
            }
            if (playbackState == Player.STATE_READY && needsAlign) align()
        }

        override fun onPlayerError(error: PlaybackException) {
            val id = loadedId ?: return
            TrackLog.w(TAG, "video: playback failed at ${loadedCap}p (${error.errorCodeName})", about = id)
            streams.remove(id)
            if (isRefusal(error)) InnerTubeXResolver.onVideoRefused()
            // Above 1080p YouTube serves VP9 and AV1, which not every phone
            // decodes: one more try on the H.264 ladder before giving up.
            else if (loadedCap > AUTO_HEIGHT && stepDown.add(id)) {
                load(id)
                return
            }
            anotherWay(id, error.errorCodeName)
        }
    }

    /** Where the song of [videoId] is: position, whether it is playing, and its speed. Main thread. */
    internal fun clock(videoId: String): Triple<Long, Boolean, Float>? {
        val c = controller ?: return null
        if (c.currentMediaItem?.mediaId != videoId) return null
        return Triple(c.currentPosition.coerceAtLeast(0L), c.isPlaying, c.playbackParameters.speed)
    }

    /** The app's MediaController, whose position the picture follows. Main thread. */
    fun attach(controller: Player?) {
        if (this.controller === controller) return
        this.controller?.removeListener(controllerListener)
        this.controller = controller
        controller?.addListener(controllerListener)
        _playing.value = controller?.isPlaying == true
        refresh()
    }

    /**
     * Puts the picture on [view] until the returned release is called, unless
     * a surface of higher [priority] holds it — the full player's outranks the
     * mini player's, whichever was mounted last. Main thread.
     */
    internal fun claim(view: TextureView, priority: Int): () -> Unit {
        releaseJob?.cancel()
        surfaces.removeAll { it.view === view }
        surfaces += Surface(view, priority)
        val app = view.context.applicationContext
        if (prefs == null) {
            prefs = app.getSharedPreferences("music_video", Context.MODE_PRIVATE).also { stored ->
                val held = stored.getInt(KEY_QUALITY, 0).takeIf { it > 0 }
                _quality.value = _quality.value.copy(held = held)
            }
        }
        val exo = ensurePlayer(app)
        if (top() === view) {
            _frameOn.value = null
            exo.setVideoTextureView(view)
            repaint()
        }
        refresh()
        return release@{
            val wasTop = top() === view
            surfaces.removeAll { it.view === view }
            if (!wasTop) return@release
            if (_frameOn.value === view) _frameOn.value = null
            val next = top()
            if (next != null) {
                exo.setVideoTextureView(next)
                repaint()
            } else {
                exo.clearVideoTextureView(view)
                releaseJob = scope.launch {
                    delay(RELEASE_GRACE_MS)
                    if (surfaces.isEmpty()) unload()
                }
            }
        }
    }

    /** Videos that kept stopping to load: these are fetched smaller. */
    private val slowed = HashSet<String>()
    private var stalls = 0

    private fun ensurePlayer(context: Context): ExoPlayer = player ?: ExoPlayer.Builder(context)
        // Ahead of the song, so a slow patch is ridden out without stopping, but held to a
        // size: HD kept for minutes ran the app out of memory.
        .setLoadControl(
            androidx.media3.exoplayer.DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 40_000, 500, 1_500)
                .setTargetBufferBytes(BUFFER_BYTES)
                .setPrioritizeTimeOverSizeThresholds(false)
                .setBackBuffer(5_000, true)
                .build(),
        )
        .build()
        .apply {
            volume = 0f
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            addListener(playerListener)
        }
        .also { player = it }

    /** A paused decoder handed a new surface draws nothing until asked to. */
    private fun repaint() {
        val exo = player ?: return
        if (!exo.playWhenReady && exo.playbackState != Player.STATE_IDLE) {
            exo.seekTo(exo.currentPosition)
        }
    }

    /** The track the picture should be of: the controller's, when it is a music video. */
    private fun wanted(): Song? {
        val song = controller?.currentMediaItem?.toSong() ?: return null
        return song.takeIf {
            it.isVideo && it.videoId !in noPicture && MusicOnlyPlayback.showsPicture(it.videoId)
        }
    }

    private fun refresh() {
        val song = if (surfaces.isEmpty()) null else wanted()
        if (song == null) {
            // The picture is kept through the grace period after its last
            // surface goes; a track change to one with none drops it now.
            if (surfaces.isNotEmpty() || wanted()?.videoId != loadedId) unload()
            return
        }
        if (song.videoId == loadedId) {
            startSync()
            return
        }
        load(song.videoId)
    }

    /**
     * Holds the picture at [height] from now on, or lets it choose with null —
     * the web player's quality box. The playing video reloads at once, at the
     * moment the audio is at.
     */
    fun setQuality(height: Int?) {
        prefs?.edit()?.apply {
            if (height == null) remove(KEY_QUALITY) else putInt(KEY_QUALITY, height)
        }?.apply()
        _quality.value = _quality.value.copy(held = height)
        val id = loadedId ?: return
        streams.remove(id)
        stepDown.remove(id)
        load(id)
    }

    /** The height asked for: the held one, else what Auto opens at for this connection. */
    private fun capFor(videoId: String): Int {
        val metered = AppSettings.meteredConnection.value == true
        val auto = if (metered) METERED_HEIGHT else AUTO_HEIGHT
        val held = _quality.value.held ?: return auto
        return if (videoId in stepDown) minOf(held, AUTO_HEIGHT) else held
    }

    /** A refusal from googlevideo itself, as opposed to a decoder or network failure. */
    private fun isRefusal(error: PlaybackException): Boolean =
        generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .any { it.responseCode in REFUSAL_CODES }

    /**
     * [videoId]'s picture, asked every way at once; the first link whose first bytes are
     * really served wins. Null when every way failed; [reason] then says what each answered.
     */
    private suspend fun resolve(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
        val why = ArrayList<String>()
        val skip = refused[videoId].orEmpty().toSet()
        fun direct(url: String, width: Int, height: Int, mime: String, heights: List<Int>, profile: String) =
            InnerTubeXResolver.VideoStream(
                videoId = videoId, url = url, width = width, height = height, mimeType = mime,
                headers = PrismDirect.headers(), heights = heights, profileId = profile,
            )
        val first = listOf<Pair<String, suspend () -> InnerTubeXResolver.VideoStream?>>(
            PrismDirect.PROFILE_ID to {
                PrismDirect.video(videoId, cap)?.let { direct(it.url, it.width, it.height, it.mimeType, it.heights, PrismDirect.PROFILE_ID) }
            },
            MUXED_ID to {
                PrismDirect.muxed(videoId, cap)?.let { direct(it.url, it.width, it.height, it.mimeType, it.heights, MUXED_ID) }
            },
            HLS_ID to {
                PrismDirect.hls(videoId)?.let { direct(it, 0, 0, MimeTypes.APPLICATION_M3U8, emptyList(), HLS_ID) }
            },
            NEWPIPE_ID to {
                StreamResolver.newPipePicture(videoId, cap)?.let {
                    InnerTubeXResolver.VideoStream(
                        videoId = videoId, url = it.url, width = it.width, height = it.height, mimeType = it.mimeType,
                        headers = StreamResolver.mediaHeadersFor(it.url), heights = it.heights, profileId = NEWPIPE_ID,
                    )
                }
            },
            "other" to { InnerTubeXResolver.extractVideo(videoId, cap, skip) },
        )
        val last = listOf<Pair<String, suspend () -> InnerTubeXResolver.VideoStream?>>(
            "age" to { InnerTubeXResolver.extractVideo(videoId, cap, skip, ageRestricted = true) },
        )
        for (round in listOf(first, last)) {
            val ways = round.filter { it.first !in skip }
            val answers = Channel<Triple<String, InnerTubeXResolver.VideoStream?, String>>(Channel.UNLIMITED)
            for ((way, ask) in ways) {
                // Asked on the side, so a way that hangs is left behind rather than waited for.
                scope.launch(Dispatchers.IO) {
                    val answer: Triple<String, InnerTubeXResolver.VideoStream?, String> = runCatching<Triple<String, InnerTubeXResolver.VideoStream?, String>> {
                        val stream = ask() ?: return@runCatching Triple(way, null, "no link")
                        val code = served(stream)
                        if (code in 200..299) Triple(way, stream, "") else Triple(way, null, "link refused ($code)")
                    }.getOrElse { Triple(way, null, it.message?.take(50) ?: "failed") }
                    answers.send(answer)
                }
            }
            val silent = ways.map { it.first }.toMutableSet()
            var small: InnerTubeXResolver.VideoStream? = null
            val wanted = minOf(cap, HD_HEIGHT)
            val hd = withTimeoutOrNull(WAY_TIMEOUT_MS) {
                while (silent.isNotEmpty()) {
                    // With a small one in hand, a better one gets only a moment more.
                    val answer = if (small == null) answers.receive()
                    else withTimeoutOrNull(HD_WAIT_MS) { answers.receive() } ?: break
                    val (way, stream, problem) = answer
                    silent -= way
                    if (stream != null) {
                        // A playlist (height 0) holds every size.
                        if (stream.height == 0 || stream.height >= wanted) return@withTimeoutOrNull stream
                        if (stream.height > (small?.height ?: 0)) small = stream
                    } else {
                        why += "$way: $problem"
                    }
                }
                null
            }
            val found = hd ?: small
            if (found != null) return found
            silent.forEach { why += "$it: no answer" }
        }
        lastError[videoId] = why.joinToString("; ")
        TrackLog.w(TAG, "video: every way failed: ${lastError[videoId]}", about = videoId)
        return null
    }

    /**
     * The HTTP status for [stream]'s first bytes, or 0 when nothing answered. Asked the plain
     * way first, as the sound is; then the picture's own way.
     */
    private fun served(stream: InnerTubeXResolver.VideoStream): Int {
        fun code(client: okhttp3.OkHttpClient) = runCatching {
            val request = okhttp3.Request.Builder().url(stream.url)
            if (stream.mimeType != MimeTypes.APPLICATION_M3U8) request.header("Range", "bytes=0-1023")
            stream.headers.forEach { (name, value) -> request.header(name, value) }
            client.newCall(request.build()).execute().use { it.code }
        }.getOrDefault(0)
        val plain = code(plainProbe)
        if (plain in 200..299) {
            plainLinks.add(stream.url)
            return plain
        }
        plainLinks.remove(stream.url)
        return if (stream.mimeType == MimeTypes.APPLICATION_M3U8) plain else code(probeClient)
    }

    /** The picture's own client: see [VideoServerCalls]. */
    private val pictureClient by lazy { Http.client.newBuilder().addInterceptor(VideoServerCalls).build() }

    private val probeClient by lazy {
        pictureClient.newBuilder().callTimeout(8, java.util.concurrent.TimeUnit.SECONDS).build()
    }

    private val plainProbe by lazy {
        Http.client.newBuilder().callTimeout(8, java.util.concurrent.TimeUnit.SECONDS).build()
    }

    /** Why the last try for [videoId] found nothing. */
    fun reason(videoId: String): String = lastError[videoId].orEmpty()

    /** Forgets what failed for [videoId]: the listener is asking for it again. */
    fun retry(videoId: String) {
        noPicture.remove(videoId)
        _embedOnly.value = _embedOnly.value - videoId
        _gaveUp.value = _gaveUp.value - videoId
        overallId = null
        refused.remove(videoId)
        stepDown.remove(videoId)
        streams.remove(videoId)
        lastError.remove(videoId)
    }

    /** [videoId]'s link: the one held, else the search already running, else a new one. */
    private suspend fun streamFor(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
        testUrls[videoId]?.let { url ->
            plainLinks.add(url)
            return InnerTubeXResolver.VideoStream(
                videoId = videoId, url = url, width = 1920, height = 1080, mimeType = "video/mp4",
                headers = emptyMap(), heights = listOf(1080), profileId = "test",
            )
        }
        cachedStream(videoId, cap)?.let { return it }
        val key = "$videoId@$cap"
        val search = searching[key] ?: scope.async {
            try {
                resolve(videoId, cap)?.also {
                    streams[videoId] = Triple(it, cap, System.currentTimeMillis())
                    while (streams.size > 8) streams.remove(streams.keys.first())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError[videoId] = e.message.orEmpty()
                null
            } finally {
                searching.remove(key)
            }
        }.also { if (it.isActive) searching[key] = it }
        return search.await()
    }

    /** Finds [videoId]'s picture before the player is switched to it. False when there is none to be had. */
    suspend fun fetch(videoId: String): Boolean {
        val cap = capFor(videoId)
        if (videoId !in noPicture && cachedStream(videoId, cap) != null) return true
        retry(videoId)
        return streamFor(videoId, cap) != null
    }

    /** Finds [videoId]'s picture ahead of time, so switching to video starts at once. */
    fun prefetch(videoId: String) {
        val cap = capFor(videoId)
        if (videoId in noPicture || cachedStream(videoId, cap) != null) return
        scope.launch { streamFor(videoId, cap) }
    }

    /** Videos our own player could not draw, left to YouTube's embedded one. */
    private val _embedOnly = kotlinx.coroutines.flow.MutableStateFlow(emptySet<String>())
    val embedOnly: kotlinx.coroutines.flow.StateFlow<Set<String>> get() = _embedOnly
    private var overallId: String? = null
    private var overallJob: Job? = null
    private const val OVERALL_TIMEOUT_MS = 30_000L

    /**
     * Our player could not draw [videoId]: the embedded one takes it, and the
     * reason is shown so it can be reported.
     */
    private fun fail(videoId: String, why: String) {
        noPicture += videoId
        unload()
        _embedOnly.value = _embedOnly.value + videoId
        android.util.Log.w(TAG, "own player failed for $videoId: $why")
        lastError[videoId] = why
        android.util.Log.i("AMXVIDEO", "FAILED $videoId: $why")
        _fellBack.tryEmit(why)
    }

    private val _fellBack = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val fellBack: SharedFlow<String> = _fellBack.asSharedFlow()

    /** Videos nothing could draw, and why: their box says so rather than turning into a cover. */
    private val _gaveUp = MutableStateFlow(emptyMap<String, String>())
    val gaveUp: StateFlow<Map<String, String>> = _gaveUp.asStateFlow()

    /** YouTube's own page could not show it either. */
    internal fun embedFailed(videoId: String, why: String) {
        _embedOnly.value = _embedOnly.value - videoId
        _gaveUp.value = _gaveUp.value + (videoId to "${reason(videoId)}; youtube page: $why")
    }

    /** "Try again" on the box of a video that could not be drawn. */
    internal fun tryAgain(videoId: String) {
        retry(videoId)
        _gaveUp.value = _gaveUp.value - videoId
        refresh()
    }

    private fun load(videoId: String) {
        unload()
        loadedId = videoId
        if (overallId != videoId) {
            overallId = videoId
            overallJob?.cancel()
            overallJob = scope.launch {
                delay(OVERALL_TIMEOUT_MS)
                if (loadedId == videoId && _shownVideoId.value != videoId && surfaces.isNotEmpty()) {
                    fail(videoId, "no picture after ${OVERALL_TIMEOUT_MS / 1000}s")
                }
            }
        }
        stalls = 0
        val cap = if (videoId in slowed) minOf(capFor(videoId), SLOW_HEIGHT) else capFor(videoId)
        loadedCap = cap
        loadJob = scope.launch {
            val stream = streamFor(videoId, cap)
            if (loadedId != videoId) return@launch
            if (stream == null) {
                fail(videoId, reason(videoId))
                return@launch
            }
            val exo = player ?: return@launch
            val upstream = OkHttpDataSource.Factory(if (stream.url in plainLinks) Http.client else pictureClient)
                .setDefaultRequestProperties(stream.headers)
            val source = if (stream.mimeType == MimeTypes.APPLICATION_M3U8) {
                HlsMediaSource.Factory(upstream).createMediaSource(MediaItem.fromUri(stream.url))
            } else {
                ProgressiveMediaSource.Factory(ChunkedDataSource.Factory(upstream, CHUNK_BYTES))
                    .createMediaSource(MediaItem.fromUri(stream.url))
            }
            // A playlist holds every size: none past the one asked for.
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .setMaxVideoSize(Int.MAX_VALUE, if (stream.mimeType == MimeTypes.APPLICATION_M3U8) cap else Int.MAX_VALUE)
                .setMinVideoSize(0, if (stream.mimeType == MimeTypes.APPLICATION_M3U8) minOf(cap, HD_HEIGHT) else 0)
                .build()
            if (stream.aspect > 0f) _aspect.value = stream.aspect
            _quality.value = _quality.value.copy(heights = stream.heights, activeHeight = stream.height)
            loadedProfile = stream.profileId
            val start = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
            exo.setMediaSource(source, start + seekLeadMs)
            exo.playWhenReady = controller?.isPlaying == true
            exo.prepare()
            lastSeekAt = System.currentTimeMillis()
            // Loading a new picture takes far longer than a jump, so it is not timed as one.
            seekStartedAt = 0L
            needsAlign = true
            startSync()
            watch(videoId)
        }
    }

    /** A picture that has not drawn a frame in this long is tried another way, then given up. */
    private fun watch(videoId: String) {
        watchJob?.cancel()
        watchJob = scope.launch {
            delay(FIRST_FRAME_TIMEOUT_MS)
            if (loadedId != videoId || _shownVideoId.value == videoId || surfaces.isEmpty()) return@launch
            anotherWay(videoId, "no picture after ${FIRST_FRAME_TIMEOUT_MS / 1000}s")
        }
    }

    private fun anotherWay(videoId: String, why: String) {
        streams.remove(videoId)
        val skip = refused.getOrPut(videoId) { HashSet() }
        val profile = loadedProfile
        if (profile != null && skip.add(profile) && skip.size <= MAX_REFUSED_CLIENTS) load(videoId)
        else fail(videoId, why)
    }

    private fun cachedStream(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
        val (stream, askedFor, at) = streams[videoId] ?: return null
        if (askedFor != cap || System.currentTimeMillis() - at > STREAM_TTL_MS) {
            streams.remove(videoId)
            return null
        }
        return stream
    }

    private fun unload() {
        loadJob?.cancel()
        loadJob = null
        watchJob?.cancel()
        watchJob = null
        syncJob?.cancel()
        syncJob = null
        loadedId = null
        loadedProfile = null
        _shownVideoId.value = null
        _frameOn.value = null
        _quality.value = _quality.value.copy(heights = emptyList(), activeHeight = null)
        player?.let {
            it.stop()
            it.clearMediaItems()
        }
        while (streams.size > 8) streams.remove(streams.keys.first())
    }

    private fun startSync() {
        if (syncJob?.isActive == true) return
        syncJob = scope.launch {
            while (isActive) {
                sync()
                delay(SYNC_EVERY_MS)
            }
        }
    }

    /** Holds the picture to the audio: same play state, same rate, the same moment. */
    private fun sync() {
        val audio = controller ?: return
        val exo = player ?: return
        if (loadedId == null || exo.playbackState == Player.STATE_IDLE || exo.playbackState == Player.STATE_ENDED) return
        val speed = audio.playbackParameters.speed
        val audioPos = audio.currentPosition
        val now = System.currentTimeMillis()
        if (now - lastReport > 500L) {
            lastReport = now
            android.util.Log.i("AMXVIDEO", "drift=${exo.currentPosition - audioPos}ms picture=${exo.videoSize.width}x${exo.videoSize.height} " +
                "frame=${_shownVideoId.value != null} playing=${audio.isPlaying} state=${exo.playbackState} at=$audioPos " +
                "video=$loadedId sound=${audio.currentMediaItem?.mediaId} via=$loadedProfile")
        }
        if (!audio.isPlaying) {
            exo.playWhenReady = false
            setSpeed(exo, speed)
            // Paused: the exact frame, so a scrub shows where it lands.
            if (abs(exo.currentPosition - audioPos) > 40L && now - lastSeekAt > 120L) seek(exo, audioPos)
            return
        }
        exo.playWhenReady = true
        if (exo.playbackState == Player.STATE_BUFFERING) return
        val drift = exo.currentPosition - audioPos
        if (abs(drift) > SEEK_DRIFT_MS && now - lastSeekAt > SEEK_COOLDOWN_MS) {
            seek(exo, audioPos + seekLeadMs)
            return
        }
        // Catch up (or wait) over about a second, rather than jumping.
        // The picture is silent, so it can run a good deal faster or slower to catch up unnoticed;
        // a jump empties the buffer and is what made it stop and start.
        val nudge = if (abs(drift) > IGNORE_DRIFT_MS) (-drift / 1000f).coerceIn(-0.3f, 0.3f) else 0f
        setSpeed(exo, speed * (1f + nudge))
    }

    /** The first time a new picture can play: jump to where the sound has got to. */
    private fun align() {
        needsAlign = false
        val audio = controller ?: return
        val exo = player ?: return
        val off = exo.currentPosition - audio.currentPosition
        if (abs(off) > ALIGN_DRIFT_MS) seek(exo, audio.currentPosition + if (audio.isPlaying) seekLeadMs else 0L)
    }

    private fun seek(exo: ExoPlayer, positionMs: Long) {
        lastSeekAt = System.currentTimeMillis()
        seekStartedAt = lastSeekAt
        exo.seekTo(positionMs.coerceAtLeast(0L))
    }

    private fun setSpeed(exo: ExoPlayer, speed: Float) {
        if (abs(exo.playbackParameters.speed - speed) > 0.005f) {
            exo.playbackParameters = PlaybackParameters(speed)
        }
    }

    /** Where Auto opens: full HD, and plain HD on mobile data. */
    private const val AUTO_HEIGHT = 1080
    private const val METERED_HEIGHT = 720
    private const val HD_HEIGHT = 720
    /** A connection that keeps stopping gets this, so the video plays through. */
    private const val SLOW_HEIGHT = 480
    private const val BUFFER_BYTES = 20 * 1024 * 1024
    private const val KEY_QUALITY = "quality"

    /** The same as the audio's: googlevideo's ways of refusing a URL. */
    private val REFUSAL_CODES = setOf(403, 404, 410)

    /** How many refused clients a picture is worth before it's given up — the audio's three. */
    private const val MAX_REFUSED_CLIENTS = 5
}

/**
 * Where the playing music video shows: [videoId]'s picture, fitted into or
 * cropped to these bounds. Shows nothing until a frame of that video has
 * landed here, so a caller keeps its still artwork underneath and the picture
 * fades in over it. Holds the picture only while the app is on screen.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun AndroidMusicVideo(
    videoId: String,
    fit: Boolean,
    onRenderedChanged: (Boolean) -> Unit,
    modifier: Modifier,
    /** Which surface wins when two are mounted: the full player's, over the mini player's. */
    priority: Int = 1,
) {
    val foreground = rememberIsForeground()
    // Our own player first: a plain picture, with no logo or share button.
    // YouTube's embedded one only takes a video ours could not draw.
    val embedOnly by MusicVideoEngine.embedOnly.collectAsStateWithLifecycle()
    val gaveUp by MusicVideoEngine.gaveUp.collectAsStateWithLifecycle()
    gaveUp[videoId]?.let { why ->
        LaunchedEffect(videoId) { onRenderedChanged(false) }
        VideoProblem(videoId, why, priority, modifier)
        return
    }
    if (videoId in embedOnly) {
        if (foreground) {
            EmbeddedMusicVideo(videoId, fit, onRenderedChanged, { MusicVideoEngine.embedFailed(videoId, it) }, modifier)
        }
        return
    }
    var view by remember { mutableStateOf<TextureView?>(null) }
    DisposableEffect(view, foreground, priority) {
        val target = view
        val release = if (target != null && foreground) MusicVideoEngine.claim(target, priority) else null
        onDispose { release?.invoke() }
    }

    val shown by MusicVideoEngine.shownVideoId.collectAsStateWithLifecycle()
    val frameOn by MusicVideoEngine.frameOn.collectAsStateWithLifecycle()
    val aspect by MusicVideoEngine.aspect.collectAsStateWithLifecycle()
    val rendered = view != null && frameOn === view && shown == videoId
    val playing by MusicVideoEngine.playing.collectAsStateWithLifecycle()

    // A video being watched keeps the screen awake, as any video player does —
    // only while it plays, and only on the surface its frames are reaching.
    val awake = rendered && playing
    LaunchedEffect(view, awake) { view?.keepScreenOn = awake }

    val report by rememberUpdatedState(onRenderedChanged)
    LaunchedEffect(rendered) { report(rendered) }
    DisposableEffect(Unit) { onDispose { report(false) } }

    val alpha by animateFloatAsState(
        targetValue = if (rendered) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "musicVideoAlpha",
    )

    // Many videos carry black bands inside the picture itself. They are measured from a few
    // frames and the picture is enlarged past them, so it fills its card.
    var zoom by remember(videoId) { mutableStateOf(1f) }
    LaunchedEffect(videoId, rendered) {
        if (!rendered) return@LaunchedEffect
        var least = 1f
        var seen = 0
        repeat(12) {
            view?.let { texture -> blackBand(texture) }?.let { band ->
                least = minOf(least, band)
                seen++
                if (seen >= 3) zoom = (1f / (1f - 2f * least)).coerceIn(1f, 1.45f)
            }
            kotlinx.coroutines.delay(700)
        }
    }

    Box(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context ->
                TextureView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    // Blend rather than punch a hole: the still art stays
                    // visible underneath for the length of the fade.
                    isOpaque = false
                    this.alpha = 0f
                    view = this
                }
            },
            update = { it.alpha = alpha },
            onRelease = { if (view === it) view = null },
            // The picture at its own shape: letterboxed into the bounds, or
            // overflowing them and cropped by the clip above.
            modifier = Modifier.layout { measurable, constraints ->
                val width = constraints.maxWidth
                val height = if (constraints.hasBoundedHeight) {
                    constraints.maxHeight
                } else {
                    (width / aspect).roundToInt()
                }
                val boundsAspect = width.toFloat() / height.coerceAtLeast(1)
                val wider = boundsAspect > aspect
                val (w, h) = if (wider == fit) {
                    (height * aspect).roundToInt() to height
                } else {
                    width to (width / aspect).roundToInt()
                }
                val grow = if (fit) 1f else zoom
                val bigW = (w * grow).roundToInt().coerceAtLeast(1)
                val bigH = (h * grow).roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(bigW, bigH))
                layout(width, height) {
                    placeable.place((width - bigW) / 2, (height - bigH) / 2)
                }
            },
        )
    }
}

/**
 * How much of the frame on [view] is black at the top and at the bottom, as a share of its
 * height; null when the frame is too dark to tell.
 */
private fun blackBand(view: TextureView): Float? {
    val frame = runCatching { view.getBitmap(48, 90) }.getOrNull() ?: return null
    fun dark(y: Int): Boolean {
        var lit = 0
        for (x in 0 until frame.width) {
            val c = frame.getPixel(x, y)
            if (maxOf(android.graphics.Color.red(c), android.graphics.Color.green(c), android.graphics.Color.blue(c)) > 28) lit++
        }
        return lit <= 2
    }
    var top = 0
    while (top < frame.height / 2 && dark(top)) top++
    var bottom = 0
    while (bottom < frame.height / 2 && dark(frame.height - 1 - bottom)) bottom++
    val band = minOf(top, bottom).toFloat() / frame.height
    frame.recycle()
    return band.takeIf { it < 0.3f }
}

/** Why a video did not come, on its own box, with a way to ask again and to copy the reason. */
@Composable
private fun VideoProblem(videoId: String, why: String, priority: Int, modifier: Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.foundation.layout.Column(
        modifier.background(androidx.compose.ui.graphics.Color.Black).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        // The mini player's box is too small for words.
        if (priority < 1) return@Column
        androidx.compose.material3.Text("Video didn't load", color = androidx.compose.ui.graphics.Color.White)
        androidx.compose.material3.Text(
            why,
            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f),
            fontSize = 11.sp,
            lineHeight = 14.sp,
            maxLines = 6,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        androidx.compose.foundation.layout.Row {
            androidx.compose.material3.TextButton(onClick = { MusicVideoEngine.tryAgain(videoId) }) {
                androidx.compose.material3.Text("Try again")
            }
            androidx.compose.material3.TextButton(onClick = {
                val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Video problem", "$videoId: $why"))
            }) {
                androidx.compose.material3.Text("Copy reason")
            }
        }
    }
}
