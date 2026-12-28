package com.music.bitchord.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Whether the player is on a radio station, which has no end, lyrics or video, and what is on it. */
object LiveRadio {
    var on by mutableStateOf(false)

    fun isStation(id: String): Boolean = id.substringAfter('#', "").startsWith("radio")

    /** The station and the song it says it is playing. */
    private var air by mutableStateOf("" to "")

    /** The song last asked to be liked, and how that went. */
    var answer by mutableStateOf("" to "")

    /** Set by the app: looks a heard song up and adds it to Liked Songs. */
    var findAndLike: ((String) -> Unit)? = null

    /** Liked stations, for the Library. */
    var likedCount by mutableIntStateOf(0)
    var likedArt by mutableStateOf<String?>(null)
    var openLiked: (() -> Unit)? = null

    fun heard(station: String, raw: String) {
        val title = raw.trim().trim('-').trim()
        val junk = title.length < 3 || title.none { it.isLetter() } || title.contains("advert", true) || title.startsWith("http")
        air = station to if (junk) "" else title
    }

    fun songOn(station: String): String = air.second.takeIf { air.first == station }.orEmpty()

    private fun words(text: String) = text.lowercase()
        .replace(Regex("\\(.*?\\)|\\[.*?]"), " ")
        .split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.length > 1 }
        .toSet()

    /** Whether a search result is the song heard, so the wrong one is never liked. */
    fun matches(heard: String, title: String, artist: String): Boolean {
        val said = words(heard)
        val name = words(title)
        if (name.isEmpty() || !said.containsAll(name)) return false
        return " - " !in heard || words(artist).any { it in said }
    }
}
