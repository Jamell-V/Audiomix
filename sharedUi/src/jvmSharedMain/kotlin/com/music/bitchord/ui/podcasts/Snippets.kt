package com.music.bitchord.ui.podcasts

import com.music.bitchord.data.LibriVox
import com.music.bitchord.data.OfficialArt
import com.music.bitchord.data.PodcastEpisode
import com.music.bitchord.data.PodcastShow
import com.music.bitchord.data.Podcasts
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.discover.DiscoverEntry
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** An episode as a snippet card; its bar plays the whole episode. */
private fun episodeCard(show: PodcastShow, e: PodcastEpisode): Song {
    val song = e.song(show)
    DiscoverEntry.extras[song.videoId] = DiscoverEntry.Extra("Play full episode") { PodcastNav.start(listOf(song), 0) }
    return song
}

/** A book as one snippet card, from its first part; its bar plays the book. */
private fun bookCard(show: PodcastShow, parts: List<PodcastEpisode>): Song {
    val songs = parts.map { it.song(show) }
    val first = songs.first().copy(title = show.title, artist = show.author)
    DiscoverEntry.extras[first.videoId] = DiscoverEntry.Extra("Play the book") { PodcastNav.start(songs, 0) }
    return first
}

/** The newest episode of each show, handed over as each one arrives. */
private suspend fun newestOf(shows: List<PodcastShow>, add: (List<Song>) -> Unit) = coroutineScope {
    val gate = Semaphore(4)
    shows.forEach { show ->
        launch {
            gate.withPermit {
                val episode = withTimeoutOrNull(12_000) { runCatching { Podcasts.feed(show) }.getOrNull() }?.episodes?.firstOrNull()
                if (episode != null) add(listOf(episodeCard(show, episode)))
            }
        }
    }
}

private suspend fun booksOf(category: String, add: (List<Song>) -> Unit, not: String = "") = coroutineScope {
    val gate = Semaphore(3)
    famousBooks(category).filter { it.title != not }.shuffled().take(10).forEach { book ->
        launch {
            gate.withPermit {
                withTimeoutOrNull(20_000) {
                    runCatching {
                        val art = OfficialArt.find("audiobook", "${book.title} by ${book.author}", "")
                        val show = LibriVox.book(book.title, book.author, art) ?: return@runCatching
                        val parts = Podcasts.feed(show)?.episodes.orEmpty()
                        if (parts.isNotEmpty()) add(listOf(bookCard(show, parts)))
                    }
                }
            }
        }
    }
}

/** This show (or book) first, then others of the same kind. */
internal fun openShowSnippets(show: PodcastShow, episodes: List<PodcastEpisode>) {
    val book = show.genre == "Audiobook"
    DiscoverEntry.openList(if (book) "audiobooks" else show.genre.ifBlank { "podcasts" }.lowercase()) { add ->
        if (book) {
            add(listOf(bookCard(show, episodes)))
            booksOf("All audiobooks", add, show.title)
        } else {
            add(listOf(episodeCard(show, episodes.first())))
            val others = Podcasts.search(show.genre.ifBlank { show.title }).filter { it.id != show.id }.take(40).shuffled().take(14)
            newestOf(others, add)
        }
    }
}

/** A podcast subject's snippets, from its chart. */
internal fun openPodcastSnippets(title: String, genre: Int?) = DiscoverEntry.openList(title) { add ->
    newestOf(Podcasts.top(genre).take(40).shuffled().take(14), add)
}

internal fun openBookSnippets(title: String, category: String) = DiscoverEntry.openList(title) { add -> booksOf(category, add) }
