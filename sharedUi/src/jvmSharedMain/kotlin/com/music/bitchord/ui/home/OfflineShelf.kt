package com.music.bitchord.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.music.bitchord.data.model.Song

/** Audiomix: what is saved on the phone and can be played with no connection, shown on Home then. */
object OfflineShelf {
    var offline by mutableStateOf(false)
    var songs by mutableStateOf<List<Song>>(emptyList())
}
