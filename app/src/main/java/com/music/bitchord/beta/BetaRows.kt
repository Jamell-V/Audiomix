package com.music.bitchord.beta

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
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
    SettingsGroup(header = "Gestures and screen") {
        Switch("Shake to skip", "Give the phone a good shake for the next song", Icons.Rounded.Vibration, BetaStore.shake) { BetaStore.shake = it }
        Switch("Flip to pause", "Turn the phone face down to pause, face up to go on", Icons.Rounded.ScreenRotation, BetaStore.flip) { BetaStore.flip = it }
    }
}

@Composable
internal fun HomeBetaRows() {
    SettingsGroup(header = "Your moments") {
        Open("Birthday", "Birthday songs and your favourites on your day", Icons.Rounded.Cake, BetaPage.Birthday)
    }
}

@Composable
internal fun DownloadBetaRows() {
    SettingsGroup(header = "Tidy and share") {
        Open("Clean up skipped songs", "Free space from songs you keep skipping", Icons.Rounded.DeleteSweep, BetaPage.Skipped)
        Open("Send a song list", "To a phone nearby or any app", Icons.Rounded.Send, BetaPage.SendList)
    }
}
