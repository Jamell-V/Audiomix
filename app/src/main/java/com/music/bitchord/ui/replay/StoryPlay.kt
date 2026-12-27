package com.music.bitchord.ui.replay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.stats.RankedEntry
import com.music.bitchord.data.stats.RankedSong
import com.music.bitchord.data.stats.ReplaySummary
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.random.Random

/*
 * Audiomix: the surprises in the Replay. A few of these are dealt into each opening, at places
 * that change, so there is always something to tap, wipe or spin that was not there last time.
 */

private fun tint(x: Float, second: Boolean = false): Color {
    val c = if (second) StoryMix.current.second else StoryMix.current.accent
    return if (x >= 0f) lerp(c, Color.White, x) else lerp(c, Color.Black, -x)
}

private fun ease(t: Float, at: Float, dur: Float = 900f) = FastOutSlowInEasing.transform(((t - at) / dur).coerceIn(0f, 1f))

@Composable
private fun Head(text: String, t: Float, at: Float = 0f) {
    val motion = StoryMix.current.motion
    Text(
        text, color = tint(0.8f), fontSize = 30.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().graphicsLayer { arrive(motion, ease(t, at)) },
    )
}

@Composable
private fun Line(text: String, modifier: Modifier = Modifier) {
    Text(
        text, color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center, modifier = modifier.fillMaxWidth().padding(top = 14.dp),
    )
}

@Composable
private fun Middle(box: BoxScope, content: @Composable () -> Unit) = with(box) {
    Column(Modifier.align(Alignment.Center).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { content() }
}

/** Three covers, one of them your number one: tap the one you think it is. */
@Composable
internal fun BoxScope.GuessGame(songs: List<RankedSong>, order: List<Int>, ask: String, t: Float) = Middle(this) {
    var picked by remember { mutableStateOf<Int?>(null) }
    Head(ask, t)
    Spacer(Modifier.height(24.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        order.forEachIndexed { place, i ->
            val up by animateFloatAsState(
                when (picked) { null -> 1f; else -> if (i == 0) 1.12f else 0.86f },
                spring(dampingRatio = 0.6f, stiffness = 200f), label = "guess",
            )
            val wob = sin(t / 700f + place * 2f) * 3f
            AsyncImage(
                songs[i].song.thumbnailUrl, null, contentScale = ContentScale.Crop,
                modifier = Modifier.weight(1f).aspectRatio(1f)
                    .graphicsLayer {
                        arrive(StoryMix.current.motion, ease(t, 400f + place * 200f))
                        scaleX = up; scaleY = up; rotationZ = if (picked == null) wob else 0f
                        if (picked != null && i != 0) alpha = 0.45f
                    }
                    .clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.14f))
                    .clickable { picked = i },
            )
        }
    }
    Spacer(Modifier.height(20.dp))
    val answer = songs.first()
    Line(
        when (picked) {
            null -> "Tap a cover to guess."
            0 -> "You know yourself. It's ${answer.song.title}."
            else -> "Not that one. It was ${answer.song.title}."
        },
    )
}

/** A silver card you wipe sideways to uncover. */
@Composable
internal fun BoxScope.ScratchCard(title: String, secret: String, small: String, t: Float, still: Boolean) = Middle(this) {
    val marks = remember { mutableStateOf(listOf<Offset>()) }
    Head(title, t)
    Spacer(Modifier.height(24.dp))
    Box(
        Modifier.fillMaxWidth().aspectRatio(1.25f).graphicsLayer { arrive(StoryMix.current.motion, ease(t, 500f)) }
            .clip(RoundedCornerShape(StoryMix.current.corner.dp)).background(tint(-0.45f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(secret, color = Color.White, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Line(small)
        }
        if (!still && marks.value.size < 90) Canvas(
            Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .clickable(interactionSource = null, indication = null) {}
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ -> change.consume(); marks.value = marks.value + change.position }
                },
        ) {
            drawRect(tint(0.55f, second = true))
            for (k in 0 until 9) drawCircle(Color.White.copy(alpha = 0.20f), size.width * 0.07f, Offset(size.width * ((k * 0.37f) % 1f), size.height * ((k * 0.61f) % 1f)))
            marks.value.forEach { drawCircle(Color.Transparent, size.width * 0.13f, it, blendMode = BlendMode.Clear) }
        }
    }
    Line(if (marks.value.size < 90) "Wipe the card sideways." else "There it is.")
}

/** A card that turns over to tell your music fortune. */
@Composable
internal fun BoxScope.Fortune(title: String, fortune: String, t: Float, still: Boolean) = Middle(this) {
    var open by remember { mutableStateOf(false) }
    val flip by animateFloatAsState(if (open || still) 180f else 0f, spring(dampingRatio = 0.7f, stiffness = 120f), label = "fortune")
    Head(title, t)
    Spacer(Modifier.height(24.dp))
    val float = sin(t / 800f) * 8f
    Box(
        Modifier.fillMaxWidth(0.82f).aspectRatio(0.72f)
            .graphicsLayer { arrive(StoryMix.current.motion, ease(t, 500f)); rotationY = flip; translationY = float * density; cameraDistance = 16f * density }
            .clip(RoundedCornerShape(StoryMix.current.corner.dp)).background(if (flip > 90f) tint(-0.35f) else tint(0.25f, second = true))
            .clickable { open = !open }.padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (flip > 90f) {
            Text(fortune, color = Color.White, fontSize = 24.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.graphicsLayer { rotationY = 180f })
        } else {
            Text("?", color = Color.White, fontSize = 110.sp, fontWeight = FontWeight.Bold)
        }
    }
    Line("Tap the card.")
}

/** A wheel of your covers: tap to spin and see which song it gives you. */
@Composable
internal fun BoxScope.Wheel(songs: List<RankedSong>, title: String, turns: Float, t: Float) = Middle(this) {
    val angle = remember { Animatable(0f) }
    var landed by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val n = songs.size
    val pick = LocalPickTrack.current
    Head(title, t)
    Spacer(Modifier.height(20.dp))
    BoxWithConstraints(
        Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer { arrive(StoryMix.current.motion, ease(t, 400f)) }
            .clickable(interactionSource = null, indication = null) {
                if (!angle.isRunning) scope.launch {
                    landed = null
                    val next = (turns * 977f + angle.value).toInt().mod(n)
                    val target = angle.value - angle.value % 360f + 1440f - next * 360f / n
                    angle.animateTo(target, tween(2600, easing = FastOutSlowInEasing))
                    landed = next
                    pick(songs[next].song)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val r = maxWidth * 0.34f
        val d = maxWidth * 0.26f
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Color.White.copy(alpha = 0.10f), size.width * 0.48f)
            drawCircle(tint(0.6f), size.width * 0.02f, Offset(size.width / 2, size.width * 0.02f))
        }
        songs.forEachIndexed { i, s ->
            val a = Math.toRadians((angle.value + i * 360f / n - 90f).toDouble())
            val x = r * kotlin.math.cos(a).toFloat()
            val y = r * kotlin.math.sin(a).toFloat()
            AsyncImage(
                s.song.thumbnailUrl, null, contentScale = ContentScale.Crop,
                modifier = Modifier.offset(x, y).size(d).clip(CircleShape).background(tint(-0.2f + i * 0.12f)),
            )
        }
        Text("Spin", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
    Line(landed?.let { "${songs[it].song.title} by ${songs[it].song.artist}" } ?: "Tap the wheel.")
}

/** Your artists as bubbles that drift; tap one and it swells and tells you its time. */
@Composable
internal fun BoxScope.Bubbles(artists: List<RankedEntry>, title: String, t: Float) = Middle(this) {
    var picked by remember { mutableStateOf<Int?>(null) }
    Head(title, t)
    Spacer(Modifier.height(20.dp))
    BoxWithConstraints(Modifier.fillMaxWidth().height(360.dp)) {
        val spots = listOf(Triple(0.02f, 0.02f, 150), Triple(0.56f, 0.10f, 124), Triple(0.30f, 0.42f, 112), Triple(0.02f, 0.66f, 98), Triple(0.62f, 0.62f, 104))
        artists.take(5).forEachIndexed { i, a ->
            val (x, y, d) = spots[i]
            val grow by animateFloatAsState(if (picked == i) 1.18f else 1f, spring(dampingRatio = 0.5f, stiffness = 180f), label = "bubble")
            val dx = sin(t / 900f + i * 1.9f) * 9f
            val dy = sin(t / 1100f + i * 2.7f) * 11f
            Box(
                Modifier.offset(maxWidth * x, maxHeight * y).size(d.dp)
                    .graphicsLayer {
                        val p = ease(t, 300f + i * 180f)
                        alpha = p; scaleX = p * grow; scaleY = p * grow; translationX = dx * density; translationY = dy * density
                    }
                    .clip(CircleShape).background(tint(-0.1f + i * 0.1f)).clickable { picked = i },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(a.artworkUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                if (a.artworkUrl == null) Text(a.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp))
            }
        }
    }
    Line(picked?.let { "${artists[it].title}: ${grouped(artists[it].ms / 60_000)} minutes" } ?: "Tap a bubble.")
}

/** An award, made out to you. */
@Composable
internal fun BoxScope.Award(name: String, award: String, why: String, t: Float) = Middle(this) {
    val p = ease(t, 200f, 1_100f)
    Box(
        Modifier.fillMaxWidth().graphicsLayer { arrive(StoryMix.current.motion, p) }
            .clip(RoundedCornerShape(StoryMix.current.corner.dp)).background(tint(0.82f)).padding(horizontal = 24.dp, vertical = 30.dp),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val ink = tint(-0.72f)
            Canvas(Modifier.size(96.dp).graphicsLayer { rotationZ = (1f - p) * -90f }) {
                val c = center
                for (k in 0 until 16) {
                    val a = k * 0.3927f
                    drawCircle(tint(0.1f), size.width * 0.12f, Offset(c.x + kotlin.math.cos(a) * size.width * 0.34f, c.y + kotlin.math.sin(a) * size.width * 0.34f))
                }
                drawCircle(tint(-0.2f, second = true), size.width * 0.34f, c)
                drawCircle(Color.White.copy(alpha = 0.8f), size.width * 0.24f, c, style = Stroke(size.width * 0.03f))
            }
            Text("This award goes to", color = ink.copy(alpha = 0.75f), fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
            Text(name, color = ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(award, color = ink, fontSize = 34.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
            Text(why, color = ink.copy(alpha = 0.85f), fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

/** A tilted wall of your covers, its columns sliding past each other. */
@Composable
internal fun BoxScope.CoverWall(arts: List<String?>, title: String, t: Float) = Middle(this) {
    Head(title, t)
    Spacer(Modifier.height(24.dp))
    Box(Modifier.fillMaxWidth().aspectRatio(0.9f).clip(RoundedCornerShape(StoryMix.current.corner.dp))) {
        Row(
            Modifier.fillMaxSize().graphicsLayer { rotationZ = -8f; scaleX = 1.25f; scaleY = 1.25f; alpha = ease(t, 300f) },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (col in 0 until 3) {
                val way = if (col % 2 == 0) 1f else -1f
                val slide = way * (t.coerceAtMost(20_000f) / 1000f * 9f)
                Column(Modifier.weight(1f).graphicsLayer { translationY = (slide - 60f) * density }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (row in 0 until 6) {
                        val at = (col * 2 + row) % arts.size.coerceAtLeast(1)
                        AsyncImage(
                            arts.getOrNull(at), null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(tint(-0.35f + at * 0.14f, second = col == 1)),
                        )
                    }
                }
            }
        }
    }
}

/** Your minutes, said as something you can picture. */
@Composable
internal fun BoxScope.Picture(lead: String, count: Long, what: String, t: Float) = Middle(this) {
    Head(lead, t)
    Spacer(Modifier.height(18.dp))
    Text(
        grouped((count * ease(t, 500f, 1_800f)).toLong()), color = tint(0.7f, second = true), fontSize = 96.sp, fontWeight = FontWeight.Bold, maxLines = 1,
    )
    Line(what)
    Spacer(Modifier.height(22.dp))
    Canvas(Modifier.fillMaxWidth().height(70.dp)) {
        val dots = count.coerceIn(1L, 40L).toInt()
        val per = 10
        val step = size.width / per
        for (k in 0 until dots) {
            val p = ease(t, 700f + k * 60f, 500f)
            drawCircle(tint(0.5f), step * 0.26f * p, Offset(step * (k % per + 0.5f), step * (k / per + 0.5f)))
        }
    }
}

/** A ring that fills as the minutes count up. */
@Composable
internal fun BoxScope.RingTally(minutes: Long, cheer: String, t: Float) = Middle(this) {
    val p = ease(t, 300f, 4_500f)
    Box(Modifier.fillMaxWidth(0.86f).aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width * 0.07f
            val inset = Offset(w, w)
            val box = Size(size.width - w * 2, size.height - w * 2)
            drawArc(Color.White.copy(alpha = 0.14f), 0f, 360f, false, inset, box, style = Stroke(w))
            drawArc(tint(0.5f), -90f, 360f * p, false, inset, box, style = Stroke(w, cap = StrokeCap.Round))
            drawArc(tint(0.6f, second = true).copy(alpha = 0.7f), 90f, 220f * p, false, inset + Offset(w * 1.5f, w * 1.5f), Size(box.width - w * 3, box.height - w * 3), style = Stroke(w * 0.5f, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(grouped((minutes * p).toLong()), color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text("minutes", color = tint(0.7f), fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
    Line(cheer)
}

/** Digits that roll into place like a meter. */
@Composable
internal fun BoxScope.RollTally(minutes: Long, cheer: String, t: Float) = Middle(this) {
    Head(cheer, t)
    Spacer(Modifier.height(24.dp))
    val digits = grouped(minutes)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        digits.forEachIndexed { i, ch ->
            val d = ch.digitToIntOrNull()
            if (d == null) {
                Text(ch.toString(), color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Bold)
            } else {
                val p = ease(t, 400f + i * 260f, 1_800f)
                val shown = ((d + 30) * p).toInt() % 10
                Box(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(tint(-0.3f).copy(alpha = 0.85f)).padding(horizontal = 9.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(shown.toString(), color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
    Line("minutes listened")
}

/** The top three standing on steps. */
@Composable
internal fun BoxScope.Podium(title: String, arts: List<String?>, names: List<String>, t: Float) = Middle(this) {
    Head(title, t)
    Spacer(Modifier.height(30.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(1 to 120, 0 to 170, 2 to 90).forEach { (rank, tall) ->
            if (rank >= names.size) return@forEach
            val at = 400f + (2 - rank) * 500f
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                AsyncImage(
                    arts[rank], null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer { arrive(StoryMix.current.motion, ease(t, at + 300f)) }
                        .clip(RoundedCornerShape(18.dp)).background(tint(-0.2f)),
                )
                Text(
                    names[rank], color = Color.White, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 8.dp),
                )
                Box(
                    Modifier.fillMaxWidth().height((tall * ease(t, at, 800f)).coerceAtLeast(1f).dp)
                        .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).background(tint(0.25f - rank * 0.2f)),
                    contentAlignment = Alignment.TopCenter,
                ) { Text("${rank + 1}", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp)) }
            }
        }
    }
}

/** One big tile and four small ones. */
@Composable
internal fun BoxScope.Mosaic(title: String, arts: List<String?>, names: List<String>, t: Float) = Middle(this) {
    Head(title, t)
    Spacer(Modifier.height(20.dp))
    @Composable
    fun tile(i: Int, modifier: Modifier) {
        Box(
            modifier.graphicsLayer { arrive(StoryMix.current.motion, ease(t, 350f + i * 200f)) }
                .clip(RoundedCornerShape(22.dp)).background(tint(-0.3f + i * 0.1f)),
            contentAlignment = Alignment.BottomStart,
        ) {
            AsyncImage(arts.getOrNull(i), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Text(
                "${i + 1}  ${names[i]}", color = Color.White, fontSize = if (i == 0) 18.sp else 12.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 10.dp, vertical = 7.dp),
            )
        }
    }
    if (names.isNotEmpty()) tile(0, Modifier.fillMaxWidth().aspectRatio(1.35f))
    names.indices.drop(1).chunked(2).take(2).forEach { pair ->
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { i -> tile(i, Modifier.weight(1f).aspectRatio(1.3f)) }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** Parts of a whole, drawn as a ring with its key. */
@Composable
internal fun BoxScope.Donut(title: String, parts: List<Pair<String, Long>>, t: Float) = Middle(this) {
    val total = parts.sumOf { it.second }.coerceAtLeast(1L)
    val colors = listOf(tint(0.65f), tint(0.45f, second = true), tint(0.15f), tint(0f, second = true), tint(-0.25f))
    Head(title, t)
    Spacer(Modifier.height(24.dp))
    val p = ease(t, 400f, 1_800f)
    Canvas(Modifier.fillMaxWidth(0.66f).aspectRatio(1f).graphicsLayer { rotationZ = (1f - p) * -120f }) {
        var from = -90f
        val w = size.width * 0.17f
        parts.forEachIndexed { i, (_, v) ->
            val sweep = 360f * v / total * p
            drawArc(colors[i % colors.size], from, (sweep - 2f).coerceAtLeast(0f), false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w))
            from += sweep
        }
    }
    Spacer(Modifier.height(20.dp))
    parts.forEachIndexed { i, (name, v) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).graphicsLayer { arrive(StoryMix.current.motion, ease(t, 900f + i * 150f)) }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(colors[i % colors.size]))
            Text(name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 12.dp))
            Text("${v * 100 / total}%", color = colors[i % colors.size], fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** A countdown that bursts into the intro. */
@Composable
internal fun BoxScope.Countdown(name: String, line: String, t: Float) = Middle(this) {
    val step = (t / 900f).toInt()
    if (step < 3) {
        val p = ease(t, step * 900f, 700f)
        Text(
            "${3 - step}", color = tint(0.75f), fontSize = 150.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.graphicsLayer { scaleX = 1.6f - 0.6f * p; scaleY = scaleX; alpha = p },
        )
    } else {
        Head(line, t, 2_700f)
        Line(name)
    }
}

/** A present that opens on a tap, or by itself. */
@Composable
internal fun BoxScope.Gift(name: String, line: String, t: Float) = Middle(this) {
    var tapped by remember { mutableFloatStateOf(0f) }
    val auto = ease(t, 1_800f, 900f)
    val open by animateFloatAsState(maxOf(tapped, auto), spring(dampingRatio = 0.55f, stiffness = 120f), label = "gift")
    val shake = if (open < 0.05f && (t / 1000f) % 1f < 0.4f) sin(t / 70f) * 4f else 0f
    Head(line, t)
    Canvas(
        Modifier.padding(top = 30.dp).size(230.dp).graphicsLayer { rotationZ = shake; val p = ease(t, 200f); scaleX = p; scaleY = p }
            .clickable(interactionSource = null, indication = null) { tapped = 1f },
    ) {
        val w = size.width
        val lift = open * w * 0.34f
        val body = tint(0.15f)
        val ribbon = tint(0.6f, second = true)
        for (k in 0 until 14) {
            val a = k * 0.4488f
            val far = open * w * (0.34f + 0.12f * (k % 3))
            drawCircle(ribbon.copy(alpha = (1f - open * 0.4f) * open.coerceIn(0f, 1f)), w * 0.025f, Offset(w / 2 + kotlin.math.cos(a) * far, w * 0.4f + kotlin.math.sin(a) * far))
        }
        val corner = androidx.compose.ui.geometry.CornerRadius(w * 0.06f)
        drawRoundRect(body, Offset(w * 0.16f, w * 0.46f), Size(w * 0.68f, w * 0.48f), corner)
        drawRect(ribbon, Offset(w * 0.45f, w * 0.46f), Size(w * 0.10f, w * 0.48f))
        drawRoundRect(tint(0.3f), Offset(w * 0.11f, w * 0.34f - lift), Size(w * 0.78f, w * 0.14f), corner)
        drawRect(ribbon, Offset(w * 0.45f, w * 0.34f - lift), Size(w * 0.10f, w * 0.14f))
        drawCircle(ribbon, w * 0.07f, Offset(w * 0.42f, w * 0.30f - lift), style = Stroke(w * 0.035f))
        drawCircle(ribbon, w * 0.07f, Offset(w * 0.58f, w * 0.30f - lift), style = Stroke(w * 0.035f))
    }
    Line(name)
}

/** The same opening always says the same words. */
internal fun <T> Random.oneOf(vararg options: T): T = options[nextInt(options.size)]

/** The closing card as a tall poster: the big number first, then your five covers. */
@Composable
internal fun BoxScope.SummaryPoster(s: ReplaySummary, name: String, t: Float) = Middle(this) {
    Column(
        Modifier.fillMaxWidth().graphicsLayer { arrive(StoryMix.current.motion, ease(t, 0f, 700f)) }
            .clip(RoundedCornerShape(StoryMix.current.corner.dp)).background(tint(-0.45f).copy(alpha = 0.92f)).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Audiomix Replay", color = tint(0.7f), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(grouped((s.minutes * ease(t, 300f, 1_600f)).toLong()), color = Color.White, fontSize = 66.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
        Text("minutes listened", color = tint(0.6f, second = true), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            s.songs.take(5).forEachIndexed { i, r ->
                AsyncImage(
                    r.song.thumbnailUrl, null, contentScale = ContentScale.Crop,
                    modifier = Modifier.weight(1f).aspectRatio(1f).graphicsLayer { val p = ease(t, 600f + i * 140f); scaleX = p; scaleY = p }
                        .clip(RoundedCornerShape(12.dp)).background(tint(-0.1f + i * 0.12f)),
                )
            }
        }
        listOfNotNull(
            s.songs.firstOrNull()?.let { "Top song" to it.song.title },
            s.artists.firstOrNull()?.let { "Top artist" to it.title },
            s.albums.firstOrNull()?.let { "Top album" to it.title },
            s.genres.firstOrNull()?.let { "Top genre" to it.title },
        ).forEachIndexed { i, (label, value) ->
            Row(Modifier.fillMaxWidth().padding(top = 12.dp).graphicsLayer { arrive(StoryMix.current.motion, ease(t, 1_100f + i * 160f)) }, verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = tint(0.55f), fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 12.dp))
                Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Your numbers as round coins of different sizes, bobbing. */
@Composable
internal fun BoxScope.Coins(title: String, tiles: List<Pair<String, Int>>, t: Float) = Middle(this) {
    Head(title, t)
    Spacer(Modifier.height(20.dp))
    BoxWithConstraints(Modifier.fillMaxWidth().height(350.dp)) {
        val spots = listOf(Triple(0.0f, 0.02f, 166), Triple(0.55f, 0.12f, 136), Triple(0.08f, 0.54f, 132), Triple(0.52f, 0.52f, 152))
        tiles.take(4).forEachIndexed { i, (label, value) ->
            val (x, y, d) = spots[i]
            val at = 350f + i * 220f
            Column(
                Modifier.offset(maxWidth * x, maxHeight * y).size(d.dp)
                    .graphicsLayer { val p = ease(t, at); alpha = p; scaleX = p; scaleY = p; translationY = sin(t / 900f + i * 2f) * 8f * density }
                    .clip(CircleShape).background(tint(-0.35f + i * 0.14f, second = i % 2 == 1)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(grouped((value * ease(t, at, 1_500f)).toLong()), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** The biggest day as a page torn from a calendar. */
@Composable
internal fun BoxScope.CalendarDay(title: String, day: String, minutes: Long, t: Float) = Middle(this) {
    val date = remember(day) { runCatching { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ENGLISH).parse(day) }.getOrNull() }
    fun part(pattern: String) = date?.let { java.text.SimpleDateFormat(pattern, java.util.Locale.ENGLISH).format(it) }.orEmpty()
    Head(title, t)
    Spacer(Modifier.height(26.dp))
    val p = ease(t, 500f, 1_100f)
    Column(
        Modifier.fillMaxWidth(0.72f).graphicsLayer { rotationX = (1f - p) * -90f; alpha = p; rotationZ = sin(t / 1100f) * 2f; cameraDistance = 14f * density }
            .clip(RoundedCornerShape(StoryMix.current.corner.dp)).background(Color(0xFFF6F4EF)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(part("MMMM").ifEmpty { day }, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().background(tint(-0.1f)).padding(vertical = 12.dp))
        Text(part("d"), color = tint(-0.6f), fontSize = 120.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(part("EEEE"), color = tint(-0.4f), fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 20.dp))
    }
    Line("${grouped((minutes * ease(t, 900f, 1_500f)).toLong())} minutes in one day")
}
