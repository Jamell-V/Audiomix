package com.music.bitchord.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Audiomix: bringing music in from elsewhere — the liked songs kept by other YouTube Music apps
 * (Prism, Metrolist, InnerTune, OuterTune, ViMusic, BitChord and their kin) in their backups.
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

    /** What came out of a backup. [liked] is false for one that keeps no likes. */
    data class Imported(val songs: List<Song>, val liked: Boolean)

    /**
     * Reads the liked songs out of another app's backup and likes each one here:
     * Prism, Metrolist, InnerTune, OuterTune (a zip holding its database), or
     * ViMusic and its kin (the database itself). BitChord's backup is a JSON
     * file with listening history but no likes, so its most played songs come in
     * as a playlist instead, without being liked.
     */
    suspend fun importLikedFromBackup(context: Context, uri: Uri): Imported = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "audiomix-import").apply { deleteRecursively(); mkdirs() }
        try {
            val file = File(dir, "picked")
            context.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
                ?: error("Couldn't open that file")
            val head = ByteArray(2)
            file.inputStream().use { it.read(head) }
            val found = when {
                head[0] == '{'.code.toByte() -> Imported(mostPlayed(file.readText()), liked = false)
                head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() -> Imported(likedIn(unzip(file, dir)), liked = true)
                else -> Imported(likedIn(file), liked = true)
            }
            if (found.songs.isNotEmpty()) withContext(Dispatchers.Main) {
                if (found.liked) {
                    save?.invoke("Liked from other apps", found.songs)
                    // Oldest first, so that the newest like ends up on top.
                    found.songs.asReversed().forEach { like?.invoke(it.videoId) }
                } else {
                    save?.invoke("Most played on BitChord", found.songs)
                }
            }
            found
        } finally {
            dir.deleteRecursively()
        }
    }

    /**
     * The database inside a backup zip, with its write-ahead log beside it: the
     * newest likes can still be in the log, not yet in the database itself.
     */
    private fun unzip(zipFile: File, dir: File): File {
        val out = File(dir, "zip").apply { mkdirs() }
        ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.substringAfterLast('/')
                if (!entry.isDirectory && (name.endsWith(".db") || name.endsWith(".db-wal") || !name.contains('.'))) {
                    File(out, name).outputStream().use { zip.copyTo(it) }
                }
            }
        }
        // The song database by name; failing that, the largest one there.
        val bases = out.listFiles().orEmpty().filterNot { it.name.endsWith("-wal") }
        return listOf("song.db", "prism.db").firstNotNullOfOrNull { name -> bases.firstOrNull { it.name == name } }
            ?: bases.maxByOrNull { it.length() }
            ?: error("No database in that file")
    }

    private fun likedIn(db: File): List<Song> {
        val songs = ArrayList<Song>()
        // Opened for writing so that SQLite takes in the log; it is only a copy.
        SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READWRITE).use { sql ->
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
            val newest = listOf("likedAt", "likedDate").firstOrNull { it in cols }?.let { " ORDER BY s.$it DESC" }.orEmpty()
            val q = "SELECT s.id, s.title, $artistExpr, ${thumbCol?.let { "s.$it" } ?: "NULL"} FROM $table s WHERE $likedWhere$newest"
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
        return songs.distinctBy { it.videoId }
    }

    /** The songs played most in a BitChord backup, most played first. */
    private fun mostPlayed(text: String): List<Song> {
        val months = JSONObject(text).optJSONArray("listening") ?: return emptyList()
        val plays = HashMap<String, Int>()
        val songs = HashMap<String, Song>()
        for (m in 0 until months.length()) {
            val tracks = months.getJSONObject(m).optJSONArray("tracks") ?: continue
            for (i in 0 until tracks.length()) {
                val track = tracks.getJSONObject(i)
                val id = track.optString("id")
                if (id.length != 11) continue
                plays[id] = (plays[id] ?: 0) + track.optInt("plays")
                songs[id] = Song(
                    videoId = id,
                    title = track.optString("title"),
                    artist = track.optString("artist"),
                    thumbnailUrl = track.optString("art").takeIf { it.isNotBlank() && it != "null" },
                )
            }
        }
        return plays.entries.sortedByDescending { it.value }.take(200).mapNotNull { songs[it.key] }
    }
}
