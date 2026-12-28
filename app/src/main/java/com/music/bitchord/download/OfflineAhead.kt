package com.music.bitchord.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import com.music.bitchord.data.Http
import com.music.bitchord.data.OfficialArt
import com.music.bitchord.data.Podcasts
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.data.stats.NewToYou
import com.music.bitchord.playback.AudioCache
import com.music.bitchord.playback.NetworkTurn
import com.music.bitchord.ui.home.Loved
import com.music.bitchord.ui.home.OfflineShelf
import com.music.bitchord.ui.podcasts.Bells
import com.music.bitchord.ui.podcasts.PodcastNav
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Audiomix: songs, podcast episodes and book chapters are saved before they are
 * asked for, so there is something to play with no connection. What is coming up,
 * what was played lately, hearts, followed shows and a few new songs to the
 * listener's taste, in that order, on Wi-Fi only, inside [BUDGET].
 *
 * These are the app's own copies: they are not listed as downloads, and the
 * oldest that are no longer wanted make room for new ones.
 */
object OfflineAhead {
    private const val TAG = "OfflineAhead"
    private const val BUDGET = 2L * 1024 * 1024 * 1024
    private const val KEEP_FREE = 1024L * 1024 * 1024
    private const val LARGEST = 400L * 1024 * 1024
    private const val KBPS = 128
    private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{11}")

    @Volatile private var dir: File? = null
    @Volatile private var coming: List<Song> = emptyList()
    private val index = LinkedHashMap<String, Song>()
    private val running = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var started = false

    fun install(context: Context) {
        val app = context.applicationContext
        synchronized(this) {
            if (dir == null) {
                dir = File(app.noBackupFilesDir, "ahead").apply { mkdirs() }
                readIndex()
            }
        }
    }

    /** Keeps looking while the app is alive, and a few times a day when it isn't. */
    fun start(context: Context) {
        val app = context.applicationContext
        install(app)
        if (started) return
        started = true
        scope.launch {
            var ticks = 0
            while (true) {
                OfflineShelf.offline = AudioCache.isOffline()
                if (ticks % 10 == 0) OfflineShelf.songs = saved()
                // First look a little after opening, so it never competes with the first song.
                if (ticks % 120 == 4) launch { runCatching { sync(app) } }
                ticks++
                delay(5_000)
            }
        }
        runCatching {
            WorkManager.getInstance(app).enqueueUniquePeriodicWork(
                "offline_ahead", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<OfflineAheadWorker>(6, TimeUnit.HOURS)
                    .setConstraints(
                        Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresBatteryNotLow(true).build(),
                    ).build(),
            )
        }
    }

    private fun fileFor(id: String): File? = dir?.let { folder ->
        File(folder, MessageDigest.getInstance("SHA-1").digest(id.toByteArray()).joinToString("") { "%02x".format(it) })
    }

    /** The saved copy of [id], if there is a whole one. */
    fun uriOf(id: String): Uri? = fileFor(id)?.takeIf { it.isFile && it.length() > 0 }?.let(Uri::fromFile)

    fun has(id: String): Boolean =
        uriOf(id) != null || LikedSaves.uriOf(id) != null || Downloads.verifiedSavedUri(id) != null

    /** What is lined up to play: the first thing to save. */
    fun comingUp(context: Context, songs: List<Song>) {
        coming = songs.take(10)
        install(context)
        scope.launch { runCatching { sync(context.applicationContext) } }
    }

    /** Everything that can be played with no connection, newest first. */
    fun saved(): List<Song> {
        val ours = synchronized(index) { index.values.toList().asReversed() }.filter { uriOf(it.videoId) != null }
        return (ours + Downloads.savedSongs() + Loved.liked.filter { LikedSaves.uriOf(it.videoId) != null })
            .distinctBy { it.videoId }
    }

    /** What the saving is doing, in words, for Settings. */
    val status = kotlinx.coroutines.flow.MutableStateFlow("Starts shortly after you open the app")
    @Volatile private var lastProblem: String? = null

    // Any Wi-Fi counts: phones often mark a home or hotspot network as limited.
    private fun onWifi(context: Context): Boolean {
        if (AudioCache.isOffline()) return false
        val net = context.getSystemService(ConnectivityManager::class.java) ?: return false
        if (!net.isActiveNetworkMetered) return true
        return net.getNetworkCapabilities(net.activeNetwork)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    private fun tell(what: String) {
        val count = saved().size
        status.value = "$count saved. $what"
    }

    /** Saving at once, for the row in Settings. */
    fun syncNow(context: Context) {
        val app = context.applicationContext
        install(app)
        scope.launch { runCatching { sync(app) } }
    }

    suspend fun sync(context: Context) {
        install(context)
        if (!onWifi(context)) {
            tell("Waiting for Wi-Fi")
            return
        }
        if (!running.tryLock()) return
        lastProblem = null
        try {
            val keep = HashSet<String>()
            // Cheapest and surest first; suggestions and new episodes are only looked up if there's room.
            val lists: List<suspend () -> List<Song>> = listOf(
                { coming },
                { lately() },
                { Loved.episodes.take(20) },
                { nextInShows() },
                { Loved.books.take(5) },
                { followed() },
                { mostPlayed() },
                { fresh() },
            )
            for (list in lists) {
                val songs = runCatching { list() }.getOrElse { if (it is CancellationException) throw it else emptyList() }
                for (song in songs) {
                    if (!onWifi(context)) {
                        tell("Waiting for Wi-Fi")
                        return
                    }
                    keep += song.videoId
                    com.music.bitchord.ui.Calm.wait()
                    if (!has(song.videoId)) tell("Saving ${song.title}")
                    if (!save(context, song, keep)) {
                        tell("No room: keep at least 1 GB free on your phone")
                        return
                    }
                }
                OfflineShelf.songs = saved()
            }
            tell(lastProblem?.let { "Last problem: $it" } ?: "Up to date")
        } finally {
            running.unlock()
        }
    }

    private suspend fun everyTrack() = ListeningStats.everyTrack().sortedByDescending { it.last }.distinctBy { it.id }

    private suspend fun lately(): List<Song> = everyTrack().take(60).map { Song(it.id, it.title, it.artist, it.art, null) }

    private suspend fun mostPlayed(): List<Song> = ListeningStats.everyTrack()
        .groupBy { it.id }.values.sortedByDescending { list -> list.sumOf { it.plays } }.take(40)
        .map { it.first() }.map { Song(it.id, it.title, it.artist, it.art, null) }

    /** The episodes or chapters that follow where the listener got to. */
    private suspend fun nextInShows(): List<Song> {
        val recent = everyTrack().filter { it.id.startsWith("https://") || OfficialArt.longForm[it.id] != null }
            .distinctBy { it.artist }.take(5)
        return recent.filter { it.id.startsWith("https://") }.flatMap { t ->
            val song = Song(t.id, t.title, t.artist, t.art, null)
            runCatching { PodcastNav.after(song, listOf(song), 3) }.getOrDefault(emptyList())
        }
    }

    private suspend fun followed(): List<Song> = (Bells.shows + Loved.shows).distinctBy { it.id }.take(12).flatMap { show ->
        Podcasts.feed(show)?.episodes.orEmpty().take(2).map { e ->
            PodcastNav.owners[e.audio] = show
            Song(e.audio, e.title, show.title, show.art, null)
        }
    }

    /** New songs to their taste, so there is something unheard offline too. */
    private suspend fun fresh(): List<Song> {
        val taste = NewToYou.index()
        val found = taste.seeds.take(20).shuffled().take(4).flatMap { (seed, _) ->
            YtMusicRepository.radio(seed.videoId).getOrNull().orEmpty()
        }
        return NewToYou.rank(found, taste).take(30)
    }

    /** False when there is no room for more. */
    private suspend fun save(context: Context, song: Song, keep: Set<String>): Boolean = withContext(Dispatchers.IO) {
        val id = song.videoId
        // A live station has no end to save.
        if (com.music.bitchord.beta.Radio.isRadio(id)) return@withContext true
        val file = fileFor(id) ?: return@withContext false
        if (has(id)) {
            if (file.isFile) remember(song)
            return@withContext true
        }
        if (id in Downloads.active.value) return@withContext true
        // The one being heard is already being fetched by the player.
        if (id == NetworkTurn.playingId) return@withContext true
        NetworkTurn.wait()
        if (!roomFor(keep)) return@withContext false
        val part = File(file.path + ".part")
        try {
            if (id.startsWith("https://")) {
                val request = Request.Builder().url(id).header("User-Agent", "Audiomix").build()
                Http.client.newCall(request).execute().use { response ->
                    val body = response.body
                    check(response.isSuccessful && body != null) { "HTTP ${response.code}" }
                    check(body.contentLength() <= LARGEST) { "too large" }
                    val source = body.byteStream()
                    part.outputStream().use { sink ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            ensureActive()
                            val n = source.read(buffer)
                            if (n < 0) break
                            total += n
                            check(total <= LARGEST && onWifi(context)) { "stopped" }
                            NetworkTurn.block()
                            sink.write(buffer, 0, n)
                        }
                    }
                }
            } else if (YOUTUBE_ID.matches(id)) {
                val stream = StreamResolver.resolveForDownload(id, KBPS, false)
                part.outputStream().use { Downloader.fetch(id, stream, KBPS, false, NetworkTurn.behind(it)) { _, _ -> } }
            } else {
                return@withContext true
            }
            if (part.length() > 0 && part.renameTo(file)) {
                remember(song)
                cover(context, song)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastProblem = e.message?.take(90) ?: e.javaClass.simpleName
            TrackLog.d(TAG, "could not save $id: ${e.message}", about = id)
        } finally {
            part.delete()
        }
        true
    }

    private fun cover(context: Context, song: Song) {
        val art = song.thumbnailUrl ?: return
        SingletonImageLoader.get(context).enqueue(ImageRequest.Builder(context).data(art.artworkAt(544)).build())
    }

    /** Makes room by dropping the oldest copies that are no longer wanted. */
    private fun roomFor(keep: Set<String>): Boolean {
        val folder = dir ?: return false
        fun full() = folder.listFiles().orEmpty().sumOf { it.length() } >= BUDGET || folder.usableSpace < KEEP_FREE
        if (!full()) return true
        val old = synchronized(index) { index.keys.filter { it !in keep } }
        for (id in old) {
            fileFor(id)?.delete()
            synchronized(index) { index.remove(id) }
            if (!full()) break
        }
        writeIndex()
        return !full()
    }

    private fun remember(song: Song) {
        synchronized(index) {
            if (song.videoId in index) return
            index[song.videoId] = song
        }
        writeIndex()
    }

    private fun readIndex() {
        val file = File(dir ?: return, "index.json")
        runCatching {
            val rows = JSONArray(file.readText())
            synchronized(index) {
                for (i in 0 until rows.length()) {
                    val o = rows.getJSONObject(i)
                    val song = Song(
                        o.getString("id"), o.getString("title"), o.getString("artist"),
                        o.optString("art").ifEmpty { null }, o.optString("length").ifEmpty { null },
                    )
                    index[song.videoId] = song
                }
            }
        }
    }

    private fun writeIndex() {
        val folder = dir ?: return
        val rows = JSONArray()
        synchronized(index) {
            index.values.forEach {
                rows.put(
                    JSONObject().put("id", it.videoId).put("title", it.title).put("artist", it.artist)
                        .put("art", it.thumbnailUrl ?: "").put("length", it.durationText ?: ""),
                )
            }
            runCatching { File(folder, "index.json").writeText(rows.toString()) }
        }
    }
}

class OfflineAheadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { OfflineAhead.sync(applicationContext) }
        return Result.success()
    }
}
