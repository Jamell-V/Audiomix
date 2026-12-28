package com.music.bitchord.beta

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

private val Purple = Color(0xFF6133E0)
private val tabs = listOf("Home", "Radio", "Favourites")

/** Live radio over the whole app: rows by kind on Home, every country under Radio, and favourites. */
@Composable
internal fun RadioScreen() {
    val context = LocalContext.current.applicationContext
    remember { Radio.load(context); true }
    var tab by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<Dial?>(null) }
    var round by remember { mutableIntStateOf(0) }
    var typed by remember { mutableStateOf("") }
    var countries by remember { mutableStateOf<List<Land>?>(null) }
    val countryList = rememberLazyListState()
    val homeList = rememberLazyListState()
    LaunchedEffect(tab, round) { if (tab == 1) countries = Radio.countries(context, round > 0) }
    Dialog(
        onDismissRequest = { if (open != null) open = null else if (tab != 0) tab = 0 else BetaNav.radio = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val cs = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxSize(), color = cs.background) {
            Column(Modifier.fillMaxSize().prismPage(cs.background).statusBarsPadding().navigationBarsPadding()) {
                Box(Modifier.fillMaxWidth().padding(16.dp)) {
                    Box(Modifier.align(Alignment.CenterStart)) {
                        Ring(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { if (open != null) open = null else BetaNav.radio = false }
                    }
                    Text(
                        open?.name ?: "Live Radio", Modifier.align(Alignment.Center).padding(horizontal = 56.dp), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = cs.onBackground,
                    )
                    Box(Modifier.align(Alignment.CenterEnd)) { Ring(Icons.Rounded.Refresh, "Refresh") { round++ } }
                }
                Tabs(tab) { tab = it; open = null }
                Box(Modifier.weight(1f)) {
                    val page = open
                    when {
                        page != null -> StationsPage(page, round)
                        tab == 0 -> HomeTab(homeList, round, onRadio = { tab = 1 }) { open = it }
                        tab == 1 -> CountriesTab(countryList, countries, typed, { typed = it }) { open = it }
                        else -> LazyColumn(Modifier.fillMaxSize()) {
                            if (Radio.favourites.isEmpty()) item { RadioNote("Tap the heart on a station to keep it here.") }
                            else items(Radio.favourites.toList(), key = { it.id }) { StationRow(it) }
                        }
                    }
                }
                NowPlaying()
            }
        }
    }
}

/** Home, Radio and Favourites in one rounded bar, the chosen one filled. */
@Composable
private fun Tabs(chosen: Int, onChoose: (Int) -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground
    Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(CircleShape).background(ink.copy(alpha = 0.08f)).padding(4.dp)) {
        tabs.forEachIndexed { i, name ->
            val on = i == chosen
            Box(
                Modifier.weight(1f).height(40.dp).clip(CircleShape).background(if (on) Purple else Color.Transparent).clickable { onChoose(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(name, color = if (on) Color.White else ink.copy(alpha = 0.7f), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun HomeTab(state: LazyListState, round: Int, onRadio: () -> Unit, onOpen: (Dial) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 16.dp)) {
        item { Shelf(Radio.trending, round, 6, onOpen = onOpen) }
        item { Shelf(Radio.world, round, 6, title = "Around the world", onAll = onRadio, onOpen = onOpen) }
        item { Shelf(Radio.zambia, round, 3, onOpen = onOpen) }
        items(Radio.kinds, key = { it.name }) { Shelf(it, round, 3, onOpen = onOpen) }
    }
}

/** A titled row or two of whole cards, three across, so none is cut at the edge. */
@Composable
private fun Shelf(dial: Dial, round: Int, count: Int, title: String = dial.name, onAll: (() -> Unit)? = null, onOpen: (Dial) -> Unit) {
    val context = LocalContext.current.applicationContext
    val cs = MaterialTheme.colorScheme
    var stations by remember(dial) { mutableStateOf<List<Station>?>(null) }
    LaunchedEffect(dial, round) { stations = Radio.stations(context, dial, round > 0) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = cs.onBackground)
            Text(
                "See all", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(Purple).clickable { if (onAll != null) onAll() else onOpen(dial) }.padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
        val found = stations
        when {
            found == null -> Text("Finding stations…", color = cs.onSurfaceVariant, fontSize = 13.sp)
            found.isEmpty() -> Text("Nothing here yet. Check your internet and tap refresh.", color = cs.onSurfaceVariant, fontSize = 13.sp)
            else -> {
                // Around the world takes one station from each country.
                val shown = if (dial == Radio.world) found.distinctBy { it.country }.take(count) else found.take(count)
                shown.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { StationCard(it, Modifier.weight(1f)) }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StationCard(station: Station, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current.applicationContext
    val current = Radio.playing?.id == station.id
    val shape = RoundedCornerShape(18.dp)
    Column(modifier.clip(shape).clickable { Radio.play(context, station) }) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(cs.onBackground.copy(alpha = 0.09f))
                .border(if (current) 3.dp else 1.dp, if (current) Purple else cs.onBackground.copy(alpha = 0.14f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Text(station.name.take(1).uppercase(), fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, color = Purple)
            station.logo?.let { AsyncImage(it, null, Modifier.fillMaxSize().padding(10.dp), contentScale = ContentScale.Fit) }
        }
        Text(
            station.name, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold, color = if (current) Purple else cs.onBackground, modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
    }
}

/** Every country A to Z with its flag and number of stations, and a search of both. */
@Composable
private fun CountriesTab(state: LazyListState, countries: List<Land>?, typed: String, onType: (String) -> Unit, onOpen: (Dial) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    fun searchStations() {
        focus.clearFocus()
        if (typed.isNotBlank()) onOpen(Dial(typed.trim(), search = typed.trim()))
    }
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().padding(16.dp).clip(CircleShape).background(cs.onBackground.copy(alpha = 0.08f))
                .border(1.5.dp, cs.onBackground.copy(alpha = 0.25f), CircleShape).padding(horizontal = 18.dp, vertical = 13.dp),
        ) {
            if (typed.isEmpty()) Text("Search a country or station", color = cs.onSurfaceVariant, fontSize = 14.sp)
            BasicTextField(
                typed, onType, singleLine = true, modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(color = cs.onBackground, fontSize = 14.sp), cursorBrush = SolidColor(Purple),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { searchStations() }),
            )
        }
        val shown = countries?.filter { it.name.contains(typed.trim(), true) }
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 16.dp)) {
            if (typed.isNotBlank()) item {
                Box(
                    Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).fillMaxWidth().clip(CircleShape).background(Purple).clickable { searchStations() }.padding(13.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Search stations named “${typed.trim()}”", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            when {
                shown == null -> item { RadioNote("Getting the countries…") }
                countries.orEmpty().isEmpty() -> item { RadioNote("Couldn't load the countries. Check your internet and tap refresh.") }
                else -> items(shown, key = { it.code }) { land ->
                    val shape = RoundedCornerShape(18.dp)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(shape).background(cs.onBackground.copy(alpha = 0.06f))
                            .clickable { focus.clearFocus(); onOpen(Dial(land.name, country = land.code)) }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(land.flag, fontSize = 28.sp)
                        Text(land.name, Modifier.weight(1f).padding(horizontal = 14.dp), color = cs.onBackground, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${land.count}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(CircleShape).background(Purple).padding(horizontal = 11.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}

/** All the stations of one country, kind or search. */
@Composable
private fun StationsPage(dial: Dial, round: Int) {
    val context = LocalContext.current.applicationContext
    var stations by remember(dial) { mutableStateOf<List<Station>?>(null) }
    LaunchedEffect(dial, round) { stations = Radio.stations(context, dial, round > 0) }
    val found = stations
    LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        when {
            found == null -> item { RadioNote("Finding stations…") }
            found.isEmpty() -> item { RadioNote("No stations found. Check your internet and tap refresh.") }
            else -> {
                item { RadioNote(if (found.size == 1) "1 station you can play" else "${found.size} stations you can play") }
                items(found, key = { it.id }) { StationRow(it) }
            }
        }
    }
}

/** What is on, with pause and stop. */
@Composable
private fun NowPlaying() {
    val context = LocalContext.current.applicationContext
    val cs = MaterialTheme.colorScheme
    val station = Radio.playing ?: return
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.padding(12.dp).fillMaxWidth().clip(shape).background(glassFill(cs.surfaceVariant)).glassPane(shape).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Logo(station, 48)
        Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
            Text(station.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, color = cs.onSurface)
            Text(Radio.status, fontSize = 12.sp, color = cs.onSurfaceVariant)
        }
        Ring(if (Radio.on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (Radio.on) "Pause" else "Play", filled = true) { Radio.toggle(context) }
        Spacer(Modifier.width(8.dp))
        Ring(Icons.Rounded.Close, "Stop") { Radio.stop(context) }
    }
}

@Composable
private fun Ring(icon: ImageVector, label: String, filled: Boolean = false, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground
    Box(
        Modifier.size(42.dp).clip(CircleShape).background(if (filled) Purple else ink.copy(alpha = 0.1f))
            .border(1.5.dp, if (filled) Purple else ink.copy(alpha = 0.35f), CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = if (filled) Color.White else ink) }
}

@Composable
private fun RadioNote(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))

/** The station's logo, or its first letter when it has none that loads. */
@Composable
private fun Logo(station: Station, size: Int) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(14.dp)).background(cs.onBackground.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
        Text(station.name.take(1).uppercase(), fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = cs.onSurfaceVariant)
        station.logo?.let { AsyncImage(it, null, Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit) }
    }
}

@Composable
private fun StationRow(station: Station) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current.applicationContext
    val current = Radio.playing?.id == station.id
    val kept = Radio.favourites.any { it.id == station.id }
    Row(
        Modifier.fillMaxWidth().clickable { Radio.play(context, station) }.padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Logo(station, 56)
        Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
            Text(station.name, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = if (current) cs.primary else cs.onBackground)
            val under = listOf(station.country, station.kind).filter { it.isNotBlank() }.joinToString(" · ")
            if (under.isNotBlank()) Text(under, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = cs.onSurfaceVariant)
        }
        Ring(if (kept) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (kept) "Remove favourite" else "Add favourite", filled = kept) { Radio.favourite(context, station) }
    }
}
