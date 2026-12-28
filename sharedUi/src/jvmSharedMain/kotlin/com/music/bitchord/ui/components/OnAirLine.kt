package com.music.bitchord.ui.components

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.ui.LiveRadio

/** The song a station is playing, with a heart that finds it and adds it to Liked Songs. */
@Composable
fun OnAirLine(station: String, ink: Color, modifier: Modifier = Modifier) {
    val song = LiveRadio.songOn(station)
    val answer = LiveRadio.answer.takeIf { song.isNotEmpty() && it.first == song }?.second.orEmpty()
    val liked = answer.startsWith("Added")
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                song.isEmpty() -> "No song name from this station yet"
                answer.isNotEmpty() -> "$answer · $song"
                else -> "Playing: $song"
            },
            Modifier.weight(1f).basicMarquee(), color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        )
        if (song.isNotEmpty()) {
            Box(
                Modifier.padding(start = 8.dp).size(34.dp).clip(CircleShape).clickable(enabled = !liked) { LiveRadio.findAndLike?.invoke(song) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Find this song and add it to Liked Songs", tint = ink, modifier = Modifier.size(22.dp))
            }
        }
    }
}
