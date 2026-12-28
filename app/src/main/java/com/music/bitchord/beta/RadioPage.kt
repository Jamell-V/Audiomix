package com.music.bitchord.beta

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.music.bitchord.ui.components.prismChip
import com.music.bitchord.ui.glassFill
import com.music.bitchord.ui.glassPane
import com.music.bitchord.ui.prismPage

/** Live radio over the whole app: stations by country and kind, a search, and favourites. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RadioScreen() {
    val context = LocalContext.current.applicationContext
    remember { Radio.load(context); true }
    Dialog(
        onDismissRequest = { BetaNav.radio = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val cs = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxSize(), color = cs.background) {
            var dial by remember { mutableStateOf(Radio.dials.first()) }
            var saved by remember { mutableStateOf(false) }
            var typed by remember { mutableStateOf("") }
            var stations by remember { mutableStateOf<List<Station>?>(null) }
            var again by remember { mutableIntStateOf(0) }
            var fresh by remember { mutableStateOf(false) }
            val focus = LocalFocusManager.current
            LaunchedEffect(dial, again) {
                stations = null
                stations = Radio.stations(context, dial, fresh)
                fresh = false
            }
            Column(Modifier.fillMaxSize().prismPage(cs.background).statusBarsPadding().navigationBarsPadding()) {
                val shown = if (saved) Radio.favourites.toList() else stations
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(16.dp)) {
                            Box(Modifier.align(Alignment.CenterStart)) { Ring(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { BetaNav.radio = false } }
                            Text("Live Radio", Modifier.align(Alignment.Center), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = cs.onBackground)
                            Box(Modifier.align(Alignment.CenterEnd)) { Ring(Icons.Rounded.Refresh, "Refresh") { fresh = true; again++ } }
                        }
                    }
                    item {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(CircleShape).background(cs.onBackground.copy(alpha = 0.07f)).padding(horizontal = 18.dp, vertical = 12.dp)) {
                            if (typed.isEmpty()) Text("Search any station", color = cs.onSurfaceVariant, fontSize = 14.sp)
                            BasicTextField(
                                typed, { typed = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                                textStyle = TextStyle(color = cs.onBackground, fontSize = 14.sp), cursorBrush = SolidColor(cs.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = {
                                    if (typed.isNotBlank()) { saved = false; dial = Dial("Search", search = typed.trim()) }
                                    focus.clearFocus()
                                }),
                            )
                        }
                    }
                    item {
                        FlowRow(
                            Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Chip("Favourites", saved) { saved = true }
                            Radio.dials.forEach { one -> Chip(one.name, !saved && dial === one) { saved = false; typed = ""; dial = one } }
                        }
                    }
                    when {
                        shown == null -> item { RadioNote("Finding stations…") }
                        shown.isEmpty() -> item {
                            RadioNote(if (saved) "Tap the heart on a station to keep it here." else "No stations found. Check your internet and tap refresh.")
                        }
                        else -> items(shown, key = { it.id }) { StationRow(it) }
                    }
                }
                Radio.playing?.let { station ->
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
                        Ring(if (Radio.on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (Radio.on) "Pause" else "Play") { Radio.toggle(context) }
                        Spacer(Modifier.width(8.dp))
                        Ring(Icons.Rounded.Close, "Stop") { Radio.stop(context) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Ring(icon: ImageVector, label: String, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground
    Box(
        Modifier.size(42.dp).clip(CircleShape).background(ink.copy(alpha = 0.07f)).glassPane(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = ink) }
}

@Composable
private fun Chip(name: String, on: Boolean, onClick: () -> Unit) {
    Text(
        name, color = if (on) Color.White else MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
        modifier = Modifier.prismChip(on).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
    )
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
        Ring(if (kept) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (kept) "Remove favourite" else "Add favourite") { Radio.favourite(context, station) }
    }
}
