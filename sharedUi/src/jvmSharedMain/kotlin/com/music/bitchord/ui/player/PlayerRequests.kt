package com.music.bitchord.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** Asks from the player's menu that the player itself answers. One player per process. */
object PlayerRequests {
    /** The speakers and TVs sheet. */
    var output by mutableStateOf(false)

    /** The song menu's colours, which the Connect page wears too. */
    var connectLook by mutableStateOf<SheetLook?>(null)
}

/** A page's colours: its ground, cards, icon tiles, accent and text. */
data class SheetLook(val page: Color, val card: Color, val chip: Color, val accent: Color, val ink: Color, val faded: Color)
