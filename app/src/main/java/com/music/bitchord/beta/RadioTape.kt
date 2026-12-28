package com.music.bitchord.beta

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.music.bitchord.data.Http
import okhttp3.Call
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile

/**
 * What a station has sent since it was tuned in, kept on the phone so it can be wound back.
 * The station is read here, its song titles are taken out, and the player plays from what is kept.
 */
object RadioTape {
    private const val PIECE = 2L * 1024 * 1024

    /** About an hour at 128 kbit/s; older than that is let go. */
    private const val PIECES = 30

    /** Stops taking the station in once nothing has played from it for this long. */
    private const val IDLE_MS = 20 * 60_000L

    private var folder: File? = null

    @Volatile
    var now: Tape? = null
        private set

    /** Where the next opening should start, when the listener has wound to a spot. */
    @Volatile
    private var wanted: Long? = null

    /** Where the player's current reading began. */
    @Volatile
    private var began = 0L

    fun init(context: Context) {
        folder = File(context.cacheDir, "radio_tape").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    class Tape(val url: String, private val dir: File) {
        private val lock = Object()
        private var total = 0L
        private var kept = 0L
        private val times = ArrayList<Pair<Long, Long>>()
        private val titles = ArrayList<Pair<Long, String>>()

        @Volatile
        var closed = false
            private set

        @Volatile
        var type = "audio/mpeg"
            private set

        @Volatile
        private var failed: IOException? = null

        @Volatile
        private var touched = System.currentTimeMillis()
        private var call: Call? = null

        init {
            dir.mkdirs()
            Thread({ record() }, "radio-tape").start()
        }

        val size: Long get() = synchronized(lock) { total }
        val first: Long get() = synchronized(lock) { kept }
        val dead: Boolean get() = closed || failed != null

        private fun record() {
            var tries = 0
            while (!closed && tries < 4) {
                try {
                    val asked = Request.Builder().url(url).header("Icy-MetaData", "1").build()
                    val calling = Http.client.newCall(asked)
                    call = calling
                    calling.execute().use { answer ->
                        if (!answer.isSuccessful) throw IOException("Station answered ${answer.code}")
                        type = answer.header("Content-Type") ?: type
                        val every = answer.header("icy-metaint")?.toIntOrNull() ?: 0
                        val from = answer.body?.byteStream() ?: throw IOException("Nothing from the station")
                        val buffer = ByteArray(8 * 1024)
                        var audio = every
                        while (!closed) {
                            if (System.currentTimeMillis() - touched > IDLE_MS) {
                                close()
                                return
                            }
                            if (every > 0 && audio == 0) {
                                val blocks = from.read()
                                if (blocks < 0) break
                                val note = ByteArray(blocks * 16)
                                var got = 0
                                while (got < note.size) {
                                    val n = from.read(note, got, note.size - got)
                                    if (n < 0) break
                                    got += n
                                }
                                if (got > 0) named(String(note, 0, got, Charsets.UTF_8))
                                audio = every
                                continue
                            }
                            val n = from.read(buffer, 0, if (every > 0) minOf(buffer.size, audio) else buffer.size)
                            if (n < 0) break
                            add(buffer, n)
                            audio -= n
                            tries = 0
                        }
                    }
                } catch (e: IOException) {
                    if (closed) return
                    if (++tries >= 4) failed = e
                }
                if (!closed && failed == null) {
                    tries++
                    runCatching { Thread.sleep(700) }
                }
            }
            if (!closed && failed == null) failed = IOException("The station stopped sending")
            synchronized(lock) { lock.notifyAll() }
        }

        private fun named(note: String) {
            val title = note.substringAfter("StreamTitle='", "").substringBefore("';")
            synchronized(lock) {
                if (titles.lastOrNull()?.second != title) titles.add(total to title)
            }
        }

        private fun piece(index: Long) = File(dir, "p$index")

        private fun add(bytes: ByteArray, count: Int) {
            synchronized(lock) {
                if (closed) return
                val clock = System.currentTimeMillis()
                if (times.isEmpty() || clock - times.last().first >= 500) times.add(clock to total)
                var done = 0
                while (done < count) {
                    val room = (PIECE - total % PIECE).toInt()
                    val n = minOf(room, count - done)
                    RandomAccessFile(piece(total / PIECE), "rw").use {
                        it.seek(total % PIECE)
                        it.write(bytes, done, n)
                    }
                    total += n
                    done += n
                }
                while (total - kept > PIECE * PIECES) {
                    piece(kept / PIECE).delete()
                    kept += PIECE
                    while (times.size > 1 && times[1].second <= kept) times.removeAt(0)
                    while (titles.size > 1 && titles[1].first <= kept) titles.removeAt(0)
                }
                lock.notifyAll()
            }
        }

        /** Waits for bytes at [at] and copies some out. */
        fun read(at: Long, into: ByteArray, offset: Int, length: Int): Int {
            synchronized(lock) {
                while (at >= total) {
                    failed?.let { throw it }
                    if (closed) throw IOException("Station closed")
                    try {
                        lock.wait(500)
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw InterruptedIOException()
                    }
                }
                touched = System.currentTimeMillis()
                if (at < kept) throw IOException("That part is no longer kept")
                val n = minOf(length.toLong(), total - at, PIECE - at % PIECE).toInt()
                RandomAccessFile(piece(at / PIECE), "r").use {
                    it.seek(at % PIECE)
                    it.readFully(into, offset, n)
                }
                return n
            }
        }

        fun timeAt(at: Long): Long = synchronized(lock) {
            (times.lastOrNull { it.second <= at } ?: times.firstOrNull())?.first ?: System.currentTimeMillis()
        }

        fun placeAt(time: Long): Long = synchronized(lock) {
            maxOf(kept, times.firstOrNull { it.first >= time }?.second ?: total)
        }

        fun titleAt(at: Long): String = synchronized(lock) {
            (titles.lastOrNull { it.first <= at })?.second.orEmpty()
        }

        fun close() {
            closed = true
            call?.cancel()
            synchronized(lock) { lock.notifyAll() }
            dir.deleteRecursively()
        }
    }

    private var made = 0

    @Synchronized
    private fun tapeFor(url: String): Tape {
        now?.let { if (it.url == url && !it.dead) return it }
        now?.close()
        wanted = null
        val dir = File(folder ?: throw IOException("Radio isn't ready"), "s${++made}")
        return Tape(url, dir).also { now = it }
    }

    @Synchronized
    fun stop() {
        now?.close()
        now = null
        wanted = null
    }

    /** The clock time of what is being heard, [played] ms after the player began reading. */
    fun hearing(played: Long): Long = now?.let { it.timeAt(began) + played } ?: System.currentTimeMillis()

    fun titleHeard(played: Long): String = now?.let { it.titleAt(it.placeAt(hearing(played))) }.orEmpty()

    /** Sets where the player starts when it next opens: [fraction] of the way from the oldest kept to live. */
    fun wind(fraction: Float) {
        val tape = now ?: return
        wanted = if (fraction >= 0.97f) {
            tape.size
        } else {
            val oldest = tape.timeAt(tape.first)
            tape.placeAt(oldest + ((System.currentTimeMillis() - oldest) * fraction.coerceAtLeast(0f)).toLong())
        }
    }

    /** What the player reads a station through. */
    class Source : DataSource {
        private var tape: Tape? = null
        private var at = 0L
        private var uri: Uri? = null

        override fun addTransferListener(transferListener: TransferListener) = Unit

        override fun open(dataSpec: DataSpec): Long {
            uri = dataSpec.uri
            val on = tapeFor(dataSpec.uri.buildUpon().fragment(null).build().toString())
            tape = on
            if (dataSpec.position == 0L) {
                began = wanted ?: on.size
                wanted = null
            }
            at = maxOf(on.first, began + dataSpec.position)
            // Wait for the first sound, so a dead station is reported as one.
            val probe = ByteArray(1)
            on.read(at, probe, 0, 1)
            return C.LENGTH_UNSET.toLong()
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            val on = tape ?: return C.RESULT_END_OF_INPUT
            val n = on.read(at, buffer, offset, length)
            at += n
            return n
        }

        override fun getUri(): Uri? = uri

        override fun getResponseHeaders(): Map<String, List<String>> =
            tape?.let { mapOf("Content-Type" to listOf(it.type)) }.orEmpty()

        override fun close() {
            // The station stays on, so it can be wound back.
            tape = null
        }
    }
}
