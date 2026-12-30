package com.music.bitchord.playback

import com.music.bitchord.data.LongForm
import com.music.bitchord.data.OfficialArt
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.listentogether.ListenTogether
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.TrackMatcher
import com.music.bitchord.ui.podcasts.PodcastNav
import com.music.bitchord.playback.QueueCoordinator.asQueueEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll

/** Most AutoPlay-suggested tracks kept queued ahead of the current one at once. */
const val MAX_QUEUED_AUTOPLAY = 10

/**
 * Whether AutoPlay is on for the music this device is playing.
 *
 * In a party it is the party's setting and not this phone's: AutoPlay is shared
 * there, so one member's preference cannot be what decides. [localPreference] is
 * `AppSettings.autoplay` and applies everywhere else.
 *
 * Shared by the playback service and by every surface that draws the toggle,
 * because they went their own ways once and the result was a button that lied:
 * the player read the local preference while the service obeyed the party's, so
 * a listener could sit under "AutoPlay on" getting no suggestions at all, press
 * it, and watch the label stay exactly as it was.
 */
fun autoplayEnabledFor(party: ListenTogether.State, localPreference: Boolean): Boolean =
    if (party.inParty) party.playback.autoplayEnabled else localPreference

/**
 * The one device in a party that tops the queue up, or null if there is none.
 *
 * Everybody runs this over the same membership and gets the same answer, which
 * is what stops five phones appending five different sets of suggestions to one
 * queue. The host supplies while it is connected; otherwise the lowest member id
 * takes over, chosen for being stable rather than for meaning anything.
 *
 * Except in a party locked to its host, where there is no stand-in. The server
 * refuses a `queueAdd` from a listener outright — `host_only`, whatever the
 * listener believes it is doing — so electing one produced a control that was
 * always refused, an error on that listener's phone and suggestions for nobody.
 * Returning null instead lets AutoPlay wait for the host, which is what the
 * party's own policy already says should happen.
 */
fun autoplaySupplierId(party: ListenTogether.State): String? {
    if (!party.inParty) return null
    val host = party.members.firstOrNull { it.isHost && it.connected }?.memberId
    if (party.hostOnlyControl) return host
    return host ?: party.members.asSequence()
        .filter { it.connected }
        .minByOrNull { it.memberId }
        ?.memberId
}

/**
 * Whether AutoPlay should forget its last seed and try the current track again.
 *
 * A completed load normally leaves its seed behind to de-duplicate the several
 * player callbacks caused by one queue edit. If that edit leaves the current
 * track with nothing after it, however, the seed is no longer useful: keeping
 * it would make an enabled AutoPlay queue stay empty forever.
 */
fun autoplayQueueNeedsRefresh(
    enabled: Boolean,
    repeatAll: Boolean,
    currentIndex: Int,
    itemCount: Int,
    loadInProgress: Boolean,
): Boolean = enabled &&
    !repeatAll &&
    !loadInProgress &&
    currentIndex >= 0 &&
    currentIndex == itemCount - 1

/**
 * Finds the YouTube id that should seed AutoPlay for a song. Module tracks do not
 * carry YouTube ids, so they are matched on YouTube before the radio request.
 */
suspend fun youtubeSeedFor(song: Song): String? {
    if (SourceRegistry.parseTrackKey(song.videoId) == null) return song.videoId
    val target = TrackMatcher.targetOf(song)
    val query = TrackMatcher.queries(target).firstOrNull() ?: return null
    return YtMusicRepository.search(query, SearchFilter.SONGS)
        .getOrNull()
        ?.filterIsInstance<SearchResult.Track>()
        ?.map { it.song }
        ?.let { TrackMatcher.best(it, target) }
        ?.videoId
}

/**
 * Loads, de-duplicates and resolves one AutoPlay batch. The playback service is
 * the only caller for the AutoPlay toggle; the player UI's explicit radio start
 * uses this same helper for its initial station batch.
 */
suspend fun loadAutoplayTracks(
    existing: List<Song>,
    seedSong: Song,
    limit: Int = MAX_QUEUED_AUTOPLAY,
): Result<List<Song>> {
    // A podcast, a book or a long talk goes on with more of the same, never with music.
    longFormNext(existing, seedSong, limit)?.let { next ->
        return next.map { found ->
            found.map {
                it.copy(
                    playbackSource = seedSong.playbackSource,
                    playbackSourceType = seedSong.playbackSourceType,
                    playbackSourceId = seedSong.playbackSourceId,
                ).asQueueEntry(QueueTier.AUTOPLAY)
            }
        }
    }
    val seed = youtubeSeedFor(seedSong) ?: return Result.success(emptyList())
    // A music video plays on with music videos, as YouTube Music does — unless
    // they would only be converted again, when the station's songs are the answer.
    val videos = seedSong.isVideo && seed == seedSong.videoId && !MusicOnlyPlayback.isActive()
    var related = YtMusicRepository.radio(seed, preferVideo = videos).getOrElse { return Result.failure(it) }
    // Audiomix: only songs this listener has never heard, picked by their taste. When
    // the station runs short of new ones, dig one step further: the stations of the best
    // new finds. If nothing at all is new, the station plays as it is, so music never stops.
    if (com.music.bitchord.ui.Customize.newOnlyRadio.value == 0) {
        runCatching {
            val idx = com.music.bitchord.data.stats.NewToYou.index()
            val queued = existing.map { it.videoId }.toHashSet()
            var fresh = com.music.bitchord.data.stats.NewToYou.rank(related, idx).filter { it.videoId !in queued }
            if (fresh.size < limit || fresh.distinctBy(::leadArtist).size < limit) {
                val hops = (fresh.distinctBy(::leadArtist).take(3).ifEmpty { related.take(3) }).map { it.videoId }
                val more = kotlinx.coroutines.coroutineScope {
                    hops.map { id -> async { YtMusicRepository.radio(id, preferVideo = videos).getOrNull().orEmpty() } }.awaitAll()
                }.flatten()
                fresh = com.music.bitchord.data.stats.NewToYou.rank(related + more, idx)
                    .filter { it.videoId !in queued && it.videoId != seed }
                    .distinctBy { it.videoId }
            }
            val shaped = spread(existing, fresh, related.filter { com.music.bitchord.data.stats.NewToYou.isHeard(it, idx) }, idx, limit)
            if (shaped.isNotEmpty()) related = shaped
        }.onFailure { if (it is CancellationException) throw it }
    }
    if (com.music.bitchord.ui.Customize.newOnlyRadio.value != 0) {
        related = spread(existing, related, emptyList(), null, limit).ifEmpty { related }
    }
    var extra = QueueBuilder.extend(existing, related, limit, preferVideos = videos)
    if (extra.isEmpty()) {
        // The station gave nothing new: the artist's other songs, so music never stops.
        val more = YtMusicRepository.search("${seedSong.artist} songs", SearchFilter.SONGS).getOrNull()
            ?.filterIsInstance<SearchResult.Track>()?.map { it.song }.orEmpty()
        val idx = runCatching { com.music.bitchord.data.stats.NewToYou.index() }.getOrNull()
        val order = more.shuffled().sortedBy { idx != null && com.music.bitchord.data.stats.NewToYou.isHeard(it, idx) }
        extra = QueueBuilder.extend(existing, order, limit)
    }
    if (extra.isEmpty()) return Result.success(emptyList())

    return Result.success(extra.map {
        it.copy(
            radioName = seedSong.radioName,
            playbackSource = seedSong.playbackSource,
            playbackSourceType = seedSong.playbackSourceType,
            playbackSourceId = seedSong.playbackSourceId,
        ).asQueueEntry(QueueTier.AUTOPLAY)
    })
}

private fun leadArtist(s: Song): String =
    s.artist.lowercase().split(",", "&", " feat", " ft.", " x ", " and ", "\u2022").first().trim()

/**
 * Audiomix: the shape of a queue. One song an artist (a second only when there is nothing
 * else), artists never played taking most places, and now and then one known song.
 */
private fun spread(
    existing: List<Song>,
    ranked: List<Song>,
    known: List<Song>,
    idx: com.music.bitchord.data.stats.NewToYou.Index?,
    limit: Int,
): List<Song> {
    val count = HashMap<String, Int>()
    existing.takeLast(25).forEach { count.merge(leadArtist(it), 1, Int::plus) }
    val taken = existing.mapTo(HashSet()) { it.videoId }
    val (mine, new) = ranked.filter { it.videoId !in taken }.partition {
        idx != null && com.music.bitchord.data.stats.TasteMemory.artistKey(it) in idx.artists
    }
    // Two new artists to every familiar one.
    val order = ArrayList<Song>()
    var n = 0
    var m = 0
    while (n < new.size || m < mine.size) {
        repeat(2) { if (n < new.size) order += new[n++] }
        if (m < mine.size) order += mine[m++]
    }
    val out = ArrayList<Song>()
    fun add(song: Song, cap: Int): Boolean {
        val who = leadArtist(song)
        if ((count[who] ?: 0) >= cap || out.any { it.videoId == song.videoId }) return false
        count[who] = (count[who] ?: 0) + 1
        out += song
        return true
    }
    for (song in order) if (out.size < limit) add(song, 1)
    for (song in order) if (out.size < minOf(limit, 8)) add(song, 2)
    if (out.size > 4 && kotlin.random.Random.nextBoolean()) {
        known.shuffled().firstOrNull { it.videoId !in taken && add(it, 1) }?.let {
            out.remove(it)
            out.add(4, it)
        }
    }
    return out.take(limit)
}

/** Null for ordinary music; otherwise what follows a podcast episode, book chapter or long talk. */
private suspend fun longFormNext(existing: List<Song>, seedSong: Song, limit: Int): Result<List<Song>>? {
    val id = seedSong.videoId
    // Episodes and chapters from the podcast directory are played by their own address.
    // Radio brings its own queue of stations.
    if (com.music.bitchord.beta.Radio.isRadio(id)) return Result.success(emptyList())
    if (id.startsWith("http")) {
        return runCatching { PodcastNav.after(seedSong, existing, limit) }
            .onFailure { if (it is CancellationException) throw it }
    }
    val book = OfficialArt.longForm[id]
    val seconds = seedSong.durationText?.split(':')?.fold(0) { all, n -> all * 60 + (n.trim().toIntOrNull() ?: 0) } ?: 0
    if (book == null && seconds < 1_200) return null
    val isBook = book ?: seedSong.title.contains(Regex("audio ?book", RegexOption.IGNORE_CASE))
    // A long music video (a mix or a concert) is still music.
    if (book == null && !isBook && !seedSong.title.contains(Regex("podcast|episode", RegexOption.IGNORE_CASE))) return null
    return runCatching {
        val query = if (isBook) "${seedSong.artist} full audiobook" else "${seedSong.artist} podcast"
        var found = LongForm.search(query)?.songs.orEmpty()
        val queued = existing.mapTo(HashSet()) { it.videoId }
        if (found.none { it.videoId !in queued }) {
            found = LongForm.search(if (isBook) "best full audiobook" else "popular podcast")?.songs.orEmpty()
        }
        found.filter { it.videoId !in queued && it.videoId != id }.distinctBy { it.videoId }.take(limit)
    }.onFailure { if (it is CancellationException) throw it }
}

/** The last few hundred songs any radio dealt, kept on the phone, so they are left until last. */
object RadioMemory {
    private const val KEEP = 600
    private var prefs: android.content.SharedPreferences? = null

    fun init(context: android.content.Context) {
        prefs = context.getSharedPreferences("audiomix_radio", android.content.Context.MODE_PRIVATE)
    }

    private fun list(): List<String> = prefs?.getString("dealt", null)?.split(',').orEmpty().filter { it.isNotBlank() }
    fun ids(): Set<String> = list().toSet()
    fun add(more: List<String>) {
        prefs?.edit()?.putString("dealt", (list() - more.toSet() + more).takeLast(KEEP).joinToString(","))?.apply()
    }
}

/** What each song's radio has already dealt, so the next tap deals something else. */
private val dealtByRadio = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

/**
 * The radio a listener asked for by hand: a new queue every time. The song's station and the
 * stations of a few songs in it are pooled, what was dealt before is left to the end, and the
 * order is shuffled.
 */
suspend fun loadRadioStation(seedSong: Song, limit: Int): Result<List<Song>> {
    if (seedSong.videoId.startsWith("http")) return loadAutoplayTracks(listOf(seedSong), seedSong, limit)
    val seed = youtubeSeedFor(seedSong) ?: return Result.success(emptyList())
    val first = YtMusicRepository.radio(seed).getOrElse { return Result.failure(it) }
    val hops = first.filter { it.videoId != seed }.shuffled().take(3)
    val more = kotlinx.coroutines.coroutineScope {
        hops.map { hop -> async { YtMusicRepository.radio(hop.videoId).getOrNull().orEmpty() } }.awaitAll()
    }.flatten()
    var pool = (first + more).distinctBy { it.videoId }.filter { it.videoId != seed }
    // Only songs they don't already have, leaning to their taste; further out if need be.
    val idx = if (com.music.bitchord.ui.Customize.newOnlyRadio.value == 0) {
        runCatching { com.music.bitchord.data.stats.NewToYou.index() }.getOrNull()
    } else {
        null
    }
    if (idx != null) {
        var fresh = com.music.bitchord.data.stats.NewToYou.rank(first + more, idx).filter { it.videoId != seed }
        if (fresh.size < limit && fresh.isNotEmpty()) {
            val further = kotlinx.coroutines.coroutineScope {
                fresh.shuffled().take(3).map { hop -> async { YtMusicRepository.radio(hop.videoId).getOrNull().orEmpty() } }.awaitAll()
            }.flatten()
            fresh = com.music.bitchord.data.stats.NewToYou.rank(first + more + further, idx).filter { it.videoId != seed }
        }
        if (fresh.isNotEmpty()) pool = fresh
    }
    val before = dealtByRadio[seed].orEmpty() + RadioMemory.ids()
    val (heard, unheard) = pool.partition { it.videoId in before }
    // Shuffled every time, with artists they lean to coming up a little sooner.
    fun mixed(songs: List<Song>) = songs
        .map { it to kotlin.random.Random.nextDouble() + 0.6 * (idx?.let { i -> com.music.bitchord.data.stats.NewToYou.affinity(it, i) } ?: 0.0) }
        .sortedByDescending { it.second }
        .map { it.first }
    val picked = QueueBuilder.extend(listOf(seedSong), spread(listOf(seedSong), mixed(unheard) + mixed(heard), emptyList(), idx, limit), limit)
    if (picked.isEmpty()) return loadAutoplayTracks(listOf(seedSong), seedSong, limit)
    // Once most of the pool has been dealt, it starts over.
    val now = picked.map { it.videoId }
    dealtByRadio[seed] = if (unheard.size < limit) now.toSet() else dealtByRadio[seed].orEmpty() + now
    RadioMemory.add(now)
    return Result.success(
        picked.map {
            it.copy(
                radioName = seedSong.radioName,
                playbackSource = seedSong.playbackSource,
                playbackSourceType = seedSong.playbackSourceType,
                playbackSourceId = seedSong.playbackSourceId,
            ).asQueueEntry(QueueTier.AUTOPLAY)
        },
    )
}
