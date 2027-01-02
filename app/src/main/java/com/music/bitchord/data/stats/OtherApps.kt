package com.music.bitchord.data.stats

import android.database.sqlite.SQLiteDatabase
import com.music.bitchord.data.model.Song
import kotlinx.serialization.json.Json
import java.time.ZoneId

/**
 * Listening history kept by other YouTube Music apps, read from their backups: Prism
 * (songs, play_events), Metrolist, InnerTune and OuterTune (song, event) and ViMusic (Song, Event).
 */
object OtherApps {

    fun plays(db: SQLiteDatabase): List<ListeningStats.Played> {
        val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type IN ('table','view')", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        val out = ArrayList<ListeningStats.Played>()
        fun read(query: String, localTime: Boolean = false) {
            val zone = ZoneId.systemDefault()
            runCatching {
                db.rawQuery(query, null).use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue
                        if (id.length != 11) continue // only YouTube video ids
                        var at = c.getLong(4)
                        // Some keep the wall-clock time as though it were UTC.
                        if (localTime) at -= zone.rules.getOffset(java.time.Instant.ofEpochMilli(at)).totalSeconds * 1000L
                        out += ListeningStats.Played(
                            Song(videoId = id, title = c.getString(1).orEmpty(), artist = c.getString(2).orEmpty(), thumbnailUrl = c.getString(3)),
                            at, c.getLong(5),
                        )
                    }
                }
            }
        }
        if ("play_events" in tables && "songs" in tables) {
            read("SELECT s.id, s.title, s.artistName, s.thumbnail, e.timestamp, e.playedMs FROM play_events e JOIN songs s ON s.id = e.songId")
            if ("imported_plays" in tables) {
                read("SELECT s.id, s.title, s.artistName, s.thumbnail, e.timestamp, e.playedMs FROM imported_plays e JOIN songs s ON s.id = e.matchedId")
            }
        } else if ("event" in tables && "song" in tables) {
            val artist = "(SELECT group_concat(a.name, ', ') FROM song_artist_map m JOIN artist a ON a.id = m.artistId WHERE m.songId = s.id)"
            read("SELECT s.id, s.title, $artist, s.thumbnailUrl, e.timestamp, e.playTime FROM event e JOIN song s ON s.id = e.songId", localTime = true)
        } else if ("Event" in tables && "Song" in tables) {
            read("SELECT s.id, s.title, s.artistsText, s.thumbnailUrl, e.timestamp, e.playTime FROM Event e JOIN Song s ON s.id = e.songId")
        }
        return out
    }

    /** The months in an Audiomix or BitChord backup, or null when [text] is not one. */
    fun months(text: String): List<StoredBucket>? = runCatching {
        Json { ignoreUnknownKeys = true }.decodeFromString(Backup.BackupFile.serializer(), text)
    }.getOrNull()?.listening?.takeIf { it.isNotEmpty() }
}
