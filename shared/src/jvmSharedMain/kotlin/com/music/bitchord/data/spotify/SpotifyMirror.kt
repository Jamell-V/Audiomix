package com.music.bitchord.data.spotify

/** The decisions of the automatic sync, kept apart from the network so they can be tested. */
object SpotifyMirror {
    /** The track ids newly liked on Spotify since [before], and those no longer liked. */
    class Change(val added: List<String>, val removed: List<String>)

    /**
     * A list that comes back empty, or less than half its old size, is taken for
     * a bad answer rather than a clear-out: nothing is unliked for it.
     */
    fun changes(before: Set<String>, now: List<String>): Change {
        val current = now.toHashSet()
        val suspicious = before.size > 4 && current.size < before.size / 2
        return Change(
            added = now.filterNot { it in before },
            removed = if (current.isEmpty() || suspicious) emptyList() else before.filterNot { it in current },
        )
    }

    /**
     * The Spotify track that is the song called [title] by [artist] on YouTube,
     * or null when none is surely it: a wrong like is worse than a missed one.
     */
    fun sameSong(title: String, artist: String, candidates: List<SpotifyTrack>): SpotifyTrack? {
        val wanted = plain(title)
        val by = plain(artist.removeSuffix(" - Topic"))
        if (wanted.isEmpty() || by.isEmpty()) return null
        return candidates.firstOrNull { track ->
            val name = plain(track.title)
            val artists = track.artist.split(",").map(::plain).filter { it.isNotEmpty() }
            val titleFits = name == wanted || artists.any { wanted == "$it $name" || wanted == "$name $it" }
            val artistFits = artists.any { it == by || " $by ".contains(" $it ") || " $wanted ".contains(" $it ") }
            titleFits && artistFits
        }
    }

    /** Whether two album names are one album, and [artists] (however listed) credits [artist]. */
    fun sameAlbum(name: String, artist: String, otherName: String, artists: String): Boolean {
        val first = plain(artist.split(",").first())
        return plain(name) == plain(otherName) && plain(name).isNotEmpty() &&
            first.isNotEmpty() && " ${plain(artists)} ".contains(" $first ")
    }

    /** Whether two podcast names are one show. */
    fun sameName(first: String, second: String): Boolean = plain(first).isNotEmpty() && plain(first) == plain(second)

    /** Lower case, without brackets, featured names or punctuation. */
    private fun plain(text: String): String = text.lowercase()
        .replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
        .replace(Regex("\\b(feat|ft)\\b.*"), " ")
        .replace(Regex(" - (remaster|radio edit|single version).*"), " ")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
}
