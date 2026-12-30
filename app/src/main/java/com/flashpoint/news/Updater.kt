package com.flashpoint.news

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Upgrade
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * Flashpoint updates itself from its release on GitHub. version.txt there holds the build number,
 * the APK's SHA-256 and then what changed. Plain downloads, so there is no hourly API limit.
 */
internal object Updater {
    private const val BASE = "https://github.com/Jamell-V/Audiomix/releases/download/flashpoint/"

    class Update(val build: Long, val sha256: String, val notes: String)

    var update by mutableStateOf<Update?>(null)
        private set
    /** Null when nothing is downloading, else how far it is. */
    var progress by mutableStateOf<Float?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    var ready by mutableStateOf<File?>(null)
        private set
    private var closed by mutableStateOf(0L)
    /** What the last check found, for Settings. */
    var said by mutableStateOf<String?>(null)
        private set
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun request(name: String) = Request.Builder().url(BASE + name).header("Cache-Control", "no-cache").build()

    @Suppress("DEPRECATION")
    private fun installed(context: Context): Long = context.packageManager.getPackageInfo(context.packageName, 0).let {
        if (android.os.Build.VERSION.SDK_INT >= 28) it.longVersionCode else it.versionCode.toLong()
    }

    fun check(context: Context) {
        val app = context.applicationContext
        said = "Checking…"
        work.launch {
            runCatching {
                News.client.newCall(request("version.txt")).execute().use { response ->
                    if (!response.isSuccessful) { said = "Couldn't check. Try again."; return@use }
                    val lines = response.body.string().lines()
                    val build = lines[0].trim().toLong()
                    if (build > installed(app)) {
                        if (update?.build != build) { ready = null; failed = false }
                        update = Update(build, lines[1].trim(), lines.drop(2).joinToString("\n").trim())
                        said = "A new version is ready."
                    } else {
                        update = null
                        said = "You have the latest version."
                        File(app.cacheDir, "updates").deleteRecursively()
                    }
                }
            }.onFailure { android.util.Log.e("Flashpoint", "update check", it); said = "Couldn't check. Try again." }
        }
    }

    fun dismiss() { closed = update?.build ?: 0 }

    val shown: Update? get() = update?.takeIf { it.build != closed }

    /** One tap: download, check the file, hand it to Android to install. */
    fun tap(context: Context) {
        val app = context.applicationContext
        val next = update ?: return
        ready?.takeIf { it.exists() }?.let { install(app, it); return }
        if (progress != null) return
        progress = 0f
        failed = false
        work.launch {
            runCatching {
                val folder = File(app.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
                val file = File(folder, "Flashpoint-${next.build}.apk")
                val digest = MessageDigest.getInstance("SHA-256")
                // The shared client gives up after 30 seconds; a download may take longer.
                val client = News.client.newBuilder().callTimeout(0, java.util.concurrent.TimeUnit.SECONDS).build()
                client.newCall(request("Flashpoint.apk")).execute().use { response ->
                    check(response.isSuccessful)
                    val total = response.body.contentLength()
                    var done = 0L
                    response.body.byteStream().use { input ->
                        file.outputStream().use { output ->
                            val buffer = ByteArray(32 * 1024)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                output.write(buffer, 0, n)
                                digest.update(buffer, 0, n)
                                done += n
                                if (total > 0) progress = done.toFloat() / total
                            }
                        }
                    }
                }
                check(digest.digest().joinToString("") { "%02x".format(it) }.equals(next.sha256, true))
                ready = file
                install(app, file)
            }.onFailure { failed = true }
            progress = null
        }
    }

    private fun install(context: Context, file: File) {
        // Android asks once for leave to install from this app.
        val intent = if (!context.packageManager.canRequestPackageInstalls()) {
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        } else {
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(FileProvider.getUriForFile(context, "${context.packageName}.files", file), "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

/** A new version, told by a card at the top of the page rather than a pop-up. */
@Composable
internal fun UpdateCard(always: Boolean = false) {
    val next = (if (always) Updater.update else Updater.shown) ?: return
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val progress = Updater.progress
    val name = "Flashpoint 1.0.${next.build}"
    val (title, detail) = when {
        progress != null -> "Downloading $name" to "${(progress * 100).toInt()}%"
        Updater.failed -> "The update didn't finish" to "Tap to try again"
        Updater.ready != null -> "$name is ready" to "Tap to install"
        else -> "$name is available" to "Tap to update"
    }
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(shape).background(glassFill(cs.surface)).glassPane(shape)
            .border(1.dp, cs.primary.copy(alpha = 0.55f), shape).clickable(enabled = progress == null) { Updater.tap(context) }
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Upgrade, null, tint = cs.primary)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = cs.onSurface)
                Text(detail, fontSize = 12.sp, color = cs.onSurfaceVariant)
                if (next.notes.isNotBlank()) Text(next.notes, fontSize = 12.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
            if (progress == null && !always) IconButton(onClick = { Updater.dismiss() }) { Icon(Icons.Rounded.Close, "Dismiss", tint = cs.onSurface) }
        }
        if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(end = 12.dp, top = 8.dp).height(3.dp))
    }
}
