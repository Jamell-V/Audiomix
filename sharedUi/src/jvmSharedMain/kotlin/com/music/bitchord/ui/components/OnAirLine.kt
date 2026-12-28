package com.music.bitchord.ui.components

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.ui.LiveRadio

/** The song a station is playing. Tapping it opens the song's own page. */
@Composable
fun OnAirLine(station: String, ink: Color, modifier: Modifier = Modifier) {
    val song = LiveRadio.songOn(station)
    Row(
        modifier.fillMaxWidth().clickable(enabled = song.isNotEmpty()) { LiveRadio.openSong?.invoke(song) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (song.isEmpty()) "No song name from this station yet" else "Playing: $song",
            Modifier.weight(1f).basicMarquee(), color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        )
        if (song.isNotEmpty()) Icon(Icons.Rounded.ChevronRight, "Open this song", tint = ink)
    }
}
