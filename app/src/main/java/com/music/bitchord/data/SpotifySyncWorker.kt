package com.music.bitchord.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.workDataOf
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Audiomix: keeps Spotify in step while the app is shut. Android allows this every fifteen minutes. */
class SpotifySyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!inputData.getBoolean(ALL, false)) {
            SpotifySync.background()
            return Result.success()
        }
        // The long run: shown in a notification, which is what lets it outlive the app.
        return coroutineScope {
            val shown = launch {
                while (true) {
                    // Refused when Android will not start a service from behind: the work still runs.
                    runCatching { setForeground(notice()) }
                    delay(4_000)
                }
            }
            SpotifySync.finish()
            shown.cancel()
            Result.success()
        }
    }

    private fun notice(): ForegroundInfo {
        val context = applicationContext
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL, "Spotify sync", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val done = SpotifySync.progress.value
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Syncing with Spotify")
            .setContentText(SpotifySync.status.value)
            .setProgress(100, ((done ?: 0f) * 100).toInt(), done == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(NOTICE, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTICE, notification)
        }
    }

    companion object {
        private const val NAME = "audiomix_spotify_sync"
        private const val LONG_NAME = "audiomix_spotify_sync_all"
        private const val ALL = "all"
        private const val CHANNEL = "audiomix_spotify_sync"
        private const val NOTICE = 7431

        /** Sees the songs still waiting through, with the app open or shut. One run at a time. */
        fun keepGoing(context: Context) {
            val request = OneTimeWorkRequestBuilder<SpotifySyncWorker>()
                .setInputData(workDataOf(ALL to true))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            runCatching { WorkManager.getInstance(context).enqueueUniqueWork(LONG_NAME, ExistingWorkPolicy.KEEP, request) }
        }

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SpotifySyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            runCatching { WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request) }
        }

        fun cancel(context: Context) {
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(NAME)
                WorkManager.getInstance(context).cancelUniqueWork(LONG_NAME)
            }
        }
    }
}
