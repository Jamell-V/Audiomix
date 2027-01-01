package com.music.bitchord.beta

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.ui.glassFill
import com.music.bitchord.ui.glassPane
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The radio and news cards on Home: two of each, in places of their own. A card keeps its
 * station or story until Home is pulled to refresh ([round] then moves on), also across openings.
 */
private fun cards(context: Context) = context.getSharedPreferences("audiomix_home_cards", Context.MODE_PRIVATE)

private fun kept(context: Context, key: String): JSONObject? =
    cards(context).getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() }

private fun keep(context: Context, key: String, value: JSONObject) {
    cards(context).edit().putString(key, value.toString()).apply()
}

private val Live = Color(0xFFE5484D)

/** Slot 0 is a famous station, slot 1 one from Zambia. */
@Composable
internal fun HomeRadioCard(slot: Int, round: Int) {
    val context = LocalContext.current.applicationContext
    val key = "radio$slot"
    var station by remember { mutableStateOf(kept(context, key)?.optJSONObject("station")?.let { Station.of(it) }) }
    var cover by remember { mutableStateOf<File?>(null) }
    LaunchedEffect(round) {
        val saved = kept(context, key)
        if (saved != null && saved.optInt("round") == round) return@LaunchedEffect
        val list = runCatching { Radio.stations(context, if (slot == 0) Radio.trending else Radio.zambia, false) }.getOrDefault(emptyList())
        if (list.isEmpty()) return@LaunchedEffect
        val next = list[Math.floorMod(round, list.size)]
        keep(context, key, JSONObject().put("round", round).put("station", next.json()))
        station = next
    }
    val one = station ?: return
    LaunchedEffect(one.id) { cover = runCatching { RadioArt.cover(context, one) }.getOrNull() }
    val cs = MaterialTheme.colorScheme
    val current = Radio.playing?.id == one.id
    val tune = { if (current) Radio.toggle(context) else Radio.play(context, one) }
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(shape).background(glassFill(cs.surface)).glassPane(shape).clickable { tune() }.padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(96.dp).clip(RoundedCornerShape(16.dp)).background(cs.surfaceVariant)) {
                cover?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Live))
                    Text("Live radio", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = cs.onSurfaceVariant, maxLines = 1)
                }
                Text(one.name, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val where = listOf(one.country, one.kind.substringBefore(",")).filter { it.isNotBlank() }.joinToString(" · ")
                if (where.isNotEmpty()) Text(where, fontSize = 12.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("All stations", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = cs.primary, maxLines = 1, modifier = Modifier.clickable { RadioNav.open = true }.padding(vertical = 2.dp))
            }
            Box(Modifier.size(46.dp).clip(CircleShape).background(cs.onSurface).clickable { tune() }, contentAlignment = Alignment.Center) {
                val playing = current && Radio.on
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", tint = cs.surface)
            }
        }
    }
}

private fun Story.json() = JSONObject().put("title", title).put("link", link).put("source", source)
    .put("about", about).put("image", image.orEmpty()).put("at", at).put("body", body)

private fun story(o: JSONObject) = Story(
    o.optString("title"), o.optString("link"), o.optString("source"), o.optString("about"),
    o.optString("image").takeIf { it.isNotEmpty() }, o.optLong("at"), o.optString("body"),
)

/** Slot 0 is world news, slot 1 Zambian news. */
@Composable
internal fun HomeNewsCard(slot: Int, round: Int) {
    val context = LocalContext.current.applicationContext
    val key = "news$slot"
    var shown by remember { mutableStateOf(kept(context, key)?.optJSONObject("story")?.let { story(it) }) }
    LaunchedEffect(round) {
        val saved = kept(context, key)
        if (saved != null && saved.optInt("round") == round) return@LaunchedEffect
        NewsLook.load(context)
        val topic = News.regions.firstOrNull { it.name == if (slot == 0) "World" else "Zambia" } ?: News.regions.first()
        val list = runCatching { News.stories(context, topic, false) }.getOrDefault(emptyList())
        val before = saved?.optJSONArray("before")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
        val fresh = list.filter { it.link !in before && !NewsLook.isRead(it.link) }
        // A whole story with a picture first; failing that, whatever is newest.
        val next = fresh.firstOrNull { News.whole(it) && (it.image ?: News.leads[it.link]) != null }
            ?: fresh.firstOrNull() ?: list.firstOrNull() ?: return@LaunchedEffect
        keep(context, key, JSONObject().put("round", round).put("story", next.json()).put("before", JSONArray((before + next.link).takeLast(40))))
        shown = next
    }
    val one = shown ?: return
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(shape).background(glassFill(cs.surface)).glassPane(shape).clickable {
            NewsLook.markRead(context, one)
            NewsNav.pending = one
            NewsNav.open = true
        },
    ) {
        (one.image ?: News.leads[one.link])?.let { Picture(it, Modifier.fillMaxWidth().aspectRatio(1.9f)) }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(if (slot == 0) "World news" else "Zambia news", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = cs.primary)
            Text(one.title, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, color = cs.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text("${one.source} · ${ago(one.at)}", fontSize = 12.sp, color = cs.onSurfaceVariant, maxLines = 1)
        }
    }
}
