package com.music.bitchord.beta

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** Whether Live Radio is up, and what the app needs to do to have it. */
object RadioNav {
    var open by mutableStateOf(false)
    private val hosts = mutableStateListOf<Any>()

    fun init(app: android.content.Context) {
        com.music.bitchord.ui.screens.RadioEntry.open = { open = true }
        // The Live Radio card carries a real station's picture.
        com.music.bitchord.ui.screens.RadioEntry.picture = {
            Radio.stations(app, Radio.trending, false).filter { it.logo != null }.take(8).firstNotNullOfOrNull { station ->
                RadioArt.cover(app, station).takeIf { "-logo" in it.name }?.let { android.net.Uri.fromFile(it).toString() }
            }
        }
        com.music.bitchord.ui.LiveRadio.openLiked = {
            Radio.openOnLiked = true
            open = true
        }
        Radio.load(app)
        RadioTape.init(app)
        com.music.bitchord.ui.LiveRadio.openSong = { RadioSong.heard = it }
        com.music.bitchord.ui.LiveRadio.onHeard = { RadioSong.prepare(app.applicationContext, it) }
    }

    /** Draws the radio when it is up. Placed at the app's root, which can be on screen twice; only the first draws. */
    @Composable
    fun Host() {
        val me = remember { Any() }
        DisposableEffect(Unit) {
            hosts.add(me)
            onDispose { hosts.remove(me) }
        }
        if (hosts.firstOrNull() === me) {
            if (open) RadioScreen()
            RadioSongPage()
        }
    }
}
