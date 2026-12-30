package com.music.bitchord.beta

import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.foundation.lazy.LazyListState
import android.content.Intent
import androidx.compose.material.icons.rounded.History
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.rounded.BusinessCenter
import androidx.compose.material.icons.rounded.Biotech
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material3.Slider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.IntOffset
import com.music.bitchord.ui.appear
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.music.bitchord.ui.components.prismChip
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.music.bitchord.ui.glassFill
import com.music.bitchord.ui.glassPane
import com.music.bitchord.ui.prismPage
import kotlinx.coroutines.delay

internal fun ago(at: Long): String {
    if (at <= 0) return ""
    val minutes = ((System.currentTimeMillis() - at) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 1440 -> "${minutes / 60} h ago"
        minutes < 43200 -> "${minutes / 1440} d ago"
        else -> java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH)
            .format(java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()))
    }
}

/** Whether News is up, and what the app needs to do to have it. */
object NewsNav {
    var open by mutableStateOf(false)
    private val hosts = androidx.compose.runtime.mutableStateListOf<Any>()

    fun init(app: android.content.Context) {
        com.music.bitchord.ui.screens.NewsEntry.open = { open = true }
        // The News card carries a photograph from a headline.
        com.music.bitchord.ui.screens.NewsEntry.picture = {
            val world = News.regions.first()
            News.saved(app, world).ifEmpty { News.stories(app, world, false) }.firstNotNullOfOrNull { it.image }
        }
        News.warm(app)
    }

    /** Draws News when it is up. Placed at the app's root, which can be on screen twice; only the first draws. */
    @Composable
    fun Host() {
        val me = remember { Any() }
        androidx.compose.runtime.DisposableEffect(Unit) {
            hosts.add(me)
            onDispose { hosts.remove(me) }
        }
        if (open && hosts.firstOrNull() === me) NewsScreen()
    }
}

/** News over the whole app: the latest stories by region or subject, each read inside Audiomix. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewsScreen() {
    val context = LocalContext.current
    remember { NewsLook.load(context); Marks.load(context); News.tidy(context); News.turn++; true }
    val pages = remember { mutableStateListOf<Any>() }
    // 0 nothing, 1 subjects, 2 the reading look.
    var sheet by remember { mutableIntStateOf(0) }
    var marks by remember { mutableStateOf(false) }
    var showRead by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    // Leaving News fetches what the next visit will show.
    DisposableEffect(Unit) { onDispose { News.refreshAhead(context) } }
    val places = remember { HashMap<String, LazyListState>() }
    val chosen = remember { HashMap<String, String>() }
    val back: () -> Unit = { if (pages.isNotEmpty()) pages.removeAt(pages.lastIndex) }
    Dialog(
        onDismissRequest = { if (settings) settings = false else if (sheet != 0) sheet = 0 else if (marks) marks = false else if (pages.isNotEmpty()) back() else if (showRead) showRead = false else NewsNav.open = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Paper {
            val cs = MaterialTheme.colorScheme
            Surface(Modifier.fillMaxSize(), color = cs.background) {
                // Black is left plain so it stays truly black.
                val page = if (NewsLook.paper != 0) Modifier.background(cs.background) else Modifier.prismPage(cs.background)
                Box(Modifier.fillMaxSize().then(page)) {
                    FindHome()
                    var topic by remember { mutableStateOf(News.regions.first()) }
                    var stories by remember { mutableStateOf<List<Story>?>(null) }
                    var updated by remember { mutableStateOf(0L) }
                    var asked by remember { mutableIntStateOf(0) }
                    // News opens on what was saved ahead; feeds are asked again only once stale.
                    var forced by remember { mutableStateOf(false) }
                    var pulled by remember { mutableStateOf(false) }
                    val list = rememberLazyListState()
                    LaunchedEffect(topic, showRead) { list.scrollToItem(0) }
                    // Fetched when opened, and again every half hour while it stays open.
                    LaunchedEffect(topic, asked) {
                        // What is already on the phone shows at once; newer stories follow.
                        if (!pulled) News.saved(context, topic).takeIf { it.isNotEmpty() }?.let {
                            News.recall(context, it)
                            stories = NewsLook.order(it)
                            updated = News.fetchedAt(context, topic)
                        }
                        while (true) {
                            // A swipe down keeps the circles up long enough to be seen.
                            if (pulled) delay(600)
                            val got = NewsLook.order(News.stories(context, topic, forced))
                            News.recall(context, got)
                            forced = false
                            stories = got
                            pulled = false
                            updated = News.fetchedAt(context, topic)
                            News.saveAhead(context, got.filterNot { NewsLook.isRead(it.link) }.take(40))
                            delay(if (got.isEmpty()) News.FRESH else (updated + News.FRESH - System.currentTimeMillis()).coerceAtLeast(60_000))
                        }
                    }
                    val all = stories
                    val shown = if (showRead) NewsLook.read.toList()
                    else all?.filter { !NewsLook.isRead(it.link) && News.whole(it) && (!topic.long || News.isLong(it)) }
                        // Long reads come four at a time; a swipe down brings the next four.
                        ?.let { if (topic.long) it.take(4) else it }
                    val pull = rememberPullToRefreshState()
                    PullToRefreshBox(
                        state = pull,
                        // The circles under the filters are the only sign of loading.
                        indicator = {},
                        isRefreshing = pulled,
                        onRefresh = {
                            // What was on top moves down, so a refresh always shows something else.
                            if (!showRead) {
                                NewsLook.pass(shown.orEmpty().take(6))
                                pulled = true; forced = true; asked++
                            }
                        },
                        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                    ) {
                    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 32.dp)) {
                        item {
                            Masthead(
                                title = if (showRead) "Read" else "News",
                                under = if (showRead) "${NewsLook.read.size} stories" else listOfNotNull(
                                    topic.name.takeIf { topic in News.subjects }, ago(updated).takeIf { updated > 0 }?.let { "Updated $it" },
                                ).joinToString(" · "),
                                left = {
                                    Round(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { if (showRead) showRead = false else NewsNav.open = false }
                                    if (!showRead) Round(Icons.Outlined.Settings, "News settings") { settings = true }
                                },
                                right = {
                                    if (!showRead) {
                                        Round(Icons.Outlined.History, "Stories you have read") { showRead = true }
                                        Round(Icons.Outlined.GridView, "Subjects") { sheet = 1 }
                                    }
                                },
                            )
                        }
                        if (!showRead) item {
                            Chips(News.regions.map { it.name }, topic.name) { name ->
                                val next = News.regions.first { it.name == name }
                                if (next !== topic) { stories = null; topic = next }
                            }
                        }
                        if (!showRead && !shown.isNullOrEmpty()) item(key = "pulling") {
                            if (pulled || pull.distanceFraction > 0.1f) Loading()
                        }
                        when {
                            shown == null -> item { Loading() }
                            shown.isEmpty() -> item {
                                if (!showRead && (pulled || pull.distanceFraction > 0.1f ||
                                        all.orEmpty().any { !NewsLook.isRead(it.link) })) Loading()
                                else Message(when {
                                    showRead -> "Stories you have read will be here."
                                    all.isNullOrEmpty() -> "Couldn't load the news. Check your internet and pull down."
                                    else -> "You've read them all. Pull down for more."
                                })
                            }
                            else -> items(shown, key = { it.link }) { one ->
                                val open = { pages.add(one); NewsLook.markRead(context, one) }
                                if (NewsLook.layout == 0) Card(one, open) else Line(one, open)
                            }
                        }
                    }
                    TopArrow(list, Modifier.align(Alignment.BottomEnd))
                    }
                    when (val top = pages.lastOrNull()) {
                        is Story -> key(top.link) {
                            Reader(
                                top, places.getOrPut(top.link) { LazyListState() }, { pages.add(it) },
                                {
                                    // Back from the agency's page returns to this story.
                                    if (pages.getOrNull(pages.lastIndex - 1) == top.source) back() else { pages.add(top.source) }
                                },
                                { marks = true }, { sheet = 2 }, back,
                            )
                        }
                        is String -> key(top) {
                            Agency(
                                top, places.getOrPut("agency:$top") { LazyListState() }, chosen[top] ?: "All", { chosen[top] = it },
                                { pages.add(it); NewsLook.markRead(context, it) }, back,
                            )
                        }
                    }
                    if (marks) Highlights(onOpen = { pages.add(it); marks = false }) { marks = false }
                    if (settings) NewsSettings { settings = false }
                    Sheet(sheet == 1, "Subjects", { sheet = 0 }) {
                        Subjects(topic) { chosen ->
                            if (chosen !== topic) { stories = null; topic = chosen }
                            showRead = false; sheet = 0
                        }
                    }
                    Sheet(sheet == 2, "Reading", { sheet = 0 }) { ReadingLook() }
                }
            }
        }
    }
}

/** One agency's page: all it has sent, latest first, with its own filters. */
@Composable
private fun Agency(source: String, list: LazyListState, start: String, onChoose: (String) -> Unit, onOpen: (Story) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var found by remember { mutableStateOf<Pair<List<Story>, Map<String, Set<String>>>?>(null) }
    var filter by remember { mutableStateOf(start) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(source) {
        News.agency(context, source, fresh = false).takeIf { it.first.isNotEmpty() }?.let { News.recall(context, it.first); found = it }
        val got = News.agency(context, source, fresh = true)
        News.recall(context, got.first)
        found = got
        loading = false
        News.saveAhead(context, got.first.take(40))
    }
    val shown = found?.let { (stories, under) -> stories.filter { News.whole(it) && (filter == "All" || under[filter]?.contains(it.link) == true) } }
    val page = if (NewsLook.paper != 0) Modifier.background(cs.background) else Modifier.prismPage(cs.background)
    Surface(Modifier.fillMaxSize(), color = cs.background) {
        Box(Modifier.fillMaxSize().then(page).statusBarsPadding().navigationBarsPadding()) {
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 32.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Round(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(source.substringBefore(" \u00B7 "), fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold, fontFamily = NewsLook.headline(), color = cs.onBackground)
                            val under = listOfNotNull(
                                source.substringAfter(" \u00B7 ", "").takeIf { it.isNotEmpty() },
                                "Latest first",
                            ).joinToString(" \u00B7 ")
                            Text(under, fontSize = 12.sp, color = cs.onSurfaceVariant)
                        }
                    }
                }
                val names = found?.second?.keys.orEmpty()
                if (names.size > 1) item {
                    Chips(listOf("All") + names, filter) { filter = it; onChoose(it) }
                }
                if (shown.isNullOrEmpty()) item {
                    if (loading) Loading() else Message("No full articles from $source here yet.")
                } else items(shown, key = { it.link }) { one ->
                    if (NewsLook.layout == 0) Card(one) { onOpen(one) } else Line(one) { onOpen(one) }
                }
            }
            TopArrow(list, Modifier.align(Alignment.BottomEnd))
        }
    }
}

/** A faint arrow that appears once a page is scrolled down, and takes it back to the top. */
@Composable
internal fun TopArrow(list: LazyListState, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val away by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 600 } }
    AnimatedVisibility(away, modifier.padding(16.dp), enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.size(42.dp).clip(CircleShape).background(cs.surface.copy(alpha = 0.6f))
                .border(1.dp, cs.onSurface.copy(alpha = 0.08f), CircleShape).clickable {
                    scope.launch {
                        // Jump most of the way first, so a long page doesn't take an age.
                        if (list.firstVisibleItemIndex > 8) list.scrollToItem(8)
                        list.animateScrollToItem(0)
                    }
                },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.KeyboardArrowUp, "Back to the top", tint = cs.onSurface.copy(alpha = 0.55f)) }
    }
}

/** The background and font chosen for News, over the app's own. */
@Composable
private fun Paper(content: @Composable () -> Unit) {
    val app = MaterialTheme.colorScheme
    val colors = when (NewsLook.paper) {
        1 -> lightColorScheme(background = Color(0xFFF7F7F8), surface = Color.White, surfaceVariant = Color(0xFFE9EAEE),
            onBackground = Color(0xFF111114), onSurface = Color(0xFF111114), onSurfaceVariant = Color(0xFF5E6068), primary = app.primary)
        2 -> darkColorScheme(background = Color(0xFF22242A), surface = Color(0xFF2C2F37), surfaceVariant = Color(0xFF363A44),
            onBackground = Color(0xFFEDEEF2), onSurface = Color(0xFFEDEEF2), onSurfaceVariant = Color(0xFFB4B7C2))
        4 -> lightColorScheme(background = Color.White, surface = Color.White, surfaceVariant = Color(0xFFF2F2F3),
            onBackground = Color.Black, onSurface = Color.Black, onSurfaceVariant = Color(0xFF55565C), primary = app.primary)
        3 -> darkColorScheme(background = Color.Black, surface = Color(0xFF0E0E10), surfaceVariant = Color(0xFF1C1C20),
            onBackground = Color(0xFFF2F2F4), onSurface = Color(0xFFF2F2F4), onSurfaceVariant = Color(0xFFA6A6AE))
        else -> app
    }
    // The clock and battery at the top must stay readable on the chosen background.
    val light = colors.background.luminance() > 0.5f
    val view = LocalView.current
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            // The page fills the whole screen, bars included, so no other colour shows there.
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
            window.setDimAmount(0f)
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            if (android.os.Build.VERSION.SDK_INT >= 29) { window.isStatusBarContrastEnforced = false; window.isNavigationBarContrastEnforced = false }
            if (android.os.Build.VERSION.SDK_INT >= 30) window.attributes = window.attributes.apply {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            var holder: android.content.Context? = view.context
            while (holder is android.content.ContextWrapper && holder !is android.app.Activity) holder = holder.baseContext
            (holder as? android.app.Activity)?.window?.let { app ->
                window.attributes = android.view.WindowManager.LayoutParams().apply {
                    copyFrom(app.attributes)
                    type = window.attributes.type
                    dimAmount = 0f
                    if (android.os.Build.VERSION.SDK_INT >= 30) {
                        fitInsetsTypes = 0
                        layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    }
                }
                (view.parent as? android.view.View)?.let { root ->
                    val whole = app.decorView
                    if (whole.height > 0 && root.layoutParams?.height != whole.height)
                        root.layoutParams = android.widget.FrameLayout.LayoutParams(whole.width, whole.height)
                }
            }
            WindowCompat.getInsetsController(window, view).apply { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light }
        }
    }
    val family = remember(NewsLook.font) { NewsLook.family(NewsLook.font) }
    val type = MaterialTheme.typography
    MaterialTheme(
        colorScheme = colors,
        typography = if (family == null) type else type.copy(bodyLarge = type.bodyLarge.copy(fontFamily = family), bodySmall = type.bodySmall.copy(fontFamily = family)),
        content = content,
    )
}

@Composable
internal fun Round(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).premium(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(21.dp))
    }
}

/**
 * The regions in one row that swipes. Four pills fill the width exactly and the row comes to
 * rest on a whole pill, so no word is left cut at the edge.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Chips(names: List<String>, chosen: String?, onChoose: (String) -> Unit) {
    val row = rememberLazyListState()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
        val gap = 6.dp
        val width = (maxWidth - gap * 3) / 4
        LazyRow(
            Modifier.fillMaxWidth(), state = row, horizontalArrangement = Arrangement.spacedBy(gap),
            flingBehavior = rememberSnapFlingBehavior(row, SnapPosition.Start),
        ) {
            items(names) { name ->
                val on = name == chosen
                Box(Modifier.width(width).height(36.dp).prismChip(on).clickable { onChoose(name) }, contentAlignment = Alignment.Center) {
                    Text(
                        name, color = if (on) Color.White else MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))

/** Five little circles that fill one after another, with a small lift as each fills. */
@Composable
private fun Loading() {
    val colour = MaterialTheme.colorScheme.primary
    val turn by rememberInfiniteTransition(label = "loading").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "turn",
    )
    Column(
        Modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Canvas(Modifier.size(width = 92.dp, height = 22.dp)) {
            val radius = 5.dp.toPx()
            val gap = size.width / 5
            // All five empty together at the end of each round.
            val leaving = ((1f - turn) / 0.18f).coerceIn(0f, 1f)
            repeat(5) { i ->
                val at = (turn * 7f - i).coerceIn(0f, 1f)
                val fill = at * at * (3f - 2f * at) * leaving
                val lift = sin(at * PI).toFloat()
                val centre = Offset(gap * i + gap / 2, size.height / 2 - 4.dp.toPx() * lift)
                drawCircle(colour.copy(alpha = 0.22f), radius, centre)
                drawCircle(colour, radius * fill * (1f + 0.25f * lift), centre)
            }
        }
        Text("Loading", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** A panel that slides up from the bottom, leaving the page in view behind it. */
@Composable
private fun BoxScope.Sheet(open: Boolean, title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)).clickable(interactionSource = null, indication = null, onClick = onClose))
    }
    AnimatedVisibility(
        open, Modifier.align(Alignment.BottomCenter),
        enter = slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it },
        exit = slideOutVertically(tween(220)) { it },
    ) {
        var pulled by remember { mutableFloatStateOf(0f) }
        val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
        Column(
            Modifier.fillMaxWidth().offset { IntOffset(0, pulled.toInt()) }.clip(shape).background(cs.surface.compositeOver(cs.background))
                // Taps on the panel stay on the panel.
                .clickable(interactionSource = null, indication = null) {}
                .navigationBarsPadding(),
        ) {
            // The handle and title can be dragged down to put the panel away.
            Column(
                Modifier.fillMaxWidth().draggable(
                    rememberDraggableState { pulled = (pulled + it).coerceAtLeast(0f) }, Orientation.Vertical,
                    onDragStopped = { if (pulled > 120f) onClose(); pulled = 0f },
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.padding(top = 10.dp).size(width = 40.dp, height = 4.dp).clip(CircleShape).background(cs.onSurface.copy(alpha = 0.18f)))
                Text(title, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = cs.onSurface, modifier = Modifier.padding(top = 12.dp, bottom = 14.dp))
            }
            Column(
                Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp), content = content,
            )
        }
    }
}

private val subjectIcons = mapOf(
    "Football" to Icons.Rounded.SportsSoccer, "Sports" to Icons.Rounded.EmojiEvents, "Music" to Icons.Rounded.MusicNote,
    "Film" to Icons.Rounded.Movie, "Business" to Icons.Rounded.BusinessCenter, "Technology" to Icons.Rounded.Devices,
    "Health" to Icons.Rounded.MonitorHeart, "Science" to Icons.Rounded.Science,
    "Research" to Icons.Rounded.Biotech, "Blogs & Ideas" to Icons.Rounded.Lightbulb,
)

/** A small heading inside a panel. */
@Composable
private fun Heading(text: String) =
    Text(text, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A choice in a panel: filled when chosen. */
@Composable
private fun Choice(chosen: Boolean, modifier: Modifier, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.clip(shape).background(if (chosen) cs.primary.copy(alpha = 0.14f) else cs.onSurface.copy(alpha = 0.05f))
            .border(1.5.dp, if (chosen) cs.primary else Color.Transparent, shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center, content = content,
    )
}

/** Subjects as tiles, two to a row, and how the stories are laid out. */
@Composable
private fun Subjects(topic: NewsTopic, onSubject: (NewsTopic) -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    News.subjects.chunked(2).forEachIndexed { at, pair ->
        Row(Modifier.fillMaxWidth().appear(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { subject ->
                val on = subject === topic
                Choice(on, Modifier.weight(1f).height(54.dp), { onSubject(subject) }) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        subjectIcons[subject.name]?.let { Icon(it, null, tint = if (on) cs.primary else cs.onSurfaceVariant, modifier = Modifier.size(22.dp)) }
                        Text(subject.name, color = cs.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
        }
    }
    Heading("Layout")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        NewsLook.layouts.forEachIndexed { i, name ->
            Choice(NewsLook.layout == i, Modifier.weight(1f).height(46.dp), { NewsLook.setLayout(context, i) }) {
                Text(name, color = cs.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

/** Text size, font and background, changing the page behind as they are touched. */
@Composable
private fun ReadingLook() {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    Heading("Text size")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Choice(false, Modifier.size(42.dp), { NewsLook.setScale(context, NewsLook.scale - 0.05f) }) {
            Text("A", color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = NewsLook.scale, onValueChange = { NewsLook.setScale(context, it) },
            valueRange = NewsLook.SMALLEST..NewsLook.LARGEST, modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        Choice(false, Modifier.size(42.dp), { NewsLook.setScale(context, NewsLook.scale + 0.05f) }) {
            Text("A", color = cs.onSurface, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        }
    }
    Heading("Article text")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(false to "Normal", true to "Bold").forEach { (on, name) ->
            Choice(NewsLook.bold == on, Modifier.weight(1f).height(44.dp), { NewsLook.setBold(context, on) }) {
                Text(name, color = cs.onSurface, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
    Heading("Font")
    NewsLook.fonts.indices.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { i ->
                val family = remember(i) { NewsLook.family(i) }
                Choice(NewsLook.font == i, Modifier.weight(1f).height(62.dp), { NewsLook.setFont(context, i) }) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Ag", color = cs.onSurface, fontSize = 20.sp, fontFamily = family, fontWeight = FontWeight.Bold)
                        Text(NewsLook.fonts[i].first, color = cs.onSurfaceVariant, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
    }
    Heading("Background")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        val swatches = listOf(null, Color(0xFFF7F7F8), Color(0xFF22242A), Color.Black, Color.White)
        NewsLook.papers.forEachIndexed { i, name ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable { NewsLook.setPaper(context, i) }.padding(4.dp)) {
                Box(
                    Modifier.size(46.dp).clip(CircleShape)
                        .then(swatches[i]?.let { Modifier.background(it) } ?: Modifier.background(Brush.linearGradient(listOf(Color(0xFFF7F7F8), Color(0xFF22242A)))))
                        .border(if (NewsLook.paper == i) 3.dp else 1.dp, if (NewsLook.paper == i) cs.primary else cs.onSurface.copy(alpha = 0.2f), CircleShape),
                )
                Text(if (i == 0) "App" else name, color = cs.onSurface, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
internal fun Picture(url: String, modifier: Modifier, scale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    val model = remember(url) { News.picture(context, url) }
    AsyncImage(model, null, modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentScale = scale)
}

@Composable
private fun Card(story: Story, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val k = NewsLook.scale
    val shape = RoundedCornerShape(26.dp)
    Column(Modifier.appear().padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().premium(shape).clickable(onClick = onClick)) {
        (story.image ?: News.leads[story.link])?.let { Picture(it, Modifier.fillMaxWidth().aspectRatio(2.2f)) }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(story.title, fontSize = (19 * k).sp, lineHeight = (25 * k).sp, fontWeight = FontWeight.Bold, fontFamily = NewsLook.headline(), color = cs.onSurface)
            if (story.about.isNotBlank()) Text(story.about, maxLines = 2, overflow = TextOverflow.Ellipsis, color = cs.onSurfaceVariant, fontSize = (13 * k).sp, lineHeight = (18 * k).sp)
            Text("${story.source} · ${ago(story.at)}", color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Line(story: Story, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val k = NewsLook.scale
    Row(Modifier.appear().fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(story.title, maxLines = 3, overflow = TextOverflow.Ellipsis, fontSize = (16 * k).sp, lineHeight = (21 * k).sp, fontWeight = FontWeight.SemiBold, fontFamily = NewsLook.headline(), color = cs.onBackground)
            Text("${story.source} · ${ago(story.at)}", color = cs.onSurfaceVariant, fontSize = 12.sp)
        }
        (story.image ?: News.leads[story.link])?.let { Picture(it, Modifier.padding(start = 14.dp).size(92.dp).clip(RoundedCornerShape(18.dp))) }
    }
}


/** News's own settings, a page of its own. Colours, theme and glass follow Audiomix. */
@Composable
private fun NewsSettings(onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(cs.background).then(if (NewsLook.paper == 0) Modifier.prismPage(cs.background) else Modifier)
            // Taps stay on this page.
            .clickable(interactionSource = null, indication = null) {}
            .statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 52.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.align(Alignment.CenterStart)) { Round(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack) }
            Text("News settings", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = cs.onBackground)
        }
        val shape = RoundedCornerShape(26.dp)
        Column(Modifier.fillMaxWidth().premium(shape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Heading("Story layout")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NewsLook.layouts.forEachIndexed { i, name ->
                    Choice(NewsLook.layout == i, Modifier.weight(1f).height(46.dp), { NewsLook.setLayout(context, i) }) {
                        Text(name, color = cs.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
            ReadingLook()
            var cleared by remember { mutableStateOf(false) }
            Choice(false, Modifier.fillMaxWidth().height(48.dp), { News.clear(context); cleared = true }) {
                Text(if (cleared) "Saved stories cleared" else "Clear saved stories", color = cs.onSurface, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}
