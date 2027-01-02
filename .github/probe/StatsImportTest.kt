package com.music.bitchord

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Looper
import com.music.bitchord.data.AudiomixSync
import com.music.bitchord.data.stats.ListeningStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StatsImportTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val now = System.currentTimeMillis()

    private fun db(name: String, vararg sql: String): File {
        val f = File(context.cacheDir, name).apply { delete() }
        SQLiteDatabase.openOrCreateDatabase(f, null).use { d -> sql.forEach { d.execSQL(it) } }
        return f
    }

    private fun zip(name: String, vararg files: Pair<String, ByteArray>): File {
        val f = File(context.cacheDir, name)
        ZipOutputStream(f.outputStream()).use { z -> files.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return f
    }

    private fun <T> off(block: suspend () -> T): T {
        var out: Result<T>? = null
        val t = Thread { out = runCatching { runBlocking(Dispatchers.Default) { block() } } }.apply { start() }
        while (t.isAlive) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
        return out!!.getOrThrow()
    }

    private fun bring(f: File) = off { AudiomixSync.importLikedFromBackup(context, Uri.fromFile(f)) }
    private fun totals() = off { ListeningStats.exportAll() }.let { all ->
        all.sumOf { b -> b.tracks.sumOf { it.ms } } to all.sumOf { b -> b.tracks.sumOf { it.plays } }
    }

    @Test
    fun everyKind() {
        ListeningStats.init(context)
        val prism = db(
            "p.db",
            "CREATE TABLE songs(id TEXT, title TEXT, artistName TEXT, thumbnail TEXT, liked INTEGER)",
            "CREATE TABLE play_events(id INTEGER, songId TEXT, timestamp INTEGER, playedMs INTEGER)",
            "INSERT INTO songs VALUES('aaaaaaaaaaa','One','Band','https://x/a.jpg',1)",
            "INSERT INTO play_events VALUES(1,'aaaaaaaaaaa',$now,60000)",
            "INSERT INTO play_events VALUES(2,'aaaaaaaaaaa',${now - 40L * 86_400_000},90000)",
        )
        val prismZip = zip("prism.zip", "prism-backup.json" to "{}".toByteArray(), "databases/prism.db" to prism.readBytes())
        var got = bring(prismZip)
        println("prism songs=${got.songs.size} plays=${got.plays}")
        assertEquals(1, got.songs.size); assertEquals(2, got.plays)
        assertEquals(150_000L to 2, totals())
        got = bring(prismZip)
        assertEquals("again counts nothing", 0, got.plays)
        assertEquals(150_000L to 2, totals())

        val metro = db(
            "m.db",
            "CREATE TABLE song(id TEXT, title TEXT, thumbnailUrl TEXT, liked INTEGER)",
            "CREATE TABLE artist(id TEXT, name TEXT)",
            "CREATE TABLE song_artist_map(songId TEXT, artistId TEXT)",
            "CREATE TABLE event(id INTEGER, songId TEXT, timestamp INTEGER, playTime INTEGER)",
            "INSERT INTO song VALUES('bbbbbbbbbbb','Two',NULL,1)",
            "INSERT INTO artist VALUES('x','Singer')",
            "INSERT INTO song_artist_map VALUES('bbbbbbbbbbb','x')",
            "INSERT INTO event VALUES(1,'bbbbbbbbbbb',$now,45000)",
        )
        got = bring(zip("metro.backup", "settings.preferences_pb" to ByteArray(10), "song.db" to metro.readBytes()))
        println("metrolist songs=${got.songs.size} plays=${got.plays}")
        assertEquals(1, got.songs.size); assertEquals(1, got.plays)
        assertEquals(195_000L to 3, totals())

        val json = """{"app":"bitchord","version":1,"listening":[{"month":"2025-03","tracks":[{"id":"ccccccccccc","title":"Three","artist":"Choir","ms":500000,"plays":4}],"artists":[{"name":"Choir","ms":500000,"plays":4}]}]}"""
        val file = File(context.cacheDir, "b.json").apply { writeText(json) }
        got = bring(file)
        println("bitchord months=${got.months}")
        assertEquals(1, got.months)
        assertEquals(695_000L to 7, totals())
        bring(file)
        assertEquals("again counts nothing", 695_000L to 7, totals())
    }
}
