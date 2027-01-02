package com.music.bitchord.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Audiomix: bringing music in from elsewhere — the liked songs kept by other YouTube Music apps
 * (Metrolist, InnerTune, OuterTune, ViMusic and their kin) in their backups.
 *
 * [save] and [like] are wired by the activity to the view model, so what comes
 * in lands as ordinary playlists and likes on the signed-in account.
 */
object AudiomixSync {
    /** Saves a playlist: to YouTube Music when signed in, otherwise on the phone. */
    var save: ((title: String, songs: List<Song>) -> Unit)? = null

    /** Likes one song on the YouTube Music account. */
    var like: ((videoId: String) -> Unit)? = null

    /** Opens the Spotify page. */
    var openSpotify: (() -> Unit)? = null

    /**
     * Reads the liked songs out of another YouTube Music app's backup (a zip
     * holding its song.db, or the .db itself), and likes each one here.
     * Returns the songs found.
     */
    suspend fun importLikedFromBackup(context: Context, uri: Uri): Brought = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "audiomix-import").apply { deleteRecursively(); mkdirs() }
        val db = File(dir, "import.db")
        var json: String? = null
        context.contentResolver.openInputStream(uri)?.use { raw ->
            val buffered = raw.buffered()
            buffered.mark(4)
            val head = ByteArray(2)
            buffered.read(head)
            buffered.reset()
            if (head[0] == '{'.code.toByte()) {
                // An Audiomix or BitChord backup: its months are merged in.
                json = buffered.readBytes().decodeToString()
            } else if (head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) {
                // A zip: the databases inside it, each with the log beside it where there is one.
                ZipInputStream(buffered).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val name = entry.name.substringAfterLast('/')
                        val wanted = name.endsWith(".db") || name.endsWith(".db-wal") || (name.isNotEmpty() && !name.contains('.'))
                        if (!entry.isDirectory && wanted) File(dir, name).outputStream().use { zip.copyTo(it) }
                    }
                }
                dir.listFiles()?.filterNot { it.name.endsWith("-wal") }?.maxByOrNull { it.length() }?.let { best ->
                    File(dir, best.name + "-wal").renameTo(File(dir, "import.db-wal"))
                    best.renameTo(db)
                }
            } else {
                db.outputStream().use { buffered.copyTo(it) }
            }
        }
        json?.let { text ->
            val months = com.music.bitchord.data.stats.OtherApps.months(text) ?: error("Not a backup")
            dir.deleteRecursively()
            return@withContext Brought(emptyList(), 0, com.music.bitchord.data.stats.ListeningStats.mergeAll(months))
        }
        if (!db.exists()) return@withContext Brought(emptyList(), 0, 0)
        var heard = 0
        val songs = ArrayList<Song>()
        SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READWRITE).use { sql ->
            heard = com.music.bitchord.data.stats.ListeningStats.addPlays(com.music.bitchord.data.stats.OtherApps.plays(sql))
            val tables = sql.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            }
            val table = listOf("song", "Song", "songs").firstOrNull { it in tables } ?: return@use
            val cols = sql.rawQuery("PRAGMA table_info($table)", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(1)) }
            }
            val likedCol = listOf("liked", "isLiked", "likedAt", "likedDate", "inLibrary").firstOrNull { it in cols }
                ?: return@use
            val thumbCol = listOf("thumbnailUrl", "thumbnail", "artworkUrl").firstOrNull { it in cols }
            val artistInline = listOf("artistsText", "artist", "artistName").firstOrNull { it in cols }
            val hasMap = "song_artist_map" in tables && "artist" in tables
            val artistExpr = when {
                artistInline != null -> "s.$artistInline"
                hasMap -> "(SELECT group_concat(a.name, ', ') FROM song_artist_map m JOIN artist a ON a.id = m.artistId WHERE m.songId = s.id)"
                else -> "''"
            }
            val likedWhere = if (likedCol == "liked" || likedCol == "isLiked") "s.$likedCol = 1" else "s.$likedCol IS NOT NULL"
            val q = "SELECT s.id, s.title, $artistExpr, ${thumbCol?.let { "s.$it" } ?: "NULL"} FROM $table s WHERE $likedWhere"
            sql.rawQuery(q, null).use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    if (id.length != 11) continue // only YouTube video ids
                    songs += Song(
                        videoId = id,
                        title = c.getString(1).orEmpty(),
                        artist = c.getString(2).orEmpty(),
                        thumbnailUrl = c.getString(3),
                    )
                }
            }
        }
        dir.deleteRecursively()
        val found = songs.distinctBy { it.videoId }
        if (found.isNotEmpty()) withContext(Dispatchers.Main) {
            save?.invoke("Liked from other apps", found)
            found.forEach { like?.invoke(it.videoId) }
        }
        Brought(found, heard, 0)
    }

    /** What a file from another app brought in. */
    class Brought(val songs: List<Song>, val plays: Int, val months: Int)
}
