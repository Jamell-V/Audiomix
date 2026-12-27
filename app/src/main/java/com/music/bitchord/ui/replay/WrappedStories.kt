package com.music.bitchord.ui.replay

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.material.icons.rounded.Share
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.stats.RankedEntry
import com.music.bitchord.data.stats.ReplaySummary
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import com.music.bitchord.ui.GlassLook
import com.music.bitchord.ui.components.accentNow
import com.music.bitchord.ui.glassFill
import com.music.bitchord.ui.glassPane
import kotlin.math.PI
import kotlin.math.sin

/**
 * Audiomix: the Replay story, in the manner of a year-in-music recap.
 *
 * Soft pools of the chosen Material colour flowing behind the page, type in the app's own
 * font, glass cards when glass is on; swipe up to move on, like a video feed. Each
 * story is a run of small reveals: the minutes tallied with rising cheers, your genres,
 * your sound status, a countdown to your top song, a crate of albums to dig through, and
 * your top artists sealed in a trading-card pack that tears open. Your own songs play
 * under every page, shown in a chip at the top, with a speaker to mute them.
 */
@Composable
fun WrappedStories(
    summary: ReplaySummary,
    start: ReplayStoryPage,
    onClose: () -> Unit,
    onShare: (ReplayStoryPage) -> Unit,
    paused: Boolean = false,
    /** Plays a page's song from its chorus; null stops the music. */
    onSoundtrack: ((Song?) -> Unit)? = null,
    /** Whose Replay it is, for "Buckle up". */
    holder: String = "",
    /** Every reveal finished and nothing moving on its own: for the update pictures. */
    still: Boolean = false,
) {
    val calm by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val reduceMotion = calm || still
    val pages = remember(summary, holder) { buildPages(summary, holder) }
    val first = remember(pages) { pages.indexOfFirst { it.share == start }.coerceAtLeast(0).let { if (start == ReplayStoryPage.INTRO) 0 else it } }
    val pager = rememberPagerState(initialPage = first) { pages.size }
    val scope = rememberCoroutineScope()
    var held by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    // One running clock for the flowing ground.
    var clockMs by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) return@LaunchedEffect
        val t0 = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            clockMs = (now - t0) / 1_000_000f
        }
    }

    val current = pager.currentPage
    // Each page plays out over its own time, then the feed moves on by itself.
    var timedPage by remember { mutableStateOf(-1) }
    if (timedPage != current) { timedPage = current; progress = 0f }
    LaunchedEffect(current, held, paused, pager.isScrollInProgress) {
        if (held || paused || still || pager.isScrollInProgress) return@LaunchedEffect
        val len = pages[current].ms
        val remaining = ((1f - progress) * len).toInt().coerceAtLeast(0)
        animate(progress, 1f, animationSpec = tween(remaining, easing = LinearEasing)) { v, _ -> progress = v }
        if (current == pages.lastIndex) onClose() else pager.animateScrollToPage(current + 1, animationSpec = Glide)
    }

    // The soundtrack follows the page on screen, or the card on top of a stack.
    var picked by remember { mutableStateOf<Song?>(null) }
    LaunchedEffect(current) { picked = null }
    val track = picked ?: pages[current].song
    LaunchedEffect(track?.videoId, muted) { onSoundtrack?.invoke(if (muted) null else track) }
    DisposableEffect(Unit) { onDispose { onSoundtrack?.invoke(null) } }

    Box(Modifier.fillMaxSize().background(Ink)) {
        // One flowing ground under every page, so it moves with the swipe instead of being cut.
        Fluid({ pager.currentPage + pager.currentPageOffsetFraction }, { clockMs }, still = reduceMotion)
        VerticalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
        ) { i ->
            val p = pages[i]
            // How far into this page we are: pages already passed show finished.
            val t = when {
                reduceMotion -> 99_999f
                i == current -> progress * p.ms
                i < current -> 99_999f
                else -> 0f
            }
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val off = ((pager.currentPage - i) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                    val away = kotlin.math.abs(off)
                    alpha = 1f - away * 0.9f
                    scaleX = 1f - away * 0.14f
                    scaleY = 1f - away * 0.14f
                    translationY = off * size.height * 0.22f
                }.pointerInput(Unit) {
                    detectTapGestures(
                        onPress = { held = true; tryAwaitRelease(); held = false },
                        onLongPress = {},
                        onTap = {
                            scope.launch {
                                if (pager.currentPage == pages.lastIndex) onClose() else pager.animateScrollToPage(pager.currentPage + 1, animationSpec = Glide)
                            }
                        },
                    )
                },
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(com.music.bitchord.ui.theme.stableStatusBarInsets())
                        .navigationBarsPadding()
                        .padding(horizontal = 28.dp)
                        .padding(top = 72.dp, bottom = 96.dp),
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(LocalPickTrack provides { song -> if (i == pager.currentPage) picked = song }) {
                        p.draw(this, t)
                    }
                }
            }
        }

        // Top: back, the song playing (or the Audiomix mark), the speaker.
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(com.music.bitchord.ui.theme.stableStatusBarInsets()).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                com.music.bitchord.ui.icons.PrismGlyphs.ArrowBack, "Close", tint = Color.White,
                modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose).padding(10.dp),
            )
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (track != null && !muted) {
                    Row(
                        Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).glassPane(CircleShape).padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(com.music.bitchord.ui.icons.PrismGlyphs.Equalizer, null, tint = Color.White, modifier = Modifier.size(15.dp))
                        Text(
                            "${track.title} • ${track.artist}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp).width(180.dp),
                        )
                    }
                } else {
                    Image(painterResource(R.drawable.ic_audiomix_logo), null, Modifier.size(28.dp).clip(com.music.bitchord.ui.appCorner(8)))
                }
            }
            Icon(
                com.music.bitchord.ui.icons.PrismGlyphs.Share, "Share", tint = Color.White,
                modifier = Modifier.size(44.dp).clip(CircleShape).clickable { onShare(pages[current].share) }.padding(11.dp),
            )
            Icon(
                if (muted) com.music.bitchord.ui.icons.PrismGlyphs.VolumeOff else com.music.bitchord.ui.icons.PrismGlyphs.VolumeUp, "Sound", tint = Color.White,
                modifier = Modifier.size(44.dp).clip(CircleShape).clickable { muted = !muted }.padding(10.dp),
            )
        }

        // Bottom: next, share, and the page's progress as one thin line.
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 14.dp)) {
            Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Next", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Icon(
                    Icons.Rounded.ArrowDownward, "Next", tint = Color.White,
                    modifier = Modifier.padding(top = 4.dp).size(38.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)).glassPane(CircleShape)
                        .clickable { scope.launch { if (pager.currentPage == pages.lastIndex) onClose() else pager.animateScrollToPage(pager.currentPage + 1, animationSpec = Glide) } }
                        .padding(9.dp),
                )
            }
            Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = 18.dp).fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f))) {
                Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Color.White))
            }
        }
    }
}

// ── Pages ───────────────────────────────────────────────────────────────────

private val Ink: Color get() = lerp(accentNow, Color.Black, 0.88f)

/** Lighter and darker steps of the chosen colour: white mixed in above 0, black below. */
private fun tone(x: Float): Color = if (x >= 0f) lerp(accentNow, Color.White, x) else lerp(accentNow, Color.Black, -x)

private val Pale: Color get() = tone(0.62f)
private val Bright: Color get() = tone(0.76f)
private val Cream: Color get() = tone(0.88f)
private val Soft: Color get() = tone(0.69f)
private val Light: Color get() = tone(0.52f)

private val Glide = tween<Float>(720, easing = FastOutSlowInEasing)
private val CARD = RoundedCornerShape(28.dp)

/** A story card: a tonal surface, or a pane when glass is on. */
private fun Modifier.storyCard(shape: Shape = CARD): Modifier = clip(shape)
    .background(if (GlassLook.level == 0) tone(-0.50f).copy(alpha = 0.88f) else glassFill(tone(0.30f).copy(alpha = 0.50f)))
    .glassPane(shape)

private class Page(
    val ms: Float,
    val song: Song?,
    val share: ReplayStoryPage,
    val shareable: Boolean = false,
    val draw: @Composable BoxScope.(t: Float) -> Unit,
)

private fun buildPages(s: ReplaySummary, holder: String): List<Page> = buildList {
    val songs = s.songs
    val top = songs.firstOrNull()?.song
    fun songOf(artist: String?): Song? = artist?.let { a -> songs.firstOrNull { it.song.artist.contains(a, ignoreCase = true) }?.song }
    val name = holder.ifBlank { "you" }

    add(Page(5_500f, top, ReplayStoryPage.INTRO) { t -> BuckleUp(name, t) })

    // The minutes, tallied.
    add(Page(4_000f, songs.getOrNull(1)?.song ?: top, ReplayStoryPage.MINUTES) { t ->
        Centered(t) { Big("You listened a lot this ${s.periodWord()}", Bright, 36.sp, t, 0f); Small("We kept a tally.", t, 600f) }
    })
    add(Page(8_000f, songs.getOrNull(1)?.song ?: top, ReplayStoryPage.MINUTES, shareable = true) { t -> Tally(s.minutes, t) })

    // Genres.
    if (s.genres.isNotEmpty()) {
        add(Page(4_000f, songs.getOrNull(2)?.song ?: top, ReplayStoryPage.GENRES) { t ->
            Centered(t) { Big("You jumped between ${s.genres.size} genres", Soft, 36.sp, t, 0f); Small("Your calves must be sore.", t, 700f) }
        })
        add(Page(8_000f, songs.getOrNull(2)?.song ?: top, ReplayStoryPage.GENRES, shareable = true) { t -> GenreList(s.genres, t) })
    }

    // Sound status.
    val status = soundStatus(s)
    add(Page(4_500f, songs.getOrNull(3)?.song ?: top, ReplayStoryPage.HABITS) { t -> Chemistry(t) })
    add(Page(8_000f, songs.getOrNull(3)?.song ?: top, ReplayStoryPage.HABITS, shareable = true) { t -> StatusReveal(status, t) })

    // The countdown to your top song.
    if (songs.isNotEmpty()) {
        add(Page(4_500f, songs.getOrNull(4)?.song ?: top, ReplayStoryPage.SONGS) { t ->
            Centered(t) {
                Big("${grouped(s.distinctSongs.toLong())} songs kept you company", Soft, 34.sp, t, 0f)
                Small("But one rose above them all. Cue the countdown.", t, 900f)
            }
        })
        val count = songs.size.coerceAtMost(5)
        for (rank in count downTo 2) {
            val r = songs[rank - 1]
            add(Page(5_000f, r.song, ReplayStoryPage.SONGS) { t -> CoverReveal("#$rank", r.song.thumbnailUrl, r.song.title, r.song.artist, "You played this ${r.plays} times.", Soft, t) })
        }
        val one = songs.first()
        add(Page(7_000f, one.song, ReplayStoryPage.SONGS, shareable = true) { t ->
            CoverReveal("Your top song", one.song.thumbnailUrl, one.song.title, one.song.artist, "${one.plays} plays, ${grouped(one.ms / 60_000)} minutes. Nothing came close.", Cream, t, big = true)
        })
        add(Page(8_000f, one.song, ReplayStoryPage.SONGS, shareable = true) { t -> RankedList("Your top songs", songs.take(5).map { Row4(it.song.thumbnailUrl, it.song.title, it.song.artist) }, Soft, t) })
    }

    // The crate of albums.
    if (s.albums.isNotEmpty()) {
        add(Page(5_000f, songOf(s.albums.first().subtitle) ?: top, ReplayStoryPage.ALBUMS) { t -> Crate(s.distinctAlbums, s.albums.first().artworkUrl, t) })
        add(Page(30_000f, songOf(s.albums.first().subtitle) ?: top, ReplayStoryPage.ALBUMS, shareable = true) { t ->
            AlbumStack(s.albums.take(5).reversed(), songs.map { it.song }, t)
        })
        add(Page(8_000f, top, ReplayStoryPage.ALBUMS, shareable = true) { t -> RankedList("Your top albums", s.albums.take(5).map { Row4(it.artworkUrl, it.title, it.subtitle.orEmpty()) }, Pale, t) })
    }

    // When you listen, as a ticket.
    s.peakHour?.let { hour ->
        add(Page(5_000f, songs.getOrNull(1)?.song ?: top, ReplayStoryPage.HABITS) { t ->
            Centered(t) { Big("We booked you a one way ticket to your listening hour", Bright, 30.sp, t, 0f); Small("Window seat, you're welcome.", t, 900f) }
        })
        add(Page(7_000f, songs.getOrNull(1)?.song ?: top, ReplayStoryPage.HABITS, shareable = true) { t -> HourReveal(hour, s.hourOfDay, t) })
    }

    // The artists, sealed in a trading card pack.
    if (s.artists.isNotEmpty()) {
        add(Page(6_000f, songOf(s.artists.first().title) ?: top, ReplayStoryPage.ARTISTS) { t -> CardPack(s.distinctArtists, t) })
        val stack = s.artists.take(5).drop(1).reversed()
        if (stack.isNotEmpty()) {
            add(Page(30_000f, songOf(stack.first().title) ?: top, ReplayStoryPage.ARTISTS) { t ->
                ArtistStack(stack, s.artists.size.coerceAtMost(5), ::songOf, t, s.totalMs)
            })
        }
        val a1 = s.artists.first()
        add(Page(7_500f, songOf(a1.title) ?: top, ReplayStoryPage.ARTISTS, shareable = true) { t -> TopArtist(a1, songOf(a1.title), t, s.totalMs) })
        add(Page(8_000f, songOf(a1.title) ?: top, ReplayStoryPage.ARTISTS, shareable = true) { t -> ArtistCircles(s.artists.take(5), t) })
    }

    add(Page(7_000f, songs.getOrNull(2)?.song ?: top, ReplayStoryPage.HABITS) { t -> Numbers(s, t) })
    s.busiestDay?.let { day ->
        add(Page(6_500f, songs.getOrNull(3)?.song ?: top, ReplayStoryPage.HABITS) { t -> BigDay(day, s.busiestDayMs, t) })
    }
    if (s.hourOfDay.sum() > 0) {
        add(Page(7_500f, songs.getOrNull(4)?.song ?: top, ReplayStoryPage.HABITS) { t -> DayParts(s.hourOfDay, t) })
    }

    add(Page(9_000f, top, ReplayStoryPage.SUMMARY, shareable = true) { t -> Summary(s, name, t) })
}

private fun ReplaySummary.periodWord(): String = when (period.name) {
    "TODAY" -> "day"; "THIS_WEEK" -> "week"; "THIS_MONTH" -> "month"; "ALL_TIME" -> "time"; else -> "year"
}

// ── Motion ──────────────────────────────────────────────────────────────────

private fun enter(t: Float, start: Float, dur: Float = 900f): Float =
    FastOutSlowInEasing.transform(((t - start) / dur).coerceIn(0f, 1f))

private fun pop(t: Float, start: Float, dur: Float = 800f): Float {
    val x = ((t - start) / dur).coerceIn(0f, 1f)
    val c = 0.9f
    return (1f + (c + 1f) * (x - 1f) * (x - 1f) * (x - 1f) + c * (x - 1f) * (x - 1f)).coerceAtLeast(0.001f)
}

private fun Modifier.rise(p: Float, by: Dp = 36.dp): Modifier = graphicsLayer {
    alpha = p; translationY = (1f - p) * by.toPx()
}

private fun Modifier.zoom(p: Float): Modifier = graphicsLayer { alpha = p.coerceIn(0f, 1f); scaleX = p; scaleY = p }

// ── Type ────────────────────────────────────────────────────────────────────

@Composable
private fun Big(text: String, color: Color, size: TextUnit, t: Float, at: Float, modifier: Modifier = Modifier) {
    Text(
        text, color = color, fontSize = size, lineHeight = size * 0.98f, fontWeight = FontWeight.Bold,
        letterSpacing = (-0.01f * size.value).sp, textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth().rise(enter(t, at)),
    )
}

@Composable
private fun Small(text: String, t: Float, at: Float, color: Color = Color.White) {
    Text(
        text, color = color.copy(alpha = 0.9f), fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 14.dp).rise(enter(t, at)),
    )
}

@Composable
private fun BoxScope.Centered(t: Float, content: @Composable () -> Unit) {
    Column(Modifier.align(Alignment.Center).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { content() }
}

// ── The flowing ground ──────────────────────────────────────────────────────

private val Anchors = listOf(
    listOf(Offset(0.10f, 0.06f), Offset(0.95f, 0.30f), Offset(0.05f, 0.80f), Offset(0.85f, 0.98f)),
    listOf(Offset(0.85f, 0.10f), Offset(0.10f, 0.45f), Offset(0.90f, 0.72f), Offset(0.20f, 0.96f)),
    listOf(Offset(0.50f, -0.02f), Offset(0.98f, 0.62f), Offset(0.02f, 0.62f), Offset(0.50f, 1.02f)),
    listOf(Offset(0.05f, 0.28f), Offset(0.80f, 0.04f), Offset(0.30f, 1.00f), Offset(0.96f, 0.70f)),
)

/** A round shape whose edge slowly swells and sinks. */
private fun blob(cx: Float, cy: Float, r: Float, phase: Float): Path {
    val n = 8
    val points = List(n) { i ->
        val a = i * 2f * PI.toFloat() / n
        val rr = r * (1f + 0.16f * sin(phase * 0.8f + i * 2.1f) + 0.08f * sin(phase * 1.3f + i * 3.7f))
        Offset(cx + rr * kotlin.math.cos(a), cy + rr * sin(a))
    }
    fun mid(a: Offset, b: Offset) = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
    return Path().apply {
        val start = mid(points[n - 1], points[0])
        moveTo(start.x, start.y)
        for (i in 0 until n) {
            val next = mid(points[i], points[(i + 1) % n])
            quadraticTo(points[i].x, points[i].y, next.x, next.y)
        }
        close()
    }
}

@Composable
private fun Fluid(position: () -> Float, ms: () -> Float, still: Boolean) {
    val shades = listOf(tone(0.08f), tone(0.40f), tone(0f), tone(-0.20f))
    val top = tone(-0.76f)
    val bottom = tone(-0.90f)
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val time = if (still) 0f else ms() / 1000f
        val at = position().coerceAtLeast(0f)
        val step = at.toInt()
        val f = FastOutSlowInEasing.transform((at - step).coerceIn(0f, 1f))
        drawRect(Brush.verticalGradient(listOf(top, bottom)))
        shades.forEachIndexed { k, c ->
            val a = Anchors[step % Anchors.size][k]
            val b = Anchors[(step + 1) % Anchors.size][k]
            val cx = w * (a.x + (b.x - a.x) * f + 0.08f * sin(time * 0.40f + k * 1.7f))
            val cy = h * (a.y + (b.y - a.y) * f + 0.04f * sin(time * 0.31f + k * 2.3f))
            val r = w * (0.50f + 0.06f * sin(time * 0.55f + k))
            drawPath(
                blob(cx, cy, r, time + k * 3f + at * 2f),
                Brush.radialGradient(
                    0f to c.copy(alpha = 0.55f), 0.7f to c.copy(alpha = 0.28f), 1f to c.copy(alpha = 0.04f),
                    center = Offset(cx, cy), radius = r * 1.2f,
                ),
            )
        }
    }
}

// ── Intro ───────────────────────────────────────────────────────────────────

@Composable
private fun BoxScope.BuckleUp(name: String, t: Float) {
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        Big("Buckle up, $name", Pale, 40.sp, t, 200f)
        Spacer(Modifier.height(28.dp))
        // A finger, nudging upwards.
        val bob = sin(t / 1000f * 2f * PI.toFloat() * 0.9f) * 10f
        Icon(
            com.music.bitchord.ui.icons.PrismGlyphs.Touch, null, tint = Color.White,
            modifier = Modifier.size(54.dp).offset(y = bob.dp).rise(enter(t, 1200f)),
        )
        Text("Swipe up for more", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(top = 10.dp).rise(enter(t, 1500f)))
    }
}

// ── The tally ───────────────────────────────────────────────────────────────

@Composable
private fun BoxScope.Tally(minutes: Long, t: Float) {
    // The count climbs in three leaps, cheering louder each time.
    val stops = listOf(0.04f, 0.3f, 1f)
    val cheers = listOf("Nice", "Stupendous", "Wow wow wow wow")
    val colors = listOf(Light, Bright, Cream)
    val step = ((t - 300f) / 2_200f).toInt().coerceIn(0, 2)
    val within = enter(t, 300f + step * 2_200f, 1_600f)
    val from = if (step == 0) 0f else stops[step - 1]
    val value = (minutes * (from + (stops[step] - from) * within)).toLong()
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(cheers[step], color = colors[step], fontWeight = FontWeight.Bold, fontSize = 24.sp, modifier = Modifier.zoom(pop(t, 300f + step * 2_200f, 600f)))
        Spacer(Modifier.height(18.dp))
        Text(grouped(value), color = colors[step], fontWeight = FontWeight.Bold, fontSize = 72.sp, letterSpacing = (-2).sp, maxLines = 1)
        Spacer(Modifier.height(16.dp))
        Text("minutes listened", color = colors[step], fontWeight = FontWeight.Bold, fontSize = 26.sp)
    }
}

// ── Genres ──────────────────────────────────────────────────────────────────

@Composable
private fun BoxScope.GenreList(genres: List<RankedEntry>, t: Float) {
    Column(Modifier.align(Alignment.Center).fillMaxWidth()) {
        Big("Your top genres", Soft, 26.sp, t, 0f)
        Spacer(Modifier.height(18.dp))
        genres.take(5).forEachIndexed { i, g ->
            val p = enter(t, 500f + i * 220f)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp).rise(p).storyCard(RoundedCornerShape(22.dp)).padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${i + 1}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(26.dp))
                Text(g.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = if (i == 0) 24.sp else 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(if (i == 0) com.music.bitchord.ui.icons.PrismGlyphs.Equalizer else com.music.bitchord.ui.icons.PrismGlyphs.Play, null, tint = Soft, modifier = Modifier.size(20.dp))
            }
        }
    }
}

// ── Sound status ────────────────────────────────────────────────────────────

private data class Status(val name: String, val line: String)

private fun soundStatus(s: ReplaySummary): Status {
    val share = s.artists.firstOrNull()?.ms?.toFloat()?.div(s.totalMs.coerceAtLeast(1)) ?: 0f
    val hour = s.peakHour
    val topPlays = s.songs.firstOrNull()?.plays ?: 0
    return when {
        share >= 0.30f -> Status("Ride or Die", "Once an artist has you, they keep you. ${(share * 100).toInt()}% of your time went to ${s.artists.first().title}.")
        topPlays >= 30 -> Status("On Repeat", "Why move on from a perfect song? You played your favourite $topPlays times.")
        hour != null && (hour >= 21 || hour <= 3) -> Status("After Hours", "The world goes quiet and your music gets louder. Most of it played at night.")
        s.distinctArtists >= 40 && share < 0.15f -> Status("Open Relationship", "Why commit to one sound when you've got so much love to give? ${s.distinctArtists} artists and counting.")
        hour != null && hour in 5..9 -> Status("Sunrise Session", "You wake up and press play. Mornings belong to your music.")
        else -> Status("Mood Matcher", "Whatever the moment needs, you find the song for it.")
    }
}

@Composable
private fun BoxScope.Chemistry(t: Float) {
    // Glossy hearts and charms floating in, top and bottom.
    Glossy(Modifier.align(Alignment.TopStart).offset(x = 6.dp, y = 0.dp).size(110.dp), t, 0f, Soft, Pale, heart = true)
    Glossy(Modifier.align(Alignment.TopEnd).offset(y = 30.dp).size(130.dp), t, 200f, Bright, tone(0.05f), heart = false)
    Glossy(Modifier.align(Alignment.BottomStart).offset(x = 20.dp).size(120.dp), t, 400f, tone(0.20f), Cream, heart = true)
    Glossy(Modifier.align(Alignment.BottomEnd).size(100.dp), t, 600f, tone(0.35f), Pale, heart = false)
    Centered(t) { Big("You and your music had chemistry", Bright, 32.sp, t, 300f); Small("So, what's your sound status?", t, 1000f) }
}

/** A glossy, iridescent charm: a heart, or a padlock. */
@Composable
private fun Glossy(modifier: Modifier, t: Float, at: Float, a: Color, b: Color, heart: Boolean) {
    val p = pop(t, at, 900f)
    val spin = sin((t + at) / 1000f * 1.6f) * 8f
    Canvas(modifier.graphicsLayer { scaleX = p; scaleY = p; rotationZ = spin; alpha = p.coerceIn(0f, 1f) }) {
        val w = size.width
        val fill = Brush.linearGradient(listOf(a, b, a), start = Offset(0f, 0f), end = Offset(w, w))
        if (heart) {
            val path = Path().apply {
                moveTo(w / 2, w * 0.88f)
                cubicTo(w * -0.05f, w * 0.55f, w * 0.15f, w * 0.05f, w / 2, w * 0.28f)
                cubicTo(w * 0.85f, w * 0.05f, w * 1.05f, w * 0.55f, w / 2, w * 0.88f)
                close()
            }
            drawPath(path, fill)
            drawPath(path, Color.White.copy(alpha = 0.35f), style = Stroke(w * 0.03f))
        } else {
            drawArc(Color.White.copy(alpha = 0.9f), 180f, 180f, false, topLeft = Offset(w * 0.28f, w * 0.08f), size = Size(w * 0.44f, w * 0.5f), style = Stroke(w * 0.08f))
            drawRoundRect(fill, topLeft = Offset(w * 0.18f, w * 0.36f), size = Size(w * 0.64f, w * 0.54f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.12f))
            drawCircle(Color.Black.copy(alpha = 0.6f), w * 0.07f, Offset(w / 2, w * 0.6f))
        }
        // The shine across the top.
        drawCircle(Color.White.copy(alpha = 0.45f), w * 0.08f, Offset(w * 0.35f, w * 0.38f))
    }
}

@Composable
private fun BoxScope.StatusReveal(st: Status, t: Float) {
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Your sound status", color = Bright, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.rise(enter(t, 0f)))
        Big(st.name, Bright, 34.sp, t, 300f)
        Spacer(Modifier.height(22.dp))
        Glossy(Modifier.size(190.dp), t, 900f, Soft, tone(-0.10f), heart = true)
        Spacer(Modifier.height(22.dp))
        Small(st.line, t, 1800f)
    }
}

// ── Covers, counted down ───────────────────────────────────────────────────

@Composable
private fun BoxScope.CoverReveal(kicker: String, art: String?, title: String, sub: String, line: String, color: Color, t: Float, big: Boolean = false) {
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        val p = pop(t, 0f, 900f)
        AsyncImage(
            art, null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(if (big) 310.dp else 290.dp)
                .graphicsLayer { scaleX = p; scaleY = p; rotationZ = (1f - enter(t, 0f, 900f)) * -12f; alpha = p.coerceIn(0f, 1f) }
                .clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.08f)),
        )
        Spacer(Modifier.height(22.dp))
        Text(kicker, color = color, fontWeight = FontWeight.Bold, fontSize = if (big) 18.sp else 22.sp, modifier = Modifier.rise(enter(t, 600f)))
        Big(title, color, 28.sp, t, 800f)
        Text(sub, color = color.copy(alpha = 0.85f), fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp).rise(enter(t, 1000f)))
        Small(line, t, 1500f)
    }
}

private data class Row4(val art: String?, val title: String, val sub: String)

@Composable
private fun BoxScope.RankedList(head: String, rows: List<Row4>, color: Color, t: Float) {
    Column(Modifier.align(Alignment.Center).fillMaxWidth()) {
        Big(head, color, 26.sp, t, 0f)
        Spacer(Modifier.height(20.dp))
        rows.forEachIndexed { i, r ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp).graphicsLayer { val p = enter(t, 400f + i * 220f); alpha = p; translationX = (1f - p) * 220f }
                    .storyCard(RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${i + 1}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                AsyncImage(r.art, null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.08f)))
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text(r.title, color = color, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(r.sub, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ── The crate ───────────────────────────────────────────────────────────────

@Composable
private fun BoxScope.Crate(albums: Int, art: String?, t: Float) {
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(290.dp), contentAlignment = Alignment.Center) {
            // Sleeves stacked in a crate, the front one carrying a record.
            for (k in 3 downTo 0) {
                val p = enter(t, k * 160f, 700f)
                Box(
                    Modifier.size(250.dp).offset(x = (k * 6).dp, y = (-k * 8).dp)
                        .graphicsLayer { alpha = p; translationY = (1f - p) * 160f }
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(tone(-0.35f), tone(-0.72f))))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp)),
                )
            }
            val spin = t / 10f
            Box(
                Modifier.size(190.dp).graphicsLayer { rotationZ = spin; alpha = enter(t, 800f) }.clip(CircleShape)
                    .background(Brush.radialGradient(listOf(tone(0.25f), tone(-0.55f), tone(0.10f), tone(-0.75f)))),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(art, null, contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp).clip(CircleShape))
            }
        }
        Spacer(Modifier.height(26.dp))
        Big("You played ${grouped(albums.toLong())} albums", Pale, 32.sp, t, 1000f)
        Small("Dig through your crate to find your number one.", t, 1500f)
    }
}

// ── Listening hour ─────────────────────────────────────────────────────────

@Composable
private fun BoxScope.HourReveal(hour: Int, hours: List<Long>, t: Float) {
    val label = when (hour) { 0 -> "Midnight"; in 1..11 -> "$hour AM"; 12 -> "Midday"; else -> "${hour - 12} PM" }
    val max = (hours.maxOrNull() ?: 1L).coerceAtLeast(1L)
    Column(Modifier.align(Alignment.Center).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Your listening hour", color = Bright, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.rise(enter(t, 0f)))
        Big(label, Bright, 64.sp, t, 300f)
        Small(
            when (hour) { in 5..11 -> "Because you start the day with a song. Early and bright."; in 12..16 -> "Because the afternoon is when you turn it up."; in 17..20 -> "Because evenings were made for winding down with music."; else -> "Because the night is yours, and so is the soundtrack." },
            t, 900f,
        )
        Spacer(Modifier.height(26.dp))
        Row(Modifier.fillMaxWidth().height(120.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            hours.forEachIndexed { h, v ->
                val p = enter(t, 1300f + h * 35f, 500f)
                Box(
                    Modifier.weight(1f).fillMaxHeight((v.toFloat() / max * p).coerceAtLeast(0.03f)).clip(RoundedCornerShape(3.dp))
                        .background(if (h == hour) Bright else Color.White.copy(alpha = 0.35f)),
                )
            }
        }
    }
}

// ── The trading card pack ──────────────────────────────────────────────────

private val Holo: Brush get() = Brush.linearGradient(listOf(tone(0.78f), tone(0.52f), tone(0.92f), tone(0.62f), tone(0.80f)))

@Composable
private fun BoxScope.CardPack(artists: Int, t: Float) {
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        Big("You listened to ${grouped(artists.toLong())} artists", Pale, 30.sp, t, 0f)
        Small("Your top five are sealed inside.", t, 500f)
        Spacer(Modifier.height(26.dp))
        // The pack drops in, shimmers, then its top tears away.
        val drop = pop(t, 900f, 900f)
        val tear = enter(t, 3600f, 700f)
        val sheen = ((t / 1600f) % 1f)
        Box(Modifier.width(270.dp).aspectRatio(0.7f).graphicsLayer { scaleX = drop; scaleY = drop; alpha = drop.coerceIn(0f, 1f) }) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)).background(Holo).padding(14.dp)) {
                Column {
                    Text("Your\nTop 5\nArtists", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 50.sp, lineHeight = 46.sp, letterSpacing = (-1.5).sp)
                    Spacer(Modifier.weight(1f))
                    Row {
                        Text("TRADING CARD PACK", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 10.sp, modifier = Modifier.weight(1f))
                        Text("#1-5", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                    }
                }
                Image(painterResource(R.drawable.ic_audiomix_logo), null, Modifier.align(Alignment.TopEnd).size(22.dp).clip(RoundedCornerShape(22.dp)))
            }
            // The shimmer sweeping across the foil.
            Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp))) {
                val x = size.width * (sheen * 2f - 0.5f)
                drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent), start = Offset(x - 80f, 0f), end = Offset(x + 80f, size.height)))
            }
            // The torn-off strip, flying up and away.
            Box(
                Modifier.fillMaxWidth().height(18.dp).graphicsLayer { translationY = -tear * 260f; rotationZ = -tear * 18f; alpha = 1f - tear * 0.8f }
                    .background(Holo),
            )
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = Color.White.copy(alpha = 0.75f), fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
        Text(value, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun BoxScope.TopArtist(a: RankedEntry, topSong: Song?, t: Float, totalMs: Long) {
    // Sparkles twinkling round the number one card.
    Canvas(Modifier.fillMaxSize()) {
        for (k in 0 until 14) {
            val x = size.width * ((k * 0.37f + 0.1f) % 1f)
            val y = size.height * ((k * 0.61f + 0.2f) % 1f)
            val tw = (sin(t / 300f + k) * 0.5f + 0.5f)
            val r = 6f + 10f * tw
            drawLine(Cream.copy(alpha = tw), Offset(x - r, y), Offset(x + r, y), strokeWidth = 3f)
            drawLine(Cream.copy(alpha = tw), Offset(x, y - r), Offset(x, y + r), strokeWidth = 3f)
        }
    }
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        Big("Your top artist", Pale, 28.sp, t, 0f)
        Small("You spent ${grouped(a.ms / 60_000)} minutes with them.", t, 500f)
        Spacer(Modifier.height(18.dp))
        val p = pop(t, 900f, 1000f)
        Column(
            Modifier.width(310.dp).graphicsLayer { scaleX = p; scaleY = p; alpha = p.coerceIn(0f, 1f) }
                .clip(RoundedCornerShape(28.dp)).background(Holo).padding(4.dp)
                .clip(RoundedCornerShape(25.dp)).background(Brush.verticalGradient(listOf(tone(0.06f), tone(-0.35f)))).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AsyncImage(a.artworkUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.size(200.dp).clip(CircleShape).border(3.dp, Color.White.copy(alpha = 0.6f), CircleShape))
            Spacer(Modifier.height(12.dp))
            Text(a.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 30.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${(a.ms * 100f / totalMs.coerceAtLeast(1)).toInt()}% of everything you played", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            topSong?.let { Text("Top song: ${it.title}", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)) }
        }
    }
}

@Composable
private fun BoxScope.ArtistCircles(artists: List<RankedEntry>, t: Float) {
    Column(
        Modifier.align(Alignment.Center).fillMaxWidth().clip(CARD)
            .background(Brush.verticalGradient(listOf(tone(-0.30f), tone(-0.62f)))).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Your top artists", color = Pale, fontWeight = FontWeight.Bold, fontSize = 24.sp)
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().height(190.dp)) {
            val spots = listOf(Triple(0.0f, 0.0f, 118), Triple(0.55f, 0.08f, 92), Triple(0.04f, 0.62f, 66), Triple(0.38f, 0.6f, 62), Triple(0.7f, 0.62f, 58))
            artists.forEachIndexed { i, a ->
                val (x, y, d) = spots[i]
                val p = pop(t, 300f + i * 200f, 700f)
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                    AsyncImage(
                        a.artworkUrl, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.offset(maxWidth * x, maxHeight * y).size(d.dp).graphicsLayer { scaleX = p; scaleY = p }.clip(CircleShape).background(Color.White.copy(alpha = 0.1f)),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        artists.forEachIndexed { i, a ->
            Text("${i + 1} ${a.title}", color = Pale, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.rise(enter(t, 1300f + i * 150f)))
        }
    }
}

// ── In numbers ──────────────────────────────────────────────────────────────

@Composable
private fun BoxScope.Numbers(s: ReplaySummary, t: Float) {
    Column(Modifier.align(Alignment.Center).fillMaxWidth()) {
        Big("Your ${s.periodWord()} in numbers", Cream, 30.sp, t, 0f)
        Spacer(Modifier.height(20.dp))
        val tiles = listOf("songs" to s.distinctSongs, "artists" to s.distinctArtists, "albums" to s.distinctAlbums, "plays" to s.totalPlays)
        tiles.chunked(2).forEachIndexed { row, pair ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEachIndexed { col, (label, value) ->
                    val at = 350f + (row * 2 + col) * 180f
                    Column(Modifier.weight(1f).zoom(pop(t, at, 900f)).storyCard().padding(vertical = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(grouped((value * enter(t, at, 1_500f)).toLong()), color = Bright, fontSize = 40.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// ── The biggest day ────────────────────────────────────────────────────────

private fun dayName(day: String): String = runCatching {
    val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ENGLISH).parse(day)!!
    java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.ENGLISH).format(date)
}.getOrDefault(day)

@Composable
private fun BoxScope.BigDay(day: String, ms: Long, t: Float) {
    Column(Modifier.align(Alignment.Center).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Big("One day stood out", Cream, 30.sp, t, 0f)
        Spacer(Modifier.height(22.dp))
        Column(Modifier.fillMaxWidth().zoom(pop(t, 500f, 1_000f)).storyCard().padding(horizontal = 20.dp, vertical = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(dayName(day), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Text(grouped((ms / 60_000 * enter(t, 700f, 1_800f)).toLong()), color = Bright, fontSize = 68.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text("minutes in one day", color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Small("Your biggest day of listening.", t, 1400f)
    }
}

// ── Morning, afternoon, evening, night ─────────────────────────────────────

@Composable
private fun BoxScope.DayParts(hours: List<Long>, t: Float) {
    val parts = listOf("Morning" to (5..11), "Afternoon" to (12..16), "Evening" to (17..20), "Night" to (21..28))
        .map { (name, range) -> name to range.sumOf { hours.getOrNull(it % 24) ?: 0L } }
    val total = parts.sumOf { it.second }.coerceAtLeast(1L)
    val best = parts.maxOf { it.second }
    Column(Modifier.align(Alignment.Center).fillMaxWidth()) {
        Big("Around the clock", Cream, 30.sp, t, 0f)
        Spacer(Modifier.height(20.dp))
        parts.forEachIndexed { i, (name, v) ->
            val at = 450f + i * 220f
            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).rise(enter(t, at)).storyCard(RoundedCornerShape(22.dp)).padding(horizontal = 18.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("${v * 100 / total}%", color = Bright, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(10.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))) {
                    Box(
                        Modifier.fillMaxWidth(v.toFloat() / total * enter(t, at + 200f, 1_200f)).fillMaxHeight().clip(CircleShape)
                            .background(if (v == best) Bright else Light),
                    )
                }
            }
        }
    }
}

// ── The summary ─────────────────────────────────────────────────────────────

@Composable
private fun BoxScope.Summary(s: ReplaySummary, name: String, t: Float) {
    Column(
        Modifier.align(Alignment.Center).fillMaxWidth().zoom(0.92f + 0.08f * enter(t, 0f, 700f))
            .storyCard().padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_audiomix_logo), null, Modifier.size(28.dp).clip(com.music.bitchord.ui.appCorner(8)))
            Text("Audiomix Replay", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(start = 10.dp))
        }
        Spacer(Modifier.height(14.dp))
        AsyncImage(
            s.artists.firstOrNull()?.artworkUrl ?: s.songs.firstOrNull()?.song?.thumbnailUrl, null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.08f)),
        )
        Spacer(Modifier.height(14.dp))
        Row {
            Column(Modifier.weight(1f)) {
                Text("Top Artists", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                s.artists.take(5).forEachIndexed { i, a -> Text("${i + 1} ${a.title}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.rise(enter(t, 500f + i * 120f))) }
            }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text("Top Songs", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                s.songs.take(5).forEachIndexed { i, r -> Text("${i + 1} ${r.song.title}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.rise(enter(t, 800f + i * 120f))) }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row {
            Column(Modifier.weight(1f)) {
                Text("Minutes Listened", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(grouped(s.minutes), color = Bright, fontWeight = FontWeight.Bold, fontSize = 28.sp)
            }
            s.genres.firstOrNull()?.let { g ->
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text("Top Genre", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(g.title, color = Soft, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ── Soundtrack from inside a page ───────────────────────────────────────────

/** Lets a page change the song, for the card on top of a stack. */
private val LocalPickTrack = androidx.compose.runtime.staticCompositionLocalOf<(Song?) -> Unit> { {} }

// ── A stack of cards: swipe the top one away, tap to flip it ───────────────

@Composable
private fun SwipeStack(
    count: Int,
    width: Dp,
    ratio: Float,
    onTop: (Int) -> Unit,
    front: @Composable (Int) -> Unit,
    back: @Composable (Int) -> Unit,
) {
    var top by remember { mutableStateOf(0) }
    val drag = remember { androidx.compose.animation.core.Animatable(0f) }
    var flipped by remember(top) { mutableStateOf(false) }
    val flip by androidx.compose.animation.core.animateFloatAsState(
        if (flipped) 180f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.75f, stiffness = 260f), label = "flip",
    )
    val scope = rememberCoroutineScope()
    LaunchedEffect(top) { if (top < count) onTop(top) }
    Box(Modifier.width(width).aspectRatio(ratio), contentAlignment = Alignment.Center) {
        // Drawn back to front: the cards under the top one peek out, tilted.
        for (k in (count - 1) downTo top) {
            val depth = k - top
            val isTop = depth == 0
            val pull = (kotlin.math.abs(drag.value) / 600f).coerceIn(0f, 1f)
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (isTop) {
                            translationX = drag.value
                            rotationZ = drag.value / 22f
                            rotationY = flip
                            cameraDistance = 16f * density
                        } else {
                            // The next cards rise up as the top one leaves.
                            val d = depth - pull
                            scaleX = 1f - 0.05f * d; scaleY = 1f - 0.05f * d
                            translationY = 26.dp.toPx() * d
                            rotationZ = (if (k % 2 == 0) 3f else -3f) * d
                        }
                    }
                    .then(
                        if (isTop) Modifier.pointerInput(top) {
                            detectHorizontalDragGestures(
                                onHorizontalDrag = { c, amount -> c.consume(); scope.launch { drag.snapTo(drag.value + amount) } },
                                onDragEnd = {
                                    scope.launch {
                                        if (kotlin.math.abs(drag.value) > 220f) {
                                            drag.animateTo(if (drag.value > 0) 1600f else -1600f, tween(260))
                                            top++
                                            drag.snapTo(0f)
                                        } else {
                                            drag.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 300f))
                                        }
                                    }
                                },
                            )
                        }.pointerInput(top) { detectTapGestures(onTap = { flipped = !flipped }) } else Modifier,
                    ),
            ) {
                if (isTop && flip > 90f) {
                    Box(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }) { back(k) }
                } else front(k)
            }
        }
        if (top >= count) {
            Text("That's the pack. Swipe up.", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
    }
}

// ── Top artists, as a stack of cards ───────────────────────────────────────

@Composable
private fun BoxScope.ArtistStack(stack: List<RankedEntry>, first: Int, songOf: (String?) -> Song?, t: Float, totalMs: Long) {
    val pick = LocalPickTrack.current
    var shown by remember { mutableStateOf(0) }
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("#${first - shown.coerceAtMost(stack.lastIndex)}", color = Pale, fontWeight = FontWeight.Bold, fontSize = 26.sp, modifier = Modifier.rise(enter(t, 0f)))
        Spacer(Modifier.height(14.dp))
        Box(Modifier.rise(enter(t, 200f, 900f), by = 200.dp)) {
            SwipeStack(
                count = stack.size, width = 300.dp, ratio = 0.74f,
                onTop = { i -> shown = i; pick(songOf(stack[i].title)) },
                front = { i -> ArtistFront(stack[i], first - i, songOf(stack[i].title)) },
                back = { i -> ArtistBack(stack[i], first - i, songOf(stack[i].title), totalMs) },
            )
        }
        Spacer(Modifier.height(20.dp))
        Text("Tap to flip\nSwipe sideways for the next card", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.rise(enter(t, 900f)))
    }
}

private val CardFace: Brush get() = Brush.verticalGradient(listOf(tone(0.14f), tone(-0.16f), tone(-0.45f)))

@Composable
private fun ArtistFront(a: RankedEntry, rank: Int, topSong: Song?) {
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(30.dp)).background(Holo).padding(5.dp).clip(RoundedCornerShape(28.dp)).background(CardFace)) {
        Column(Modifier.fillMaxSize().padding(18.dp)) {
            AsyncImage(
                a.artworkUrl, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape).border(3.dp, Color.White.copy(alpha = 0.5f), CircleShape).background(Color.White.copy(alpha = 0.1f)),
            )
            Spacer(Modifier.weight(1f))
            Text(a.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 32.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 8.dp)) {
                Stat("RANK", "#$rank", Modifier.weight(1f))
                Stat("MINUTES", grouped(a.ms / 60_000), Modifier.weight(1f))
            }
        }
        Image(painterResource(R.drawable.ic_audiomix_logo), null, Modifier.align(Alignment.TopEnd).padding(12.dp).size(24.dp).clip(com.music.bitchord.ui.appCorner(7)))
    }
}

@Composable
private fun ArtistBack(a: RankedEntry, rank: Int, topSong: Song?, totalMs: Long) {
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(30.dp)).background(Holo).padding(5.dp).clip(RoundedCornerShape(28.dp)).background(CardFace)) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Text(a.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 30.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.5f)))
            Spacer(Modifier.height(14.dp))
            Row { Stat("MINUTES", grouped(a.ms / 60_000), Modifier.weight(1f)); Stat("TRACKS PLAYED", grouped(a.plays.toLong()), Modifier.weight(1f)) }
            Spacer(Modifier.height(14.dp))
            Row {
                Stat("SHARE OF TIME", "${(a.ms * 100f / totalMs.coerceAtLeast(1)).toInt()}%", Modifier.weight(1f))
                Stat("LISTENING POWER", "${(1000 - rank * 37).coerceAtLeast(500)}/1000", Modifier.weight(1f))
            }
            Spacer(Modifier.weight(1f))
            if (topSong != null) Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(topSong.thumbnailUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp).clip(RoundedCornerShape(22.dp)))
                Column(Modifier.padding(start = 10.dp)) {
                    Text("TOP SONG", color = Color.White.copy(alpha = 0.75f), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text(topSong.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ── Top albums, a crate to flip through ────────────────────────────────────

@Composable
private fun BoxScope.AlbumStack(albums: List<RankedEntry>, songs: List<Song>, t: Float) {
    val pick = LocalPickTrack.current
    var shown by remember { mutableStateOf(0) }
    val n = albums.size
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        val a = albums[shown.coerceAtMost(n - 1)]
        val rank = n - shown.coerceAtMost(n - 1)
        Text(if (rank == 1) "Your top album" else "Your #$rank album", color = Pale, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Spacer(Modifier.height(14.dp))
        Box(Modifier.rise(enter(t, 0f, 900f), by = 200.dp)) {
            SwipeStack(
                count = n, width = 290.dp, ratio = 1f,
                onTop = { i ->
                    shown = i
                    val al = albums[i]
                    pick(songs.firstOrNull { it.albumName.equals(al.title, true) } ?: songs.firstOrNull { s -> al.subtitle?.let { s.artist.contains(it, true) } == true })
                },
                front = { i ->
                    AsyncImage(albums[i].artworkUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)).background(tone(-0.35f)))
                },
                back = { i ->
                    Column(
                        Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)).background(CardFace).padding(20.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(albums[i].title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 26.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(albums[i].subtitle.orEmpty(), color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(16.dp))
                        Row { Stat("MINUTES", grouped(albums[i].ms / 60_000), Modifier.weight(1f)); Stat("PLAYS", grouped(albums[i].plays.toLong()), Modifier.weight(1f)) }
                    }
                },
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(a.title, color = Pale, fontWeight = FontWeight.Bold, fontSize = 26.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(a.subtitle.orEmpty(), color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text("← Swipe to browse →   ·   Tap to flip", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
    }
}
