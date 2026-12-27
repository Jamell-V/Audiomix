package com.music.bitchord.ui.replay

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.stats.RankedEntry
import com.music.bitchord.data.stats.RankedSong
import com.music.bitchord.data.stats.ReplayPeriod
import com.music.bitchord.data.stats.ReplaySummary

/** Audiomix: made-up listening, so the update pictures can show the story on an empty phone. */
internal fun storySample(): ReplaySummary {
    fun entry(title: String, sub: String?, minutes: Long, plays: Int) = RankedEntry(title, sub, null, null, minutes * 60_000, plays)
    return ReplaySummary(
        period = ReplayPeriod.THIS_YEAR,
        label = "Example",
        totalMs = 12_480L * 60_000,
        totalPlays = 3_215,
        songs = (1..5).map { RankedSong(Song("sample$it", "Example song $it", "Example artist $it", null), (90L - it * 8) * 60_000, 48 - it * 6) },
        artists = (1..5).map { entry("Example artist $it", null, 900L - it * 130, 90 - it * 12) },
        albums = (1..5).map { entry("Example album $it", "Example artist $it", 400L - it * 50, 60 - it * 8) },
        genres = listOf("Pop", "Country", "R&B", "Hip hop", "Rock").mapIndexed { i, g -> entry(g, null, 800L - i * 110, 80 - i * 10) },
        hourOfDay = List(24) { h -> (if (h in 7..22) 20L + (h * 37) % 60 else 6L) * 60_000 },
        busiestDay = "2026-12-19",
        busiestDayMs = 312L * 60_000,
        distinctSongs = 486,
        distinctArtists = 143,
        distinctAlbums = 97,
        since = "2026-01",
    )
}
