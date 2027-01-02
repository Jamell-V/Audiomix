package com.music.bitchord.beta

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.music.bitchord.ui.glassFill
import com.music.bitchord.ui.glassPane
import com.music.bitchord.ui.prismPage
import com.music.bitchord.ui.appear
import com.music.bitchord.ui.components.LiveBar
import com.music.bitchord.ui.components.LiveRed
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.music.bitchord.ui.appCorner
import com.music.bitchord.ui.artCorner
import com.music.bitchord.ui.Customize
import androidx.compose.ui.geometry.Offset
import com.music.bitchord.ui.components.PrismViolet
import com.music.bitchord.playback.PlayerDeepLink
import java.io.File
import kotlinx.coroutines.delay

/** The colour of the app's theme, and what reads on it. */
private val accent: Color get() = PrismViolet
private val onAccent: Color get() = if (PrismViolet.luminance() > 0.45f) Color(0xFF101013) else Color.White

private val PLAYER_ROOM = 150.dp

private val tabs = listOf("Home", "Genres", "Radio", "Favourites")

/** Grid or list, as last chosen. */
private object RadioLook {
    var list by mutableStateOf(false)
    private var loaded = false
    private fun prefs(context: android.content.Context) = context.getSharedPreferences("audiomix_radio", android.content.Context.MODE_PRIVATE)
    fun load(context: android.content.Context) {
        if (!loaded) { loaded = true; list = prefs(context).getBoolean("list", false) }
    }
    fun swap(context: android.content.Context) {
        list = !list
        prefs(context).edit().putBoolean("list", list).apply()
    }
}

/** Live radio over the whole app: a grid by kind on Home, genres, every country, and favourites. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RadioScreen() {
    val context = LocalContext.current.applicationContext
    remember { Radio.load(context); RadioLook.load(context); true }
    var tab by remember { mutableIntStateOf(if (Radio.openOnLiked) 3 else 0) }
    LaunchedEffect(Unit) { Radio.openOnLiked = false }
    var open by remember { mutableStateOf<Dial?>(null) }
    var about by remember { mutableStateOf<Station?>(null) }
    var round by remember { mutableIntStateOf(0) }
    var pulled by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var countries by remember { mutableStateOf<List<Land>?>(null) }
    val countryList = rememberLazyListState()
    val homeList = rememberLazyListState()
    val genreList = rememberLazyListState()
    LaunchedEffect(Unit) { countries = Radio.countries(context, false) }
    LaunchedEffect(round) { if (round > 0) countries = Radio.countries(context, true) }
    LaunchedEffect(pulled) { if (pulled) { delay(1500); pulled = false } }
    fun back() {
        when {
            about != null -> about = null
            open != null -> open = null
            typed.isNotEmpty() -> typed = ""
            tab != 0 -> tab = 0
            else -> RadioNav.open = false
        }
    }
    // Tapping a station plays it and shows its page.
    val tune: (Station) -> Unit = { Radio.play(context, it); about = it }
    var hidden by remember { mutableStateOf(false) }
    // How far the title, search, tabs and layout switch have been pushed up, out of the way.
    var headerHeight by remember { mutableIntStateOf(0) }
    var headerGone by remember { mutableFloatStateOf(0f) }
    val scrolling = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -6f) hidden = true else if (available.y > 6f) hidden = false
                if (about != null) return Offset.Zero
                // The header moves first, then the stations; scrolling back brings it straight down.
                val was = headerGone
                headerGone = (was - available.y).coerceIn(0f, headerHeight.toFloat())
                return Offset(0f, was - headerGone)
            }
        }
    }
    // A new list starts with the player showing.
    LaunchedEffect(tab, open, about, typed) {
        hidden = false
        headerGone = 0f
    }
    androidx.activity.compose.BackHandler { back() }
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        val cs = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxSize(), color = cs.background) {
            Column(Modifier.fillMaxSize().prismPage(cs.background).statusBarsPadding().navigationBarsPadding()) {
                val station = about
                Column(
                    Modifier.fillMaxWidth().clipToBounds().layout { measurable, limits ->
                        val whole = measurable.measure(limits)
                        headerHeight = whole.height
                        val gone = headerGone.toInt().coerceIn(0, whole.height)
                        layout(whole.width, whole.height - gone) { whole.place(0, -gone) }
                    },
                ) {
                    Box(Modifier.fillMaxWidth().padding(16.dp)) {
                        Box(Modifier.align(Alignment.CenterStart)) { Ring(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { back() } }
                        Text(
                            if (about != null) "Station" else open?.name ?: "Live Radio", Modifier.align(Alignment.Center).padding(horizontal = 56.dp), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = cs.onBackground,
                        )
                    }
                    if (station == null) {
                        SearchBar(typed) { typed = it; open = null }
                        Tabs(tab) { tab = it; open = null; typed = "" }
                        // Grid or list, under the tabs.
                        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp), contentAlignment = Alignment.CenterEnd) {
                            LayoutSwitch { RadioLook.swap(context) }
                        }
                    }
                }
                Box(Modifier.weight(1f).nestedScroll(scrolling)) {
                    Box(Modifier.fillMaxSize().fadingTop()) {
                    if (station != null) StationPage(station) { about = it }
                    else PullToRefreshBox(isRefreshing = pulled, onRefresh = { pulled = true; round++ }, modifier = Modifier.fillMaxSize()) {
                        val page = open
                        when {
                            page != null -> StationsPage(page, round, tune)
                            typed.isNotBlank() -> SearchPage(typed.trim(), countries, round, tune) { typed = ""; tab = 2; open = it }
                            tab == 0 -> HomeTab(homeList, round, tune, onRadio = { tab = 2 }) { open = it }
                            tab == 1 -> GenresTab(genreList) { open = it }
                            tab == 2 -> CountriesTab(countryList, countries) { open = it }
                            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = PLAYER_ROOM)) {
                                item {
                                    val kept = Radio.favourites.toList()
                                    Column(Modifier.fillMaxWidth().face().padding(12.dp)) {
                                        when {
                                            kept.isEmpty() -> RadioNote("Tap the heart on a station to keep it here.")
                                            RadioLook.list -> kept.forEach { StationRow(it, tune) }
                                            else -> kept.chunked(3).forEach { StationGrid(it, tune) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        !hidden, Modifier.align(Alignment.BottomCenter),
                        enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
                    ) { NowPlaying() }
                }
            }
        }
    }
}

/** Lets what scrolls here melt away towards the top. */
private fun Modifier.fadingTop(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val deep = 20.dp.toPx()
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), endY = deep), size = Size(size.width, deep), blendMode = BlendMode.DstIn)
    }

@Composable
private fun LayoutSwitch(onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.clip(CircleShape).background(glassFill(cs.surfaceVariant)).glassPane(CircleShape).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (RadioLook.list) Icons.Rounded.GridView else Icons.AutoMirrored.Rounded.ViewList, null, tint = cs.onSurface, modifier = Modifier.size(14.dp))
        Text(if (RadioLook.list) "Grid view" else "List view", Modifier.padding(start = 4.dp), color = cs.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** The soft shape behind the stations. */
@Composable
private fun Modifier.face(): Modifier {
    val cs = MaterialTheme.colorScheme
    val shape = appCorner(48)
    // Audiomix: only a breath of the colour, so the shape shows without shouting.
    val top = lerp(cs.surfaceContainerHigh, cs.primaryContainer, 0.18f)
    val foot = lerp(cs.surfaceContainer, cs.primaryContainer, 0.05f)
    fun faint(c: Color) = glassFill(c).let { it.copy(alpha = it.alpha * 0.45f) }
    return clip(shape).background(Brush.linearGradient(listOf(faint(top), faint(foot)))).glassPane(shape)
}

/** One unbroken background behind everything scrolling inside it. */
@Composable
private fun Panel(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 6.dp).face()) { content() }
}

@Composable
private fun SearchBar(typed: String, onType: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    Row(
        Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp).fillMaxWidth().clip(CircleShape).background(cs.onBackground.copy(alpha = 0.08f))
            .border(1.5.dp, accent.copy(alpha = 0.55f), CircleShape).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = accent, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            if (typed.isEmpty()) Text("Search radio stations", color = cs.onSurfaceVariant, fontSize = 14.sp)
            BasicTextField(
                typed, onType, singleLine = true, modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(color = cs.onBackground, fontSize = 14.sp), cursorBrush = SolidColor(accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            )
        }
        if (typed.isNotEmpty()) Icon(Icons.Rounded.Close, "Clear", tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp).clickable { onType(""); focus.clearFocus() })
    }
}

/** The tabs in one rounded bar, the chosen one in the theme's colour. */
@Composable
private fun Tabs(chosen: Int, onChoose: (Int) -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground
    Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(CircleShape).background(ink.copy(alpha = 0.08f)).padding(4.dp)) {
        tabs.forEachIndexed { i, name ->
            val on = i == chosen
            Box(
                Modifier.weight(if (i == 3) 1.35f else 1f).height(40.dp).clip(CircleShape).background(if (on) accent else Color.Transparent).clickable { onChoose(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(name, color = if (on) onAccent else ink.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Stations three across, or one to a line. */
private fun androidx.compose.foundation.lazy.LazyListScope.stations(found: List<Station>, onPlay: (Station) -> Unit) {
    if (RadioLook.list) items(found, key = { it.id }) { StationRow(it, onPlay) }
    else items(found.chunked(3), key = { row -> row.first().id }) { StationGrid(it, onPlay) }
}

@Composable
private fun StationGrid(row: List<Station>, onPlay: (Station) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        row.forEach { StationCard(it, Modifier.weight(1f), onPlay) }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun HomeTab(state: LazyListState, round: Int, onPlay: (Station) -> Unit, onRadio: () -> Unit, onOpen: (Dial) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = PLAYER_ROOM), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Shelf(Radio.trending, round, onPlay, onOpen = onOpen) }
        item { Shelf(Radio.world, round, onPlay, title = "Around the world", onAll = onRadio, onOpen = onOpen) }
        item { Shelf(Radio.zambia, round, onPlay, onOpen = onOpen) }
        items(Radio.kinds, key = { it.name }) { Shelf(it, round, onPlay, onOpen = onOpen) }
    }
}

/** A titled block of six stations. */
@Composable
private fun Shelf(dial: Dial, round: Int, onPlay: (Station) -> Unit, title: String = dial.name, onAll: (() -> Unit)? = null, onOpen: (Dial) -> Unit) {
    val context = LocalContext.current.applicationContext
    val cs = MaterialTheme.colorScheme
    var stations by remember(dial) { mutableStateOf<List<Station>?>(null) }
    LaunchedEffect(dial, round) { stations = Radio.stations(context, dial, round > 0) }
    Column(Modifier.appear().fillMaxWidth().face().padding(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).padding(start = 4.dp), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = cs.onSurface)
            Row(
                Modifier.clip(CircleShape).background(accent).clickable { if (onAll != null) onAll() else onOpen(dial) }.padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("See all", color = onAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Icon(Icons.Rounded.ChevronRight, null, tint = onAccent, modifier = Modifier.size(17.dp))
            }
        }
        val found = stations
        when {
            found == null -> Text("Finding stations…", color = cs.onSurfaceVariant, fontSize = 13.sp)
            found.isEmpty() -> Text("Nothing here yet. Check your internet and pull down.", color = cs.onSurfaceVariant, fontSize = 13.sp)
            else -> {
                // Around the world takes one station from each country.
                val shown = if (dial == Radio.world) found.distinctBy { it.country }.take(6) else found.take(6)
                if (RadioLook.list) shown.forEach { StationRow(it, onPlay) }
                else shown.chunked(3).forEach { StationGrid(it, onPlay) }
            }
        }
    }
}

/** The station's own cover: drawn for it, with its logo when that is sharp. */
@Composable
private fun CoverArt(station: Station, modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    val file by produceState<File?>(null, station.url) { value = runCatching { RadioArt.cover(context, station) }.getOrNull() }
    Box(modifier.background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.09f))) {
        file?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun StationCard(station: Station, modifier: Modifier, onPlay: (Station) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val current = Radio.playing?.id == station.id
    val shape = artCorner(8)
    Column(modifier.appear().clickable { onPlay(station) }) {
        CoverArt(station, Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).glassPane(shape).then(if (current) Modifier.border(3.dp, accent, shape) else Modifier))
        Text(
            station.name, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold, color = if (current) accent else cs.onSurface, modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
    }
}

@Composable
private fun StationRow(station: Station, onPlay: (Station) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current.applicationContext
    val current = Radio.playing?.id == station.id
    val kept = Radio.isFavourite(station)
    Row(
        Modifier.appear().fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onPlay(station) }.padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(station, Modifier.size(58.dp).clip(artCorner(4)).glassPane(artCorner(4)))
        Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
            Text(station.name, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = if (current) accent else cs.onSurface)
            val under = listOf(station.country, station.kind).filter { it.isNotBlank() }.joinToString(" · ")
            if (under.isNotBlank()) Text(under, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = cs.onSurfaceVariant)
        }
        Ring(if (kept) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (kept) "Remove favourite" else "Add favourite", filled = kept) { Radio.favourite(context, station) }
    }
}

/** Music genres first, the most listened at the top, then talk and learning. */
@Composable
private fun GenresTab(state: LazyListState, onOpen: (Dial) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Panel {
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = PLAYER_ROOM)) {
            listOf("Music" to Radio.music, "Learning and talk" to Radio.talk).forEach { (title, genres) ->
                item(title) { Text(title, Modifier.padding(start = 4.dp, top = 6.dp, bottom = 12.dp), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = cs.onSurface) }
                items(genres.chunked(if (RadioLook.list) 1 else 2), key = { it.first().second }) { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (name, tag) ->
                            val hue = (tag.hashCode() and 0x7fffffff) % 360f
                            Box(
                                Modifier.weight(1f).appear().height(if (RadioLook.list) 56.dp else 96.dp).clip(artCorner(8))
                                    .background(Brush.linearGradient(listOf(Color.hsv(hue, 0.55f, 0.72f), Color.hsv((hue + 45f) % 360f, 0.75f, 0.38f))))
                                    .glassPane(artCorner(8)).clickable { onOpen(Dial(name, tag = tag, genre = true)) }.padding(14.dp),
                                contentAlignment = Alignment.BottomStart,
                            ) { Text(name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1) }
                        }
                        if (!RadioLook.list && row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Every country A to Z with its flag and number of stations. */
@Composable
private fun CountriesTab(state: LazyListState, countries: List<Land>?, onOpen: (Dial) -> Unit) {
    Panel {
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = PLAYER_ROOM)) {
            when {
                countries == null -> item { RadioNote("Getting the countries…") }
                countries.isEmpty() -> item { RadioNote("Couldn't load the countries. Check your internet and pull down.") }
                else -> items(countries, key = { it.code }) { CountryRow(it, onOpen) }
            }
        }
    }
}

@Composable
private fun CountryRow(land: Land, onOpen: (Dial) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onOpen(Dial(land.name, country = land.code)) }.padding(horizontal = 6.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(land.flag, fontSize = 28.sp)
        Text(land.name, Modifier.weight(1f).padding(horizontal = 14.dp), color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text("${land.count}", color = onAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(accent).padding(horizontal = 11.dp, vertical = 5.dp))
    }
}

/** Countries and stations matching what is typed. */
@Composable
private fun SearchPage(typed: String, countries: List<Land>?, round: Int, onPlay: (Station) -> Unit, onCountry: (Dial) -> Unit) {
    val context = LocalContext.current.applicationContext
    var found by remember { mutableStateOf<List<Station>?>(null) }
    LaunchedEffect(typed, round) {
        found = null
        // Waits for a pause in the typing.
        delay(600)
        found = Radio.stations(context, Dial(typed, search = typed), round > 0)
    }
    val lands = countries.orEmpty().filter { it.name.contains(typed, true) }.take(3)
    Panel {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = PLAYER_ROOM)) {
            items(lands, key = { it.code }) { CountryRow(it, onCountry) }
            val list = found
            when {
                list == null -> item { RadioNote("Searching…") }
                list.isEmpty() -> item { RadioNote("No station by that name.") }
                else -> stations(list, onPlay)
            }
        }
    }
}

/** All the stations of one country or genre. */
@Composable
private fun StationsPage(dial: Dial, round: Int, onPlay: (Station) -> Unit) {
    val context = LocalContext.current.applicationContext
    var stations by remember(dial) { mutableStateOf<List<Station>?>(null) }
    LaunchedEffect(dial, round) { stations = Radio.stations(context, dial, round > 0) }
    val found = stations
    Panel {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = PLAYER_ROOM)) {
            when {
                found == null -> item { RadioNote("Finding stations…") }
                found.isEmpty() -> item { RadioNote("No stations found. Check your internet and pull down.") }
                else -> stations(found, onPlay)
            }
        }
    }
}

/** One station: its cover, what is known about it, and where its programmes are. */
@Composable
private fun StationPage(chosen: Station, onChange: (Station) -> Unit) {
    val context = LocalContext.current.applicationContext
    val cs = MaterialTheme.colorScheme
    val web = LocalUriHandler.current
    // Next and previous move the page along with the player.
    val playing = Radio.playing
    var seen by remember { mutableStateOf(playing?.url) }
    LaunchedEffect(playing?.url) {
        if (playing != null && seen != null && playing.url != seen) onChange(playing)
        seen = playing?.url ?: seen
    }
    val station = chosen
    val kept = Radio.isFavourite(station)
    val on = Radio.playing?.id == station.id && Radio.on
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = PLAYER_ROOM), horizontalAlignment = Alignment.CenterHorizontally) {
        CoverArt(station, Modifier.appear().fillMaxWidth(0.72f).aspectRatio(1f).clip(artCorner(16)).glassPane(artCorner(16)))
        Text(station.name, Modifier.padding(top = 16.dp), color = cs.onBackground, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        val under = listOf(station.country, station.language.replaceFirstChar { it.uppercase() }).filter { it.isNotBlank() }.joinToString(" · ")
        if (under.isNotBlank()) Text(under, color = cs.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center)
        Row(Modifier.padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Ring(if (kept) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (kept) "Remove favourite" else "Add favourite", filled = kept) { Radio.favourite(context, station) }
            Ring(Icons.Rounded.SkipPrevious, "Previous station") { BetaPlayback.skip(false) }
            Ring(if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (on) "Pause" else "Play", filled = true, size = 64) {
                if (Radio.playing?.id == station.id) Radio.toggle(context) else Radio.play(context, station)
            }
            Ring(Icons.Rounded.SkipNext, "Next station") { BetaPlayback.skip(true) }
            Spacer(Modifier.size(42.dp))
        }
        Column(Modifier.fillMaxWidth().face().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Programmes", color = cs.onSurface, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Text("The radio directory has no timetable for this station, so no show times are listed here.", color = cs.onSurfaceVariant, fontSize = 13.sp)
            if (station.home.isNotBlank()) Text(
                "Open the station's website", color = onAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(accent).clickable { runCatching { web.openUri(station.home) } }.padding(horizontal = 18.dp, vertical = 10.dp),
            )
            if (station.kind.isNotBlank()) Text("Plays: ${station.kind.replace(",", ", ")}", color = cs.onSurface, fontSize = 13.sp)
        }
    }
}

/** What is on: cover, a live light, the time listened and the controls. Tapping opens the main player. */
@Composable
private fun NowPlaying() {
    val context = LocalContext.current.applicationContext
    val cs = MaterialTheme.colorScheme
    val station = Radio.playing ?: return
    val live = Radio.on && Radio.status == "Live"
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val spin = rememberInfiniteTransition(label = "live")
    val beat by spin.animateFloat(0f, 1f, infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse), label = "beat")
    val seconds = ((now - Radio.since).coerceAtLeast(0) / 1000).toInt()
    val time = if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)
    Column(
        Modifier.padding(12.dp).fillMaxWidth().clip(appCorner(48)).background(cs.surface.copy(alpha = 0.92f)).face().clickable {
            RadioNav.open = false
            PlayerDeepLink.request()
        }.padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverArt(station, Modifier.size(62.dp).clip(artCorner(6)).glassPane(artCorner(6)))
            Column(Modifier.padding(horizontal = 10.dp).weight(1f)) {
                Text(station.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, color = cs.onSurface)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (live) LiveRed.copy(alpha = 0.45f + beat * 0.55f) else cs.onSurfaceVariant))
                    Text(if (live) " LIVE" else " ${Radio.status}", fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, color = if (live) LiveRed else cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    // Little bars that move while it sounds.
                    if (live) Row(Modifier.padding(start = 8.dp).height(12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                        listOf(beat, 1f - beat, 0.4f + beat * 0.5f, 0.9f - beat * 0.6f).forEach {
                            Box(Modifier.width(3.dp).fillMaxHeight(0.25f + 0.75f * it).clip(CircleShape).background(accent))
                        }
                    }
                }
            }
            Ring(if (Radio.on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (Radio.on) "Pause" else "Play", filled = true, size = 52) { Radio.toggle(context) }
            Spacer(Modifier.width(8.dp))
            Ring(Icons.Rounded.Close, "Stop", size = 36) { Radio.stop(context) }
        }
        // A live station has no end, so its head always sits at the end of the bar.
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(time, fontSize = 11.sp, color = cs.onSurfaceVariant, maxLines = 1)
            val chosen by Customize.yearProgress.collectAsState()
            val flow by Customize.barMain.collectAsState()
            LiveBar(flow, Modifier.weight(1f).padding(horizontal = 8.dp), chosen, seek = true)
            Text("LIVE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = LiveRed, maxLines = 1)
        }
        com.music.bitchord.ui.components.OnAirLine(Radio.idOf(station), cs.onSurface)
    }
}

@Composable
private fun Ring(icon: ImageVector, label: String, filled: Boolean = false, size: Int = 42, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(if (filled) accent else ink.copy(alpha = 0.1f))
            .border(1.5.dp, if (filled) accent else ink.copy(alpha = 0.35f), CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = if (filled) onAccent else ink, modifier = Modifier.size((size * 0.52f).dp)) }
}

@Composable
private fun RadioNote(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
