package com.music.bitchord.ui.podcasts

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.music.bitchord.data.ContentFilter
import com.music.bitchord.data.LongForm
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.CustomizeStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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

    private val pools = HashMap<String, MutableState<List<Song>>>()
    private val filled = HashMap<String, Long>()
    private val busy = HashSet<String>()
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val gate = Semaphore(2)

    private fun store(key: String) = "mix_" + Integer.toHexString(key.hashCode())

    /** What is kept for [key], to be shown at once; new songs land here as they arrive. */
    fun pool(key: String): MutableState<List<Song>> = pools.getOrPut(key) {
        val lines = CustomizeStore.readText?.invoke(store(key)).orEmpty().lines()
        filled[key] = lines.firstOrNull()?.toLongOrNull() ?: 0L
        mutableStateOf(
            lines.drop(1).map { it.split('\t') }.filter { it.size == 5 }
                .map { Song(it[0], it[1], it[2], it[3].ifEmpty { null }, it[4].ifEmpty { null }) },
        )
    }

    /** Fetches [key] unless it was filled lately. A tap on the page does not wait in the queue. */
    fun fill(key: String, now: Boolean = false) {
        val pool = pool(key)
        if (pool.value.isNotEmpty() && System.currentTimeMillis() - (filled[key] ?: 0L) < STALE) return
        if (!busy.add(key)) return
        work.launch {
            try {
                val found = if (now) fetch(key) else gate.withPermit { fetch(key) }
                if (found.isNotEmpty()) keep(key, (found + pool.value).distinctBy { it.videoId }.take(KEEP))
            } finally {
                busy.remove(key)
            }
        }
    }

    private fun keep(key: String, songs: List<Song>) {
        pool(key).value = songs
        val at = System.currentTimeMillis()
        filled[key] = at
        fun clean(s: String?) = s.orEmpty().replace('\t', ' ').replace('\n', ' ')
        CustomizeStore.saveText?.invoke(
            store(key),
            "$at\n" + songs.joinToString("\n") { listOf(it.videoId, clean(it.title), clean(it.artist), clean(it.thumbnailUrl), clean(it.durationText)).joinToString("\t") },
        )
    }

    private suspend fun searched(query: String): List<Song> =
        YtMusicRepository.search(query, SearchFilter.SONGS).getOrNull().orEmpty()
            .mapNotNull { (it as? SearchResult.Track)?.song ?: (it as? SearchResult.TopTrack)?.song }

    /** Songs out of real playlists on the subject, which beat a search for the words. */
    private suspend fun curated(query: String): List<Song> {
        val songs = playlistsFor(query).take(6).shuffled().take(2)
            .flatMap { list -> list.browseId?.let { YtMusicRepository.browseSongs(it).getOrNull()?.songs }.orEmpty().shuffled().take(50) }
        return songs.ifEmpty { searched(query) }
    }

    private suspend fun fetch(key: String): List<Song> = runCatching {
        val rest = key.substringAfter(':')
        if (key.startsWith("long:")) return@runCatching LongForm.search(rest)?.songs.orEmpty().distinctBy { it.videoId }
        val list = when {
            key.startsWith("b:") -> YtMusicRepository.browseSongs(rest).getOrNull()?.songs.orEmpty()
            key.startsWith("tag:") -> curated("$rest hits") + searched("top $rest songs")
            else -> rest.split('|').flatMap { curated(it) }
        }
        ContentFilter.songs(list)
            .filterNot { ContentFilter.foreign(it.title, it.artist) }
            .distinctBy { it.videoId }
    }.getOrDefault(emptyList())

    /** Fills every ready-made page, a few at a time, once the first screen has had its turn. */
    fun preload(keys: List<String>) {
        work.launch {
            delay(3_000)
            keys.forEach { fill(it) }
        }
    }
}
