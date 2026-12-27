package com.music.bitchord.data.stats

import com.music.bitchord.data.LikeState
import com.music.bitchord.data.OfficialArt
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.spotify.LocalPlaylistStore
import com.music.bitchord.download.Downloads
import com.music.bitchord.ui.home.Loved
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Audiomix: the learning side of every suggestion.
 *
 * Two things are kept apart. What the listener already *has* (played, skipped, liked,
 * saved, downloaded or put in a playlist) is never suggested as new. What they *like*
 * is learned from the same songs, afresh each time, so it moves as their listening does.
 *
 * It moves slowly. Each day's listening fades with age, on two clocks: a short one
 * (two weeks) for what they are into now and a long one (four months) for who they are.
 * The long one carries more, so one evening of something new adds to their taste
 * without replacing it, and a style they stay with takes over gradually.
 */
object NewToYou {

    class Index(
        val ids: Set<String>,
        val keys: Set<String>,
        /** Lead artist (lower case) to affinity, 0..1. */
        val artists: Map<String, Double>,
        /** The songs that describe the listener now, with their weights, heaviest first. */
        val seeds: List<Pair<Song, Double>>,
    )

    @Volatile private var cached: Pair<Long, Index>? = null
    private const val FRESH_MS = 60_000L

    /** Forget the cached index, after a play has been recorded. */
    fun invalidate() { cached = null }

    private class Heard(val song: Song) {
        var recent = 0.0
        var long = 0.0
    }

    suspend fun index(): Index = withContext(Dispatchers.IO) {
        cached?.takeIf { System.currentTimeMillis() - it.first < FRESH_MS }?.second?.let { return@withContext it }
        val today = LocalDate.now()
        val history = HashMap<String, Heard>()
        ListeningStats.everyTrack().forEach { t ->
            val h = history.getOrPut(t.id) { Heard(Song(t.id, t.title, t.artist, t.art, null)) }
            fun add(age: Long, plays: Int, ms: Long) {
                val v = plays + ms / 240_000.0
                val days = age.coerceAtLeast(0).toDouble()
                h.recent += v * 0.5.pow(days / 14.0)
                h.long += v * 0.5.pow(days / 120.0)
            }
            if (t.days.isEmpty()) {
                add((System.currentTimeMillis() - t.last) / 86_400_000L, t.plays, t.ms)
            } else {
                t.days.forEach { (day, s) ->
                    val date = runCatching { LocalDate.parse(day) }.getOrNull() ?: return@forEach
                    add(ChronoUnit.DAYS.between(date, today), s.plays, s.ms)
                }
            }
        }

        // Everything they already have, wherever it is kept.
        val liked = (Loved.liked).distinctBy { it.videoId }
        val downloaded = Downloads.savedSongs()
        val inPlaylists = LocalPlaylistStore.playlists.value.flatMap { it.songs }
        val owned = liked + downloaded + inPlaylists + Loved.episodes + Loved.books

        val ids = HashSet<String>()
        val keys = HashSet<String>()
        history.values.forEach { ids += it.song.videoId; keys += key(it.song) }
        owned.forEach { ids += it.videoId; keys += key(it) }
        ids += TasteMemory.knownIds()
        ids += TasteMemory.savedIds()
        keys += TasteMemory.savedKeys()
        ids += Downloads.saved.value.keys
        ids += LikeState.overrides.value.filterValues { it == LikeStatus.LIKE }.keys

        // Taste is learned from music only: not from podcasts or books.
        fun music(s: Song) = !s.videoId.startsWith("http") && OfficialArt.longForm[s.videoId] == null
        val likedIds = liked.mapTo(HashSet()) { it.videoId }
        val savedIds = downloaded.mapTo(HashSet()) { it.videoId }
        val listIds = inPlaylists.mapTo(HashSet()) { it.videoId }
        val played = history.values.filter { music(it.song) }
        val recentAll = played.sumOf { it.recent }.coerceAtLeast(1e-9)
        val longAll = played.sumOf { it.long }.coerceAtLeast(1e-9)
        val weights = LinkedHashMap<String, Pair<Song, Double>>()
        played.forEach { h ->
            val id = h.song.videoId
            var w = 0.4 * h.recent / recentAll + 0.6 * h.long / longAll
            if (id in likedIds) w *= 1.6
            if (id in savedIds) w *= 1.3
            if (id in listIds) w *= 1.2
            w *= 1.0 + 0.15 * TasteMemory.finishes(id).coerceAtMost(8)
            w /= 1.0 + TasteMemory.skips(id)
            if (TasteMemory.skips(id) < 3 && w > 0.0) weights[id] = h.song to w
        }
        // Liked and downloaded songs not played here still say something about them.
        val quiet = (liked + downloaded + inPlaylists).filter { music(it) && it.videoId !in weights }.distinctBy { it.videoId }
        val share = if (weights.isEmpty()) 1.0 else 0.25 * weights.values.sumOf { it.second }
        quiet.forEach { weights[it.videoId] = it to share / quiet.size }

        val byArtist = HashMap<String, Double>()
        weights.values.forEach { (song, w) -> TasteMemory.artistKey(song)?.let { byArtist.merge(it, w, Double::plus) } }
        val top = byArtist.values.maxOrNull()?.coerceAtLeast(1e-9) ?: 1.0
        val artists = byArtist.mapValues { it.value / top }

        Index(ids, keys, artists, weights.values.sortedByDescending { it.second })
            .also { cached = System.currentTimeMillis() to it }
    }

    fun isHeard(s: Song, idx: Index): Boolean = s.videoId in idx.ids || key(s) in idx.keys

    /** How much the listener leans to this song's artist, 0..1, less for artists they keep skipping. */
    fun affinity(s: Song, idx: Index): Double =
        sqrt(idx.artists[TasteMemory.artistKey(s)] ?: 0.0) - 0.2 * TasteMemory.artistSkips(s).coerceAtMost(4)

    /**
     * The songs in [candidates] this listener does not have, best for their taste first.
     * The station's own order counts most (it keeps the queue in the style being played);
     * turning up in several stations and coming from an artist they lean to lift a song.
     */
    fun rank(candidates: List<Song>, idx: Index): List<Song> {
        val n = candidates.size.coerceAtLeast(1)
        val times = candidates.groupingBy { it.videoId }.eachCount()
        return candidates.asSequence()
            .distinctBy { it.videoId }
            .filterNot { isHeard(it, idx) }
            .filter { TasteMemory.skips(it.videoId) == 0 }
            .mapIndexed { i, s ->
                val score = 1.0 - i.toDouble() / n + 0.35 * ((times[s.videoId] ?: 1) - 1) + 0.6 * affinity(s, idx)
                s to score
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinctBy(::key)
            .toList()
    }

    fun key(s: Song): String =
        s.title.lowercase().replace(Regex("""\s*[(\[].*?[)\]]"""), "").replace(Regex("""[^\p{L}\p{N}]"""), "") +
            "|" + (TasteMemory.artistKey(s) ?: "")
}
