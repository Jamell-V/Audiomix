package com.music.bitchord.data

import com.music.bitchord.data.model.Song
import kotlin.math.abs

/**
 * Audiomix: which upload is a song's official music video, if any. Adapted from
 * Prism's MusicVideoMatch (github.com/Yigder/Prism, GPL-3.0): the artist's own
 * channel or their record label, and never a lyric video, karaoke, fan upload,
 * remix or audio-only copy. Better no video than the wrong one.
 */
object MusicVideoMatch {
    fun pick(song: Song, videos: List<Song>): Song? {
        val artists = names(song).map(::norm).filter { it.isNotBlank() }
        if (norm(song.title).isBlank() || artists.isEmpty()) return null
        val songWords = song.title.lowercase()
        val length = seconds(song)
        val artistIds = (song.artists.mapNotNull { it.browseId } + listOfNotNull(song.artistId)).toSet()
        return videos.firstOrNull { v ->
            val ids = v.artists.mapNotNull { it.browseId } + listOfNotNull(v.artistId)
            val own = ids.any { it in artistIds } || ownChannel(v, artists)
            sameTitle(song, v) &&
                !has(NEVER, v.title.lowercase(), songWords) &&
                !has(OTHER_TAKE, v.title.lowercase(), songWords) &&
                (own || (!has(NEVER, channels(v), songWords) && byLabel(v, artists))) &&
                (length == 0 || seconds(v) == 0 || abs(seconds(v) - length) <= LOOSE_S)
        }
    }

    /**
     * When there is no official video: the same song by the same artist, from anyone, so that it
     * still has a picture. Never lyrics, karaoke, covers or remixes.
     */
    fun fallback(song: Song, videos: List<Song>): Song? {
        val artists = names(song).map(::norm).filter { it.isNotBlank() }
        if (norm(song.title).isBlank() || artists.isEmpty()) return null
        val songWords = song.title.lowercase()
        val length = seconds(song)
        val never = NEVER.filterNot { it.pattern.contains("visualizer") }
        return videos.firstOrNull { v ->
            val byArtist = ownChannel(v, artists) || artists.any { norm(v.title).contains(it) || norm(v.artist).contains(it) }
            byArtist && sameTitle(song, v) &&
                !has(never, v.title.lowercase(), songWords) &&
                !has(never, channels(v), songWords) &&
                !has(OTHER_TAKE, v.title.lowercase(), songWords) &&
                (length == 0 || seconds(v) == 0 || abs(seconds(v) - length) <= LOOSE_S)
        }
    }

    /**
     * Whether a video being played as a song is a lyric video or a fan's copy,
     * whose picture is not to be shown.
     */
    fun unofficialPicture(video: Song): Boolean {
        val title = video.title.lowercase()
        if (NEVER.any { it.containsMatchIn(title) } || NEVER.any { it.containsMatchIn(channels(video)) }) return true
        if (OFFICIAL_VIDEO.containsMatchIn(title)) return false
        // "Artist - Title" posted by someone who is neither: a re-upload.
        val dash = video.title.indexOf(" - ")
        if (dash <= 0) return false
        val left = norm(video.title.substring(0, dash))
        val right = norm(video.title.substring(dash + 3))
        val posters = names(video).map { officialChannel(norm(it)) }.filter { it.length >= 2 }
        if (posters.isEmpty()) return false
        return posters.none { p -> p in LABELS || left.contains(p) || right.contains(p) }
    }

    /** The song a fan's "Artist - Title (Lyrics)" upload is of, to look for its official video. */
    fun songOf(video: Song): Song {
        val dash = video.title.indexOf(" - ")
        val artist = if (dash > 0) video.title.substring(0, dash).trim() else video.artist
        val title = (if (dash > 0) video.title.substring(dash + 3) else video.title)
            .replace(Regex("\\(.*?\\)|\\[.*?]|【.*?】"), " ").substringBefore(" | ")
            .replace(Regex("(?i)(?<![\\p{L}])(official|lyrics?|music video|video|audio|hd|4k)(?![\\p{L}])"), " ")
            .replace(Regex("\\s+"), " ").trim()
        return video.copy(title = title.ifBlank { video.title }, artist = artist, artists = emptyList(), artistId = null, isVideo = false, durationText = null)
    }

    private fun names(s: Song): List<String> =
        s.artists.map { it.name }.ifEmpty { s.artist.split(Regex(",|&| x |·|•")).map { it.trim() } }.filter { it.isNotBlank() }

    private fun channels(v: Song) = (names(v) + v.artist).joinToString(" ") { it.lowercase() }

    private fun seconds(s: Song): Int =
        s.durationText?.split(':')?.fold(0) { total, part -> total * 60 + (part.trim().toIntOrNull() ?: return 0) } ?: 0

    private fun has(words: List<Regex>, text: String, songWords: String) =
        words.any { it.containsMatchIn(text) && !it.containsMatchIn(songWords) }

    private fun ownChannel(v: Song, artists: List<String>) =
        (names(v) + v.artist).any { officialChannel(norm(it)).let { ch -> ch.isNotBlank() && ch in artists } }

    /** Posted by the artist's record label, naming the artist. */
    private fun byLabel(v: Song, artists: List<String>): Boolean {
        if (artists.none { norm(v.title).contains(it) }) return false
        return (names(v) + v.artist).any { name ->
            norm(name) in LABELS ||
                (LABEL_WORDS.containsMatchIn(name.lowercase()) && OFFICIAL_VIDEO.containsMatchIn(v.title.lowercase()))
        }
    }

    private fun sameTitle(song: Song, v: Song): Boolean {
        val want = core(song.title, emptyList())
        if (want.isBlank()) return false
        val all = (names(song) + names(v) + v.artist).map(::norm).filter { it.length >= 2 }
            .flatMap { listOf(it, officialChannel(it)) }.distinct().sortedByDescending { it.length }
        return core(v.title, all) == want
    }

    private fun core(title: String, names: List<String>): String {
        var t = title.lowercase()
            .replace(Regex("\\(.*?\\)|\\[.*?]|【.*?】"), " ")
            .substringBefore(" | ").substringBefore(" // ")
            .replace(Regex("\\s(ft\\.?|feat\\.?|featuring)\\s.*$"), " ")
            .replace(Regex("(?<![\\p{L}])(official|music|video|videoclip|clip|hd|4k|hq|remastered|remaster|visualizer|mv|m/v)(?![\\p{L}])"), " ")
        t = norm(t)
        for (n in names) if (t != n) t = t.replace(n, "")
        return t
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("\\(.*?\\)|\\[.*?]"), "").replace(Regex("[^\\p{L}\\p{N}]"), "")

    /** "NirvanaVEVO", "Official Billie Eilish" → the artist's own name, normalized. */
    private fun officialChannel(name: String): String {
        var n = name
        for (s in listOf("vevo", "official", "oficial", "officiel", "music", "tv", "channel", "topic")) n = n.removeSuffix(s)
        return n.removePrefix("official").ifBlank { name }
    }

    private fun words(vararg w: String) = w.map { Regex("(?<![\\p{L}\\p{N}])${Regex.escape(it)}(?![\\p{L}\\p{N}])") }

    private val NEVER = words(
        "lyric", "lyrics", "letra", "letras", "paroles", "testo", "traducida", "sub español", "karaoke", "instrumental",
        "reaction", "tutorial", "lesson", "guitar", "piano", "drum", "bass", "slowed", "sped up", "nightcore", "8d",
        "fan made", "fanmade", "remix", "official audio", "audio only", "visualizer", "bass boosted", "boosted", "reverb",
        "speed up", "1 hour", "10 hours", "loop", "mashup", "parody", "ai cover",
    )

    private val OTHER_TAKE = words("cover", "acoustic", "unplugged", "live", "en vivo", "ao vivo", "concert", "session")

    private val OFFICIAL_VIDEO = Regex("official\\s+(hd\\s+|4k\\s+)?(music\\s+)?video|official\\s+mv")

    private val LABEL_WORDS = Regex("(?<![\\p{L}])(records|recordings|music group|entertainment|label)(?![\\p{L}])")

    private val LABELS = setOf(
        "fueledbyramen", "atlanticrecords", "warnerrecords", "warnermusic", "elektrarecords", "roadrunnerrecords",
        "interscope", "interscoperecords", "republicrecords", "islandrecords", "defjam", "defjamrecordings",
        "capitolrecords", "columbiarecords", "epicrecords", "rcarecords", "sonymusic", "sonymusicentertainment",
        "universalmusicgroup", "emimusic", "parlophone", "parlophonerecords", "epitaphrecords", "riserecords",
        "spinninrecords", "monstercat", "ultramusic", "xlrecordings", "subpop", "dominorecordco", "4ad",
        "matadorrecords", "bigmachinerecords", "bigloudrecords", "rhinorecords", "motownrecords", "topdawgent",
        "xorecords", "glassnoterecords",
    )

    private const val LOOSE_S = 150
}
