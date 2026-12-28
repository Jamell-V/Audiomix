package com.music.bitchord.ui.replay

import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.foundation.basicMarquee
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.CubicBezierEasing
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
    /** The page to send, with the picture of it exactly as it is on screen. */
    onShare: (ReplayStoryPage, android.graphics.Bitmap?) -> Unit,
    paused: Boolean = false,
    /** Plays a page's song from its chorus; null stops the music. */
    onSoundtrack: ((Song?) -> Unit)? = null,
    /** Whose Replay it is, for "Buckle up". */
    holder: String = "",
    /** Every reveal finished and nothing moving on its own: for the update pictures. */
    still: Boolean = false,
    /** For the update pictures: open on a surprise. */
    surpriseFirst: Boolean = false,
) {
    val mix = remember { StoryMix.deal() }
    val calm by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val reduceMotion = calm || still
    val pages = remember(summary, holder) { buildPages(summary, holder, mix) }
    val first = remember(pages) {
        when {
            surpriseFirst -> pages.indexOfFirst { it.surprise }
            start == ReplayStoryPage.INTRO -> 0
            else -> pages.indexOfFirst { it.share == start }
        }.coerceAtLeast(0)
    }
    val pager = rememberPagerState(initialPage = first) { pages.size }
    val scope = rememberCoroutineScope()
    var held by remember { mutableStateOf(false) }
    val press by animateFloatAsState(if (held) 0.975f else 1f, spring(dampingRatio = 0.8f, stiffness = 200f), label = "press")
    var muted by remember { mutableStateOf(false) }
    // While the page's picture is taken, the buttons over it step out of the way.
    var snapping by remember { mutableStateOf(false) }
    val view = androidx.compose.ui.platform.LocalView.current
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
    LaunchedEffect(current, held, paused, snapping, pager.isScrollInProgress) {
        if (held || paused || snapping || still || pager.isScrollInProgress) return@LaunchedEffect
        val len = pages[current].ms
        val remaining = ((1f - progress) * len).toInt().coerceAtLeast(0)
        animate(progress, 1f, animationSpec = tween(remaining, easing = LinearEasing)) { v, _ -> progress = v }
        // On its own scope: this effect restarts as soon as the pager moves, which would stop the move.
        if (current < pages.lastIndex) scope.launch { pager.animateScrollToPage(current + 1, animationSpec = Glide) }
    }

    // The soundtrack follows the page on screen, or the card on top of a stack.
    var picked by remember { mutableStateOf<Song?>(null) }
    LaunchedEffect(current) { picked = null }
    val track = picked ?: pages[current].song
    LaunchedEffect(track?.videoId, muted) { onSoundtrack?.invoke(if (muted) null else track) }
    DisposableEffect(Unit) { onDispose { onSoundtrack?.invoke(null) } }

    // On TV the remote's left and right (or up and down) turn the pages; OK goes on.
    val tv = remember { com.music.bitchord.beta.isTelevision(view.context) }
    val keys = remember { androidx.compose.ui.focus.FocusRequester() }
    if (tv) androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(150); runCatching { keys.requestFocus() } }
    val remote = if (!tv) Modifier else Modifier
        .onPreviewKeyEvent { e ->
            val by = when (e.key) {
                Key.DirectionRight, Key.DirectionDown, Key.DirectionCenter, Key.Enter -> 1
                Key.DirectionLeft, Key.DirectionUp -> -1
                else -> return@onPreviewKeyEvent false
            }
            if (e.type == KeyEventType.KeyUp) {
                val to = pager.currentPage + by
                if (to > pages.lastIndex) onClose()
                else if (to >= 0) scope.launch { pager.animateScrollToPage(to, animationSpec = Glide) }
            }
            true
        }
        .focusRequester(keys)
        .focusable()
    Box(Modifier.fillMaxSize().background(Ink).then(remote)) {
        // Each page's own ground; as you slide, one melts softly into the next where it lies.
        val here by remember { derivedStateOf { (pager.currentPage + pager.currentPageOffsetFraction).coerceAtLeast(0f) } }
        val under = here.toInt().coerceAtMost(pages.lastIndex)
        StoryGround(mix, under, { clockMs }, still = reduceMotion) { 1f }
        if (under < pages.lastIndex) {
            StoryGround(mix, under + 1, { clockMs }, still = reduceMotion) {
                FastOutSlowInEasing.transform((pager.currentPage + pager.currentPageOffsetFraction - under).coerceIn(0f, 1f))
            }
        }
        VerticalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
            flingBehavior = PagerDefaults.flingBehavior(state = pager, snapAnimationSpec = spring(dampingRatio = 1f, stiffness = 90f)),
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
                    turnPage(mix.turn, off)
                    // The page gives a little under the finger.
                    scaleX *= press; scaleY *= press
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
                if (i == current) StorySprinkle(p.sprinkle, mix.seed + i, t)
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
            Modifier.graphicsLayer { alpha = if (snapping) 0f else 1f }.fillMaxWidth().windowInsetsPadding(com.music.bitchord.ui.theme.stableStatusBarInsets()).padding(horizontal = 10.dp, vertical = 8.dp),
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
                            maxLines = 1, modifier = Modifier.padding(start = 6.dp).width(180.dp).basicMarquee(iterations = Int.MAX_VALUE),
                        )
                    }
                } else {
                    Image(painterResource(R.drawable.ic_audiomix_logo), null, Modifier.size(28.dp).clip(com.music.bitchord.ui.appCorner(8)))
                }
            }
            Icon(
                com.music.bitchord.ui.icons.PrismGlyphs.Share, "Share", tint = Color.White,
                modifier = Modifier.size(44.dp).clip(CircleShape).clickable {
                    if (snapping) return@clickable
                    val card = pages[current].share
                    scope.launch {
                        snapping = true
                        // Two frames, so the picture is of the page without its buttons.
                        withFrameNanos { }
                        withFrameNanos { }
                        kotlinx.coroutines.delay(60)
                        val picture = snapshot(view)
                        snapping = false
                        onShare(card, picture)
                    }
                }.padding(11.dp),
            )
            Icon(
                if (muted) com.music.bitchord.ui.icons.PrismGlyphs.VolumeOff else com.music.bitchord.ui.icons.PrismGlyphs.VolumeUp, "Sound", tint = Color.White,
                modifier = Modifier.size(44.dp).clip(CircleShape).clickable { muted = !muted }.padding(10.dp),
            )
        }

        // Bottom: next, share, and the page's progress as one thin line.
        Box(Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = if (snapping) 0f else 1f }.fillMaxWidth().navigationBarsPadding().padding(bottom = 14.dp)) {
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

/** What [view] is showing, read straight off the window: the page exactly as it looks. */
private suspend fun snapshot(view: android.view.View): android.graphics.Bitmap? {
    var context: android.content.Context? = view.context
    while (context is android.content.ContextWrapper && context !is android.app.Activity) context = context.baseContext
    val window = (context as? android.app.Activity)?.window ?: return null
    if (view.width <= 0 || view.height <= 0) return null
    val at = IntArray(2).also { view.getLocationInWindow(it) }
    val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
    return kotlin.coroutines.suspendCoroutine { done ->
        runCatching {
            android.view.PixelCopy.request(
                window,
                android.graphics.Rect(at[0], at[1], at[0] + view.width, at[1] + view.height),
                bitmap,
                { result -> done.resumeWith(Result.success(bitmap.takeIf { result == android.view.PixelCopy.SUCCESS })) },
                android.os.Handler(android.os.Looper.getMainLooper()),
            )
        }.onFailure { done.resumeWith(Result.success(null)) }
    }
}

// ── Pages ───────────────────────────────────────────────────────────────────

private val Ink: Color get() = lerp(StoryMix.current.accent, Color.Black, 0.88f)

/** Lighter and darker steps of the chosen colour: white mixed in above 0, black below. */
private fun tone(x: Float): Color = if (x >= 0f) lerp(StoryMix.current.accent, Color.White, x) else lerp(StoryMix.current.accent, Color.Black, -x)

private fun other(x: Float): Color = lerp(StoryMix.current.second, Color.White, x)

private val Pale: Color get() = tone(0.62f)
private val Bright: Color get() = tone(0.76f)
private val Cream: Color get() = tone(0.88f)
private val Soft: Color get() = other(0.66f)
private val Light: Color get() = tone(0.52f)

private val Glide = tween<Float>(1_000, easing = CubicBezierEasing(0.33f, 0f, 0.15f, 1f))
private val CARD: Shape get() = RoundedCornerShape(StoryMix.current.corner.dp)

/** A story card: a tonal surface, or a pane when glass is on. */
private fun Modifier.storyCard(shape: Shape = CARD): Modifier = clip(shape)
    .background(
        when {
            GlassLook.level != 0 -> Brush.linearGradient(listOf(glassFill(tone(0.30f).copy(alpha = 0.50f)), glassFill(tone(0.30f).copy(alpha = 0.50f))))
            StoryMix.current.face == 0 -> Brush.linearGradient(listOf(tone(-0.50f).copy(alpha = 0.88f), tone(-0.50f).copy(alpha = 0.88f)))
            StoryMix.current.face == 1 -> Brush.linearGradient(listOf(tone(-0.30f).copy(alpha = 0.85f), lerp(StoryMix.current.second, Color.Black, 0.55f).copy(alpha = 0.85f)))
            else -> Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.07f)))
        },
    )
    .glassPane(shape)

private class Page(
    val ms: Float,
    val song: Song?,
    val share: ReplayStoryPage,
    val shareable: Boolean = false,
    val sprinkle: Int = 0,
    val surprise: Boolean = false,
    val draw: @Composable BoxScope.(t: Float) -> Unit,
)

/**
 * The pages of one opening. Every choice comes from [mix]'s seed, so the story holds still while
 * it is open and is dealt afresh the next time: its words, the order of its chapters, how each
 * chapter is told, and which surprises are slipped in where.
 */
private fun buildPages(s: ReplaySummary, holder: String, mix: StoryMix): List<Page> {
    val dice = kotlin.random.Random(mix.seed + 7)
    val songs = s.songs
    val top = songs.firstOrNull()?.song
    fun songOf(artist: String?): Song? = artist?.let { a -> songs.firstOrNull { it.song.artist.contains(a, ignoreCase = true) }?.song }
    fun any(): Song? = if (songs.isEmpty()) null else songs[dice.nextInt(songs.size)].song
    fun sprinkle(): Int = if (dice.nextInt(5) < 2) 1 + dice.nextInt(5) else 0
    val name = holder.ifBlank { "you" }
    val span = s.periodWord()
    val thisSpan = if (s.period.name == "ALL_TIME") "all this time" else if (s.period.name == "TODAY") "today" else "this $span"
    fun times(n: Int) = if (n == 1) "once" else if (n == 2) "twice" else "$n times"

    val intro = run {
        val line = dice.oneOf("Buckle up, $name", "Here we go, $name", "Ready, $name?", "Press play, $name", "Your story, $name", "Lights down, $name", "Turn it up, $name", "Hello again, $name")
        val song = top
        when (dice.nextInt(3)) {
            0 -> Page(5_500f, song, ReplayStoryPage.INTRO, sprinkle = sprinkle()) { t -> BuckleUp(line, t) }
            1 -> Page(6_000f, song, ReplayStoryPage.INTRO, sprinkle = sprinkle()) { t -> Countdown("Your $span, played back.", line, t) }
            else -> Page(6_000f, song, ReplayStoryPage.INTRO) { t -> Gift("Something is inside.", line, t) }
        }
    }

    val chapters = mutableListOf<List<Page>>()

    // The minutes, tallied.
    chapters += buildList<Page> {
        val song = any()
        val head = dice.oneOf("You listened a lot $thisSpan", "The music barely stopped", "Your speaker earned its rest", "That was a lot of listening", "Time well spent", "You and the play button: close friends")
        val sub = dice.oneOf("We kept a tally.", "We were counting.", "Here comes the number.", "Take a guess.", "Hold on to something.")
        add(Page(4_000f, song, ReplayStoryPage.MINUTES, sprinkle = sprinkle()) { t -> Centered(t) { Big(head, Bright, 36.sp, t, 0f); Small(sub, t, 600f) } })
        val cheers = dice.oneOf(listOf("Nice", "Stupendous", "Wow wow wow"), listOf("Warming up", "Look at you", "Legendary"), listOf("Good", "Better", "Unbelievable"), listOf("Okay", "Oh my", "Stop it now"), listOf("Sweet", "Serious", "Champion"))
        val cheer = dice.oneOf("Every one of them counted.", "That's dedication.", "Your ears say thank you.", "Not a minute wasted.", "Keep it spinning.")
        add(
            when (dice.nextInt(3)) {
                0 -> Page(8_000f, song, ReplayStoryPage.MINUTES, true, sprinkle()) { t -> Tally(s.minutes, cheers, t) }
                1 -> Page(7_000f, song, ReplayStoryPage.MINUTES, true, sprinkle()) { t -> RingTally(s.minutes, cheer, t) }
                else -> Page(7_000f, song, ReplayStoryPage.MINUTES, true, sprinkle()) { t -> RollTally(s.minutes, cheers.last(), t) }
            },
        )
    }

    if (s.genres.isNotEmpty()) chapters += buildList<Page> {
        val song = any()
        val n = s.genres.size
        val head = dice.oneOf("You jumped between $n genres", "$n genres, one pair of ears", "Your taste took $n turns", "You visited $n sounds", "$n flavours of music")
        val sub = dice.oneOf("Your calves must be sore.", "No passport needed.", "Variety suits you.", "Some stayed longer than others.", "Let's see the favourites.")
        val list = dice.oneOf("Your top genres", "The sounds you chose", "What you reached for", "Your sound, ranked")
        add(Page(4_000f, song, ReplayStoryPage.GENRES, sprinkle = sprinkle()) { t -> Centered(t) { Big(head, Soft, 36.sp, t, 0f); Small(sub, t, 700f) } })
        add(
            if (dice.nextBoolean() || n < 2) Page(8_000f, song, ReplayStoryPage.GENRES, true, sprinkle()) { t -> GenreList(s.genres, list, t) }
            else Page(8_000f, song, ReplayStoryPage.GENRES, true, sprinkle()) { t -> Donut(list, s.genres.take(5).map { it.title to it.ms }, t) },
        )
    }

    // Sound status.
    chapters += buildList<Page> {
        val song = any()
        val status = soundStatus(s)
        val line = dice.oneOf("You and your music had chemistry", "There was a spark", "This looks serious", "Your music has been talking about you", "Something is going on between you and these songs")
        val ask = dice.oneOf("So, what's your sound status?", "Let's make it official.", "Shall we name it?", "Here's what we see.")
        add(Page(4_500f, song, ReplayStoryPage.HABITS) { t -> Chemistry(line, ask, t) })
        add(Page(8_000f, song, ReplayStoryPage.HABITS, true, sprinkle()) { t -> StatusReveal(status, t) })
    }

    // The countdown to your top song.
    if (songs.isNotEmpty()) chapters += buildList<Page> {
        val kept = grouped(s.distinctSongs.toLong())
        val head = dice.oneOf("$kept songs kept you company", "$kept songs came by", "You played $kept different songs", "$kept songs, and a favourite")
        val sub = dice.oneOf("But one rose above them all. Cue the countdown.", "Only one can wear the crown.", "Let's count down to the big one.", "You might know which one won.")
        add(Page(4_500f, any(), ReplayStoryPage.SONGS, sprinkle = sprinkle()) { t -> Centered(t) { Big(head, Soft, 34.sp, t, 0f); Small(sub, t, 900f) } })
        val opening = dice.nextInt(SONG_LOOKS)
        for (rank in songs.size.coerceAtMost(5) downTo 2) {
            val r = songs[rank - 1]
            val line = dice.oneOf("You played this ${times(r.plays)}.", "Played ${times(r.plays)}, loved every time.", "It came back ${times(r.plays)}.", "${times(r.plays).replaceFirstChar { it.uppercase() }} on your watch.")
            val kicker = dice.oneOf("#$rank", "Number $rank", "In place $rank", "$rank")
            add(Page(5_000f, r.song, ReplayStoryPage.SONGS) { t -> CoverReveal(kicker, r.song.thumbnailUrl, r.song.title, r.song.artist, line, Soft, t, look = (opening + rank) % SONG_LOOKS, rank = rank) })
        }
        val one = songs.first()
        val crown = dice.oneOf("Your top song", "The winner", "Your number one", "The one and only", "Champion song")
        val won = dice.oneOf("Nothing came close.", "No contest.", "It owned your $span.", "You couldn't let it go.")
        add(Page(7_000f, one.song, ReplayStoryPage.SONGS, true, 1) { t ->
            CoverReveal(crown, one.song.thumbnailUrl, one.song.title, one.song.artist, "${if (one.plays == 1) "1 play" else "${one.plays} plays"}, ${grouped(one.ms / 60_000)} minutes. $won", Cream, t, big = true, look = opening, rank = 1)
        })
        val head2 = dice.oneOf("Your top songs", "The ones on repeat", "Your five favourites", "Songs that stayed")
        val five = songs.take(5)
        val arts = five.map { it.song.thumbnailUrl }
        val titles = five.map { it.song.title }
        add(
            when (dice.nextInt(3)) {
                0 -> Page(8_000f, one.song, ReplayStoryPage.SONGS, true) { t -> RankedList(head2, five.map { Row4(it.song.thumbnailUrl, it.song.title, it.song.artist) }, Soft, t) }
                1 -> Page(8_000f, one.song, ReplayStoryPage.SONGS, true) { t -> Podium(head2, arts, titles, t) }
                else -> Page(8_000f, one.song, ReplayStoryPage.SONGS, true) { t -> Mosaic(head2, arts, titles, t) }
            },
        )
    }

    // The crate of albums.
    if (s.albums.isNotEmpty()) chapters += buildList<Page> {
        val first = s.albums.first()
        val song = songOf(first.subtitle) ?: top
        add(Page(5_000f, song, ReplayStoryPage.ALBUMS) { t -> Crate(s.distinctAlbums, first.artworkUrl, t) })
        if (dice.nextBoolean()) add(Page(14_000f, song, ReplayStoryPage.ALBUMS, true) { t -> AlbumStack(s.albums.take(5).reversed(), songs.map { it.song }, t) })
        val head = dice.oneOf("Your top albums", "Records you lived in", "Front to back favourites", "Your shelf")
        val five = s.albums.take(5)
        val arts = five.map { it.artworkUrl }
        val titles = five.map { it.title }
        add(
            when (dice.nextInt(3)) {
                0 -> Page(8_000f, song, ReplayStoryPage.ALBUMS, true) { t -> RankedList(head, five.map { Row4(it.artworkUrl, it.title, it.subtitle.orEmpty()) }, Pale, t) }
                1 -> Page(8_000f, song, ReplayStoryPage.ALBUMS, true) { t -> Podium(head, arts, titles, t) }
                else -> Page(8_000f, song, ReplayStoryPage.ALBUMS, true) { t -> Mosaic(head, arts, titles, t) }
            },
        )
    }

    // When you listen.
    s.peakHour?.let { hour ->
        chapters += buildList<Page> {
            val song = any()
            val head = dice.oneOf("We booked you a one way ticket to your listening hour", "There's one hour that's all yours", "Your music has a favourite time", "Guess when you press play most")
            val sub = dice.oneOf("Window seat, you're welcome.", "Check the clock.", "Right on time.", "Not a minute late.")
            add(Page(5_000f, song, ReplayStoryPage.HABITS) { t -> Centered(t) { Big(head, Bright, 30.sp, t, 0f); Small(sub, t, 900f) } })
            add(Page(7_000f, song, ReplayStoryPage.HABITS, true, sprinkle()) { t -> HourReveal(hour, s.hourOfDay, t) })
        }
    }

    // The artists, sealed in a trading card pack.
    if (s.artists.isNotEmpty()) chapters += buildList<Page> {
        val a1 = s.artists.first()
        add(Page(6_000f, songOf(a1.title) ?: top, ReplayStoryPage.ARTISTS) { t -> CardPack(s.distinctArtists, t) })
        val stack = s.artists.take(5).drop(1).reversed()
        if (stack.isNotEmpty() && dice.nextBoolean()) add(Page(14_000f, songOf(stack.first().title) ?: top, ReplayStoryPage.ARTISTS) { t -> ArtistStack(stack, s.artists.size.coerceAtMost(5), ::songOf, t, s.totalMs) })
        add(Page(7_500f, songOf(a1.title) ?: top, ReplayStoryPage.ARTISTS, true, sprinkle()) { t -> TopArtist(a1, songOf(a1.title), t, s.totalMs) })
        val head = dice.oneOf("Your top artists", "The voices you kept", "Your line-up", "Who had your ear")
        val five = s.artists.take(5)
        val arts = five.map { it.artworkUrl }
        val titles = five.map { it.title }
        add(
            when (dice.nextInt(3)) {
                0 -> Page(8_000f, songOf(a1.title) ?: top, ReplayStoryPage.ARTISTS, true) { t -> ArtistCircles(five, t) }
                1 -> Page(8_000f, songOf(a1.title) ?: top, ReplayStoryPage.ARTISTS, true) { t -> Podium(head, arts, titles, t) }
                else -> Page(8_000f, songOf(a1.title) ?: top, ReplayStoryPage.ARTISTS, true) { t -> Mosaic(head, arts, titles, t) }
            },
        )
    }

    // Numbers, the biggest day and the clock.
    run {
        val song = any()
        val head = dice.oneOf("Your $span in numbers", "The count", "By the numbers", "Add it all up")
        val tiles = listOf("songs" to s.distinctSongs, "artists" to s.distinctArtists, "albums" to s.distinctAlbums, "plays" to s.totalPlays)
        val extra = sprinkle()
        chapters += listOf<Page>(
            if (dice.nextBoolean()) Page(7_000f, song, ReplayStoryPage.HABITS, sprinkle = extra) { t -> Numbers(s, t) }
            else Page(7_000f, song, ReplayStoryPage.HABITS, sprinkle = extra) { t -> Coins(head, tiles, t) },
        )
    }
    s.busiestDay?.let { day ->
        val song = any()
        val head = dice.oneOf("One day stood out", "Your biggest day", "Remember this one?", "The day you couldn't stop")
        val extra = sprinkle()
        chapters += listOf<Page>(
            if (dice.nextBoolean()) Page(6_500f, song, ReplayStoryPage.HABITS, sprinkle = extra) { t -> BigDay(day, s.busiestDayMs, t) }
            else Page(6_500f, song, ReplayStoryPage.HABITS, sprinkle = extra) { t -> CalendarDay(head, day, s.busiestDayMs / 60_000, t) },
        )
    }
    if (s.hourOfDay.sum() > 0) {
        val song = any()
        val parts = listOf("Morning" to (5..11), "Afternoon" to (12..16), "Evening" to (17..20), "Night" to (21..28))
            .map { (part, range) -> part to range.sumOf { s.hourOfDay.getOrNull(it % 24) ?: 0L } }
        val head = dice.oneOf("Around the clock", "Your day in music", "Sun up to lights out", "When the songs played")
        chapters += listOf<Page>(
            if (dice.nextBoolean()) Page(7_500f, song, ReplayStoryPage.HABITS) { t -> DayParts(s.hourOfDay, t) }
            else Page(7_500f, song, ReplayStoryPage.HABITS) { t -> Donut(head, parts, t) },
        )
    }

    // ── The surprises: three or four of these, never the same set in the same places. ──
    val surprises = buildList<() -> Page> {
        if (songs.size >= 3) add {
            val order = listOf(0, 1, 2).shuffled(dice)
            val ask = dice.oneOf("Which one did you play most?", "Can you spot your number one?", "One of these won. Which?")
            Page(12_000f, any(), ReplayStoryPage.SONGS, surprise = true) { t -> GuessGame(songs.take(3), order, ask, t) }
        }
        if (s.artists.isNotEmpty()) add {
            val a = s.artists.first()
            val title = dice.oneOf("A secret card", "Something hidden", "Wipe to find out")
            Page(12_000f, songOf(a.title) ?: top, ReplayStoryPage.ARTISTS, surprise = true) { t ->
                ScratchCard(title, a.title, "had more of your time than anyone: ${grouped(a.ms / 60_000)} minutes.", t, t > 60_000f)
            }
        }
        add {
            val title = dice.oneOf("Your music fortune", "What's coming next", "A word from your playlist")
            val fortune = dice.oneOf(
                "A song you haven't met yet is about to become your favourite.",
                "Someone will ask you what's playing, and you'll be proud to say.",
                "Your next party will need exactly your queue.",
                "An old favourite is on its way back to you.",
                "The right chorus will find you on a hard day.",
                "You will sing loudly and get every word right.",
                "A new artist is going to stay a long while.",
                "Your best listening day is still ahead.",
                "Somebody will borrow your taste, and call it theirs.",
                "A long drive is coming, and you already have the songs.",
            )
            Page(10_000f, any(), ReplayStoryPage.HABITS, sprinkle = 3, surprise = true) { t -> Fortune(title, fortune, t, t > 60_000f) }
        }
        if (songs.size >= 4) add {
            val title = dice.oneOf("Spin for a song", "Wheel of favourites", "Let fate pick")
            val turns = dice.nextFloat()
            Page(14_000f, any(), ReplayStoryPage.SONGS, surprise = true) { t -> Wheel(songs.take(6), title, turns, t) }
        }
        if (s.artists.size >= 3) add {
            val title = dice.oneOf("Your artists, floating", "Pop one open", "Your little universe")
            Page(11_000f, any(), ReplayStoryPage.ARTISTS, surprise = true) { t -> Bubbles(s.artists, title, t) }
        }
        add {
            val hour = s.peakHour ?: 12
            val (award, why) = dice.oneOf(
                "Golden Ears" to "For ${grouped(s.minutes)} minutes of careful listening.",
                "Explorer" to "For giving ${grouped(s.distinctArtists.toLong())} artists a chance.",
                "Replay Royalty" to "For knowing what you like and playing it again.",
                (if (hour >= 20 || hour < 5) "Night Owl" else if (hour < 11) "Early Bird" else "Daylight DJ") to "For your loyal listening hour.",
                "Party Keeper" to "For making sure the songs never stop.",
                "Deep Crate Digger" to "For ${grouped(s.distinctSongs.toLong())} different songs.",
            )
            Page(8_000f, any(), ReplayStoryPage.HABITS, sprinkle = 1, surprise = true) { t -> Award(name, award, why, t) }
        }
        val arts = (songs.map { it.song.thumbnailUrl } + s.albums.map { it.artworkUrl }).filterNotNull().distinct()
        if (songs.size >= 3) add {
            val title = dice.oneOf("Your wall of sound", "Everything, everywhere", "A gallery of your $span")
            Page(8_000f, any(), ReplayStoryPage.ALBUMS, surprise = true) { t -> CoverWall(arts.ifEmpty { List(9) { null } }, title, t) }
        }
        if (s.minutes >= 30) add {
            val m = s.minutes
            val options = listOf(
                Triple("In other words", m / 90, "football matches, back to back"),
                Triple("Picture this", m / 360, "bus rides from Lusaka to Livingstone"),
                Triple("Or put another way", m / 45, "lunch breaks full of music"),
                Triple("Same as", m / 3, "kettles of water brought to the boil"),
                Triple("That's like", m / 120, "films, without the popcorn"),
                Triple("Imagine", m / 25, "walks around the block, twice over"),
            ).filter { it.second >= 2 }
            val pick = options.getOrNull(if (options.isEmpty()) 0 else dice.nextInt(options.size)) ?: Triple("In other words", m, "minutes of good company")
            Page(8_000f, any(), ReplayStoryPage.MINUTES, surprise = true) { t -> Picture(pick.first, pick.second, pick.third, t) }
        }
    }.shuffled(dice).take(3 + dice.nextInt(2)).map { it() }

    // Chapters in a new order, the surprises dropped between them.
    val middle = chapters.shuffled(dice).toMutableList()
    surprises.forEach { middle.add(dice.nextInt(middle.size + 1), listOf(it)) }

    val poster = dice.nextBoolean()
    val last = Page(9_000f, top, ReplayStoryPage.SUMMARY, true, 1) { t -> if (poster) SummaryPoster(s, name, t) else Summary(s, name, t) }
    return listOf(intro) + middle.flatten() + last
}

private fun ReplaySummary.periodWord(): String = when (period.name) {
    "TODAY" -> "day"; "THIS_WEEK" -> "week"; "THIS_MONTH" -> "month"; "ALL_TIME" -> "time"; else -> "year"
}

// ── Motion ──────────────────────────────────────────────────────────────────

private fun enter(t: Float, start: Float, dur: Float = 900f): Float =
    FastOutSlowInEasing.transform(((t - start) / dur).coerceIn(0f, 1f))

private fun pop(t: Float, start: Float, dur: Float = 800f): Float {
    val x = ((t - start) / dur).coerceIn(0f, 1f)
    val c = 0.3f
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
        modifier = modifier.fillMaxWidth().graphicsLayer { arrive(StoryMix.current.motion, enter(t, at)) },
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

// ── Intro ───────────────────────────────────────────────────────────────────

@Composable
private fun BoxScope.BuckleUp(line: String, t: Float) {
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        Big(line, Pale, 40.sp, t, 200f)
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
private fun BoxScope.Tally(minutes: Long, cheers: List<String>, t: Float) {
    // The count climbs in three leaps, cheering louder each time.
    val stops = listOf(0.04f, 0.3f, 1f)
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
private fun BoxScope.GenreList(genres: List<RankedEntry>, head: String, t: Float) {
    Column(Modifier.align(Alignment.Center).fillMaxWidth()) {
        Big(head, Soft, 26.sp, t, 0f)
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
private fun BoxScope.Chemistry(line: String, ask: String, t: Float) {
    // Glossy hearts and charms floating in, top and bottom.
    Glossy(Modifier.align(Alignment.TopStart).offset(x = 6.dp, y = 0.dp).size(110.dp), t, 0f, Soft, Pale, heart = true)
    Glossy(Modifier.align(Alignment.TopEnd).offset(y = 30.dp).size(130.dp), t, 200f, Bright, tone(0.05f), heart = false)
    Glossy(Modifier.align(Alignment.BottomStart).offset(x = 20.dp).size(120.dp), t, 400f, tone(0.20f), Cream, heart = true)
    Glossy(Modifier.align(Alignment.BottomEnd).size(100.dp), t, 600f, tone(0.35f), Pale, heart = false)
    Centered(t) { Big(line, Bright, 32.sp, t, 300f); Small(ask, t, 1000f) }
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

private const val SONG_LOOKS = 5

/** A song, told one of five ways: under its cover, over it, full width, before its number, or on a card. */
@Composable
private fun BoxScope.CoverReveal(
    kicker: String, art: String?, title: String, sub: String, line: String, color: Color, t: Float,
    big: Boolean = false, look: Int = 0, rank: Int = 1,
) {
    val name: @Composable () -> Unit = {
        Text(kicker, color = color, fontWeight = FontWeight.Bold, fontSize = if (big) 18.sp else 20.sp, textAlign = TextAlign.Center, modifier = Modifier.rise(enter(t, 500f), 18.dp))
        Big(title, color, 28.sp, t, 700f)
        Text(sub, color = color.copy(alpha = 0.85f), fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp).rise(enter(t, 900f), 18.dp))
        Small(line, t, 1300f)
    }
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        when (look) {
            1 -> {
                name()
                Spacer(Modifier.height(28.dp))
                DealtCover(art, 260.dp, t, 1)
            }
            2 -> {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer { val p = enter(t, 0f, 1_200f); alpha = p; scaleX = 1.06f - 0.06f * p; scaleY = scaleX }.clip(CARD)) {
                    AsyncImage(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(20.dp))
                name()
            }
            3 -> {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        "$rank", color = color.copy(alpha = 0.16f), fontSize = 300.sp, lineHeight = 300.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.rise(enter(t, 200f, 1_400f), 60.dp),
                    )
                    DealtCover(art, 210.dp, t, 2)
                }
                Spacer(Modifier.height(16.dp))
                name()
            }
            4 -> Column(
                Modifier.fillMaxWidth().graphicsLayer { val p = enter(t, 0f, 1_100f); alpha = p; translationY = (1f - p) * 30.dp.toPx() }
                    .storyCard().padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                DealtCover(art, 220.dp, t, 3)
                Spacer(Modifier.height(16.dp))
                name()
            }
            else -> {
                DealtCover(art, if (big) 300.dp else 270.dp, t, 0)
                Spacer(Modifier.height(22.dp))
                name()
            }
        }
    }
}

/** The cover in this page's shape, always upright, settling softly into place. */
@Composable
private fun DealtCover(art: String?, size: Dp, t: Float, step: Int = 0) {
    val e = enter(t, 0f, 1_200f)
    val shape: Shape = when ((StoryMix.current.cover + step) % StoryMix.COVERS) {
        1 -> RoundedCornerShape(56.dp)
        2 -> CircleShape
        3 -> RoundedCornerShape(10.dp)
        4 -> RoundedCornerShape(topStartPercent = 28, topEndPercent = 8, bottomStartPercent = 8, bottomEndPercent = 28)
        5 -> RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomStartPercent = 8, bottomEndPercent = 8)
        else -> RoundedCornerShape(24.dp)
    }
    Box(
        Modifier.size(size).graphicsLayer {
            alpha = e
            scaleX = 0.92f + 0.08f * e
            scaleY = scaleX
            translationY = (1f - e) * 24.dp.toPx()
        }.clip(shape).background(Color.White.copy(alpha = 0.08f)),
    ) {
        AsyncImage(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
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
                Modifier.fillMaxWidth().padding(vertical = 4.dp).graphicsLayer {
                    val p = enter(t, 400f + i * 220f)
                    when (StoryMix.current.list) {
                        0 -> { alpha = p; translationX = (1f - p) * 220f }
                        1 -> { alpha = p; translationX = (1f - p) * if (i % 2 == 0) -260f else 260f }
                        2 -> { alpha = p; scaleX = 0.6f + 0.4f * p; scaleY = scaleX }
                        else -> { alpha = p; rotationX = (1f - p) * 90f; translationY = (1f - p) * 60f }
                    }
                }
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
internal val LocalPickTrack = androidx.compose.runtime.staticCompositionLocalOf<(Song?) -> Unit> { {} }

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
                            translationY = 11.dp.toPx() * d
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
        Spacer(Modifier.height(48.dp))
        Text(a.title, color = Pale, fontWeight = FontWeight.Bold, fontSize = 26.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(a.subtitle.orEmpty(), color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text("← Swipe to browse →   ·   Tap to flip", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
    }
}
