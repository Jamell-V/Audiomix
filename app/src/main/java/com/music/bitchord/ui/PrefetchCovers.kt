package com.music.bitchord.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.music.bitchord.data.model.HomeShelf

/** Warms the image cache for the first rows of Home so covers are already there when they scroll into view. */
@Composable
fun PrefetchHomeCovers(shelves: List<HomeShelf>) {
    LaunchedEffect(shelves) {
        // The same size the cards draw, so what is fetched here is what they show.
        com.music.bitchord.ui.components.CoverWarm.warm(shelves.flatMap { it.items.take(12) }.map { it.thumbnailUrl })
    }
}
