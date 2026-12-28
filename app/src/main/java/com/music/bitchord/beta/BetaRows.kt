package com.music.bitchord.beta

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.screens.SettingsGroup
import com.music.bitchord.ui.screens.SettingsRow

/** Audiomix Beta: the new features' places in Settings. */

@Composable
private fun Switch(title: String, subtitle: String, icon: ImageVector, on: Boolean, set: (Boolean) -> Unit) {
    SettingsRow(icon = icon, title = title, subtitle = subtitle, trailing = { IosSwitch(checked = on, onCheckedChange = set) }, onClick = { set(!on) })
}

@Composable
private fun Open(title: String, subtitle: String, icon: ImageVector, page: BetaPage) {
    SettingsRow(icon = icon, title = title, subtitle = subtitle, onClick = { BetaNav.page = page })
}

@Composable
internal fun PlaybackBetaRows() {
    val sing = com.music.bitchord.ui.Customize.karaoke.collectAsStateWithLifecycle().value == 1
    SettingsGroup(header = "Gestures and screen") {
        Switch("Shake to skip", "Give the phone a good shake for the next song", Icons.Rounded.Vibration, BetaStore.shake) { BetaStore.shake = it }
        Switch("Flip to pause", "Turn the phone face down to pause, face up to go on", Icons.Rounded.ScreenRotation, BetaStore.flip) { BetaStore.flip = it }
        SettingsRow(icon = Icons.Rounded.DarkMode, title = "Black screen", subtitle = "Saves battery while you listen. Tap twice to come back", onClick = { BetaNav.dark = true })
    }
    SettingsGroup(header = "Karaoke and timers") {
        Switch("Remove vocals", "Takes the singer out and keeps the beat", Icons.Rounded.Mic, sing) { AppSettings.setCustom("karaoke", if (it) 1 else 0) }
        Open("Commute", "Music that ends as you arrive", Icons.Rounded.DirectionsCar, BetaPage.Commute)
        Open("Study timer", "Focus and breaks, with the music following", Icons.Rounded.Timer, BetaPage.Study)
    }
    SettingsGroup(header = "Podcasts and books") {
        Open("Saved quotes", "Moments you kept", Icons.Rounded.FormatQuote, BetaPage.Quotes)
        Open("Reading streak", "Your days with audiobooks", Icons.Rounded.LocalFireDepartment, BetaPage.Streaks)
        Open("Episode quiz", "Test what you just heard", Icons.Rounded.School, BetaPage.Quizzes)
    }
}

@Composable
internal fun HomeBetaRows() {
    SettingsGroup(header = "Your moments") {
        Open("Birthday", "Birthday songs and your favourites on your day", Icons.Rounded.Cake, BetaPage.Birthday)
        Open("Time capsule", "Seal songs now, open them later", Icons.Rounded.Lock, BetaPage.Capsules)
        Open("Photo songs", "Pictures kept with your songs", Icons.Rounded.Photo, BetaPage.Photos)
    }
}

@Composable
internal fun DownloadBetaRows() {
    SettingsGroup(header = "Tidy and share") {
        Open("Clean up skipped songs", "Free space from songs you keep skipping", Icons.Rounded.DeleteSweep, BetaPage.Skipped)
        Open("Send a song list", "To a phone nearby or any app", Icons.Rounded.Send, BetaPage.SendList)
    }
}
