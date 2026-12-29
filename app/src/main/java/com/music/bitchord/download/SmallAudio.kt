package com.music.bitchord.download

import android.content.Context
import android.media.MediaCodecInfo
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.music.bitchord.data.Hearts
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.data.model.Song
import java.io.File
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Audiomix: liked songs are saved re-encoded on the phone, under a megabyte for most songs. */
internal object SmallAudio {
    private const val BITRATE = 32_000
    private val marked: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val turn = Mutex()

    /** Said before a liked song is queued, so its download knows to be the small one. */
    fun mark(videoId: String) {
        marked.add(videoId)
    }

    fun wanted(song: Song): Boolean = song.videoId in marked || Hearts.isLiked(song)

    /** Fetches [stream] (AAC), shrinks it and writes it to [sink]; keeps the original if the phone can't. */
    suspend fun write(
        context: Context,
        videoId: String,
        stream: StreamResolver.Stream,
        sink: OutputStream,
        onProgress: (written: Long, total: Long) -> Unit,
    ) {
        val folder = File(context.cacheDir, "small").apply { mkdirs() }
        val source = File(folder, "$videoId-source.m4a")
        val small = File(folder, "$videoId.m4a")
        try {
            source.outputStream().use { Downloader.fetch(videoId, stream, LikedSaves.SMALLEST_KBPS, true, it, onProgress) }
            val made = turn.withLock {
                try {
                    convert(context, source, small)
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("BitChord", "couldn't shrink $videoId: ${e.message}")
                    false
                }
            }
            val keep = if (made && small.length() in 1L until source.length()) small else source
            withContext(Dispatchers.IO) { keep.inputStream().use { it.copyTo(sink) } }
        } finally {
            source.delete()
            small.delete()
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun convert(context: Context, from: File, to: File) = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine<Unit> { done ->
            val encoder = DefaultEncoderFactory.Builder(context)
                .setRequestedAudioEncoderSettings(
                    AudioEncoderSettings.Builder()
                        .setBitrate(BITRATE)
                        .setProfile(MediaCodecInfo.CodecProfileLevel.AACObjectHE)
                        .build(),
                )
                .build()
            val transformer = Transformer.Builder(context)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(encoder)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (done.isActive) done.resume(Unit)
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        if (done.isActive) done.resumeWithException(exportException)
                    }
                })
                .build()
            // A processor in the chain makes it re-encode rather than copy the sound across.
            val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(from)))
                .setEffects(Effects(listOf(SonicAudioProcessor()), emptyList()))
                .build()
            transformer.start(item, to.path)
            done.invokeOnCancellation { Handler(Looper.getMainLooper()).post { transformer.cancel() } }
        }
    }
}
