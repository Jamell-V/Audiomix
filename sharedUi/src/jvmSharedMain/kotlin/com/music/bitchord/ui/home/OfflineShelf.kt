package com.music.bitchord.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Audiomix: whether there is no connection, as Home needs to know. */
object OfflineShelf {
    var offline by mutableStateOf(false)
}
