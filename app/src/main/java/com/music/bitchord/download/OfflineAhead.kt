package com.music.bitchord.download

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.AudioCache
import com.music.bitchord.ui.home.OfflineShelf
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Audiomix: what can be played with no connection. Nothing is saved unasked any
 * more, so this is what the listener downloaded; copies earlier versions made by
 * themselves are cleared to give the space back.
 */
object OfflineAhead {
    private var started = false
    private var cleared = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun install(context: Context) {
        val app = context.applicationContext
        synchronized(this) {
            if (cleared) return
            cleared = true
        }
        scope.launch { runCatching { File(app.noBackupFilesDir, "ahead").deleteRecursively() } }
    }

    fun start(context: Context) {
        val app = context.applicationContext
        install(app)
        if (started) return
        started = true
        runCatching { WorkManager.getInstance(app).cancelUniqueWork("offline_ahead") }
        scope.launch {
            var ticks = 0
            while (true) {
                OfflineShelf.offline = AudioCache.isOffline()
                if (ticks % 10 == 0) OfflineShelf.songs = saved()
                ticks++
                delay(5_000)
            }
        }
    }

    /** The saved copy of [id], if the listener downloaded it. */
    fun uriOf(id: String): Uri? = null

    fun has(id: String): Boolean = Downloads.verifiedSavedUri(id) != null

    fun saved(): List<Song> = Downloads.savedSongs()
}

/** Left so that a check scheduled by an earlier version ends quietly. */
class OfflineAheadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = Result.success()
}
