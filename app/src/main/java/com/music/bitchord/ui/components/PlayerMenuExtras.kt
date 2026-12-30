package com.music.bitchord.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.Song

/** The listener's own tags on songs, kept on this phone. */
object SongTags {
    private fun store(context: Context) = context.getSharedPreferences("song_tags", Context.MODE_PRIVATE)

    fun of(context: Context, videoId: String): Set<String> = store(context).getStringSet("t:$videoId", null).orEmpty()

    fun all(context: Context): List<String> = store(context).all.filterKeys { it.startsWith("t:") }.values
        .flatMap { (it as? Set<*>).orEmpty().filterIsInstance<String>() }.distinct().sortedBy { it.lowercase() }

    fun set(context: Context, song: Song, tags: Set<String>) {
        store(context).edit().apply {
            if (tags.isEmpty()) {
                remove("t:${song.videoId}")
                remove("s:${song.videoId}")
            } else {
                putStringSet("t:${song.videoId}", tags)
                putString("s:${song.videoId}", listOf(song.title, song.artist, song.thumbnailUrl.orEmpty()).joinToString("\u0001"))
            }
        }.apply()
    }

    fun songs(context: Context, tag: String): List<Song> = store(context).all.keys.filter { it.startsWith("t:") }
        .map { it.removePrefix("t:") }
        .filter { tag in of(context, it) }
        .mapNotNull { id ->
            val parts = store(context).getString("s:$id", null)?.split("\u0001") ?: return@mapNotNull null
            Song(id, parts.getOrElse(0) { "" }, parts.getOrElse(1) { "" }, parts.getOrElse(2) { "" }.ifEmpty { null })
        }
}

@Composable
fun TagDialog(song: Song, onPlay: (List<Song>) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var mine by remember(song.videoId) { mutableStateOf(SongTags.of(context, song.videoId)) }
    var typed by remember { mutableStateOf("") }
    val known = remember(mine) { (SongTags.all(context) + mine).distinct() }
    fun save(tags: Set<String>) {
        mine = tags
        SongTags.set(context, song, tags)
    }
    PageAlert(
        onDismissRequest = onDismiss,
        title = { Text("Tags") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(typed, { typed = it.take(30) }, singleLine = true, label = { Text("New tag") }, modifier = Modifier.fillMaxWidth())
                known.forEach { tag ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(tag in mine, { on -> save(if (on) mine + tag else mine - tag) })
                        Text(tag, Modifier.weight(1f))
                        TextButton({ onDismiss(); onPlay(SongTags.songs(context, tag)) }, enabled = SongTags.songs(context, tag).isNotEmpty()) { Text("Play") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({
                typed.trim().takeIf { it.isNotEmpty() }?.let { save(mine + it) }
                onDismiss()
            }) { Text("Done") }
        },
    )
}

/** The rows of the player's menu switched off in "Edit this menu". */
object MenuHidden {
    private fun store(context: Context) = context.getSharedPreferences("player_menu", Context.MODE_PRIVATE)
    fun hidden(context: Context): Set<String> = store(context).getStringSet("off", null) ?: emptySet()
    fun set(context: Context, hidden: Set<String>) = store(context).edit().putStringSet("off", hidden).apply()
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun EditMenuDialog(rows: List<Triple<String, String, androidx.compose.ui.graphics.vector.ImageVector>>, hidden: Set<String>, onChange: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    val half = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.5f
    val cs = androidx.compose.material3.MaterialTheme.colorScheme
    val (accent, _) = menuTones()
    val card = menuCardColor()
    val corner = androidx.compose.foundation.shape.RoundedCornerShape(26.dp)
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cs.background,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = half).padding(horizontal = 14.dp)) {
            Text("Edit menu", Modifier.padding(start = 8.dp), color = cs.onBackground, fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold)
            Text("Choose what the song menu shows", Modifier.padding(start = 8.dp, bottom = 12.dp), color = cs.onSurfaceVariant, fontSize = 13.sp)
            Column(Modifier.weight(1f, fill = false).padding(bottom = 14.dp).clip(corner).background(card).verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                rows.forEach { (key, label, icon) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onChange(if (key in hidden) hidden - key else hidden + key) }.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MenuChip(icon, 42)
                        Text(label, Modifier.weight(1f).padding(start = 12.dp), color = cs.onBackground, fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        Switch(
                            checked = key !in hidden,
                            onCheckedChange = { on -> onChange(if (on) hidden - key else hidden + key) },
                            colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = accent, checkedThumbColor = cs.background, checkedBorderColor = accent),
                        )
                    }
                }
            }
        }
    }
}
