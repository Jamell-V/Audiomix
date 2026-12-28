package com.music.bitchord.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Whether the player is on a radio station, which has no end, lyrics or video. */
object LiveRadio {
    var on by mutableStateOf(false)

    fun isStation(id: String): Boolean = id.substringAfter('#', "").startsWith("radio")
}
