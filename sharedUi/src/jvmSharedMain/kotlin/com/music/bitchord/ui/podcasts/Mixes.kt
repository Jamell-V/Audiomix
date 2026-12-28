package com.music.bitchord.ui.podcasts

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import com.music.bitchord.data.ContentFilter
import com.music.bitchord.data.LongForm
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.CustomizeStore
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * The ready-made pages behind Browse's tiles and the charts. Each one's songs are
 * kept on the phone and filled quietly as the app opens, so a tap finds them there.
 *
 * Keys: "b:<playlist>", "tag:<genre>", "mix:<search>|<search>", "long:<search>".
 */
internal object Mixes {
    private const val KEEP = 120
    private const val STALE = 6 * 60 * 60 * 1000L
    private const val AT_ONCE = 6

    private val pools = HashMap<String, MutableState<List<Song>>>()
    private val filled = HashMap<String, Long>()
    private val busy = HashSet<String>()
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private fun store(key: String) = "mix_" + Integer.toHexString(key.hashCode())

    /** What is kept for [key], to be shown at once; new songs land here as they arrive. */
    fun pool(key: String): MutableState<List<Song>> = pools.getOrPut(key) {
        val lines = CustomizeStore.readText?.invoke(store(key)).orEmpty().lines()
        filled[key] = lines.firstOrNull()?.toLongOrNull() ?: 0L
        val saved = lines.drop(1).map { it.split('\t') }.filter { it.size == 5 }
            .map { Song(it[0], it[1], it[2], it[3].ifEmpty { null }, it[4].ifEmpty { null }) }
        // What was kept before the rules changed is held to them too.
        val shown = if (key.startsWith("long:")) saved else audio(saved)
        com.music.bitchord.ui.components.CoverWarm.warm(shown.take(24).map { it.thumbnailUrl })
        mutableStateOf(shown)
    }

    /** Pages that were asked for and brought nothing back. */
    val failed = mutableStateListOf<String>()

    private fun stale(key: String) = System.currentTimeMillis() - (filled[key] ?: 0L) >= STALE

    /** A tap on a page: fetched at once, never behind the pages being filled ahead. */
    fun fill(key: String) {
        work.launch {
            quick(key)
            full(key)
        }
    }

    /** One request, so that an empty page has songs within a moment. */
    private suspend fun quick(key: String) {
        if (pool(key).value.isNotEmpty() || !busy.add("quick $key")) return
        try {
            failed.remove(key)
            var found = fetch(key, quick = true)
            if (found.isEmpty()) found = fetch(key, quick = false)
            // Marked old, so the full page is still fetched after it.
            when {
                pool(key).value.isNotEmpty() -> Unit
                found.isNotEmpty() -> keep(key, found.take(KEEP), at = 0L)
                else -> failed.add(key)
            }
        } finally {
            busy.remove("quick $key")
        }
    }

    /** The whole page, out of real playlists, added under what is already there. */
    private suspend fun full(key: String) {
        val pool = pool(key)
        if (pool.value.isNotEmpty() && !stale(key)) return
        if (!busy.add(key)) return
        try {
            val found = fetch(key, quick = false)
            if (found.isNotEmpty()) {
                keep(key, (found + pool.value).distinctBy { it.videoId }.take(KEEP))
                failed.remove(key)
            }
        } finally {
            busy.remove(key)
        }
    }

    private fun keep(key: String, songs: List<Song>, at: Long = System.currentTimeMillis()) {
        pool(key).value = songs
        com.music.bitchord.ui.components.CoverWarm.warm(songs.take(24).map { it.thumbnailUrl })
        filled[key] = at
        fun clean(s: String?) = s.orEmpty().replace('\t', ' ').replace('\n', ' ')
        CustomizeStore.saveText?.invoke(
            store(key),
            "$at\n" + songs.joinToString("\n") { listOf(it.videoId, clean(it.title), clean(it.artist), clean(it.thumbnailUrl), clean(it.durationText)).joinToString("\t") },
        )
    }

    /** Songs as released: never a video clip or a frame of one, and nothing left out by the content rules. */
    private fun audio(songs: List<Song>): List<Song> =
        ContentFilter.songs(songs).filterNot { it.isVideo || it.thumbnailUrl.orEmpty().contains("ytimg.com") || ContentFilter.foreign(it.title, it.artist) }

    /** For a chart made of videos: the released song behind each one. */
    private suspend fun released(videos: List<Song>): List<Song> = coroutineScope {
        val gate = Semaphore(4)
        videos.take(40).map { v ->
            async {
                gate.withPermit {
                    val name = v.title.replace(Regex("""\s*[(\[].*?[)\]]"""), "").substringBefore('|').trim()
                    audio(searched(if (name.contains(" - ")) name else "$name ${v.artist}").take(3)).firstOrNull()
                }
            }
        }.awaitAll().filterNotNull()
    }

    private suspend fun searched(query: String): List<Song> =
        YtMusicRepository.search(query, SearchFilter.SONGS).getOrNull().orEmpty()
            .mapNotNull { (it as? SearchResult.Track)?.song ?: (it as? SearchResult.TopTrack)?.song }

    /** Songs out of real playlists on the subject, which beat a search for the words. */
    private suspend fun curated(query: String): List<Song> {
        val songs = playlistsFor(query).take(6).shuffled().take(2)
            .flatMap { list -> list.browseId?.let { YtMusicRepository.browseSongs(it).getOrNull()?.songs }.orEmpty().shuffled().take(50) }
        return audio(songs).let { if (it.size >= 15) it else it + searched(query) }
    }

    private suspend fun fetch(key: String, quick: Boolean): List<Song> = runCatching {
        val rest = key.substringAfter(':')
        if (key.startsWith("long:")) return@runCatching LongForm.search(rest)?.songs.orEmpty().distinctBy { it.videoId }
        val list = when {
            key.startsWith("b:") -> YtMusicRepository.browseSongs(rest).getOrNull()?.songs.orEmpty()
            key.startsWith("tag:") -> if (quick) searched("top $rest songs") else curated("$rest hits") + searched("top $rest songs")
            quick -> searched(rest.substringBefore('|'))
            else -> rest.split('|').flatMap { curated(it) }
        }
        var kept = audio(list)
        if (key.startsWith("b:") && kept.size < 10) kept = kept + released(ContentFilter.songs(list).filter { it !in kept })
        kept.distinctBy { it.videoId }
    }.getOrDefault(emptyList())

    private val waiting = LinkedHashSet<String>()
    private var filling = false

    /**
     * Fills every ready-made page as the app opens, several at a time: first one quick request
     * for each page that has nothing, so all of them have songs early, then the full lists.
     */
    fun preload(keys: List<String>) {
        waiting.addAll(keys)
        if (filling) return
        filling = true
        work.launch {
            try {
                delay(300)
                while (waiting.isNotEmpty()) {
                    val batch = waiting.toList()
                    waiting.clear()
                    spread(batch) { quick(it) }
                    spread(batch) { full(it) }
                }
            } finally {
                filling = false
            }
        }
    }

    private suspend fun spread(keys: List<String>, job: suspend (String) -> Unit) = coroutineScope {
        val gate = Semaphore(AT_ONCE)
        keys.forEach { key -> launch { gate.withPermit { com.music.bitchord.ui.Calm.wait(); runCatching { job(key) }.onFailure { if (it is CancellationException) throw it } } } }
    }
}

/** What is already kept for a Discover subject, without asking anything. */
suspend fun topicNow(key: String): List<Song> = withContext(Dispatchers.Main) { Mixes.pool(key).value }

/** The songs for a Discover subject, waiting for them to be found if none are kept yet. */
suspend fun topicSongs(key: String): List<Song> = withContext(Dispatchers.Main) {
    val pool = Mixes.pool(key)
    if (pool.value.isEmpty()) Mixes.fill(key)
    withTimeoutOrNull(30_000) { snapshotFlow { pool.value }.first { it.isNotEmpty() } }.orEmpty()
}
