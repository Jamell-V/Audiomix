package com.music.bitchord.download

import android.content.Context
import android.net.Uri
import java.io.File
import kotlin.concurrent.thread

/**
 * Audiomix: liked songs are no longer downloaded. This clears the hidden copies
 * earlier versions kept.
 */
object LikedSaves {
    /** Under the lowest rung, so the lowest is what gets picked. */
    const val SMALLEST_KBPS = 40

    fun install(context: Context) {
        val dir = File(context.applicationContext.noBackupFilesDir, "liked")
        if (dir.exists()) thread { runCatching { dir.deleteRecursively() } }
    }

    fun uriOf(videoId: String): Uri? = null
}
