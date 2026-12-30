package com.music.bitchord.ui.discover

import com.music.bitchord.ui.glassPane
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import com.music.bitchord.data.model.Song
import java.util.concurrent.ConcurrentHashMap

/** Audiomix: opens the Discover feed (new songs, a short snippet each) from anywhere. */
object DiscoverEntry {
    val open = MutableStateFlow(false)

    /** A subject the feed can be opened on: its tag, and the list its snippets come from. */
    class Topic(val title: String, val key: String)

    /** The subject the feed is open on; none for your own picks. */
    val topic = MutableStateFlow<Topic?>(null)

    /** Every subject there is a card for, so their snippets can be got ready ahead. */
    val topics = MutableStateFlow<List<Topic>>(emptyList())

    fun openOn(title: String, key: String) {
        topic.value = Topic(title, key)
        open.value = true
    }

    /** What a card that is not a song does when its bar is tapped. */
    class Extra(val label: String, val open: () -> Unit)

    /** By the card's id: podcasts, books, radio stations and news stories. */
    val extras = ConcurrentHashMap<String, Extra>()

    /** A feed found by whoever opened it; [find] hands cards over as they arrive. */
    class Custom(val title: String, val find: suspend (add: (List<Song>) -> Unit) -> Unit)

    val custom = MutableStateFlow<Custom?>(null)

    fun openList(title: String, find: suspend (add: (List<Song>) -> Unit) -> Unit) {
        topic.value = null
        custom.value = Custom(title, find)
        open.value = true
    }

    /** Covers of the songs Discover has ready, for the card's background picture. */
    val covers = MutableStateFlow<List<String>>(emptyList())

    /** Whether Discover's songs are loaded, so it opens at once. */
    val ready = MutableStateFlow(false)

    /** Bumped when Explore is pulled to refresh: Discover finds a new set of songs. */
    val refresh = MutableStateFlow(0)
}

/** The Discover card on Home: a soft, moving colour card that opens the snippet feed. */
@Composable
fun DiscoverCard(modifier: Modifier = Modifier) {
    val t by rememberInfiniteTransition(label = "discover").animateFloat(
        0f, 1f, infiniteRepeatable(tween(9_000, easing = LinearEasing), RepeatMode.Reverse), label = "drift",
    )
    val shape = com.music.bitchord.ui.appCorner(26)
    Box(
        modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .height(112.dp)
            .clip(shape)
            .background(Color(0xFF15131C)).glassPane(shape)
            .drawBehind {
                val w = size.width
                val h = size.height
                fun pool(c: Color, x: Float, y: Float, r: Float) {
                    val o = Offset(w * x, h * y)
                    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.85f), c.copy(alpha = 0f)), o, w * r), w * r, o)
                }
                pool(Color(0xFF7C5CFF), 0.15f + 0.2f * t, 0.2f, 0.45f)
                pool(Color(0xFFFF5D8F), 0.85f - 0.25f * t, 0.9f, 0.40f)
                pool(Color(0xFF2EC27E), 0.55f, 0.1f + 0.6f * t, 0.30f)
            }
            .clickable { DiscoverEntry.open.value = true }
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(Modifier.fillMaxWidth().align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Text("Discover", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Swipe through songs you've never heard, picked for you.",
                    color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2,
                )
            }
        }
    }
}
