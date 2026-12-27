package com.music.bitchord.ui

import kotlinx.coroutines.delay

/**
 * Audiomix: background loading gives way to the finger. While the screen is being
 * touched, scrolled or flung, nothing that redraws a page or competes with drawing
 * it is let through; it waits for a quiet moment.
 */
object Calm {
    @Volatile private var touchedAt = 0L

    fun touched() {
        touchedAt = System.nanoTime()
    }

    private fun busy() = System.nanoTime() - touchedAt < 350_000_000L

    /** Returns once the screen has been left alone for a moment, or after a while regardless. */
    suspend fun wait() {
        var waited = 0
        while (touchedAt != 0L && busy() && waited < 2_000) {
            delay(100)
            waited += 100
        }
    }
}
