package com.music.bitchord.ui.components

import com.music.bitchord.ui.glassPane
import com.music.bitchord.ui.glassFill
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.data.SongInfo
import com.music.bitchord.data.SongInfoRepository
import com.music.bitchord.data.model.Song
import java.text.NumberFormat

/**
 * Song details, laid out as Prism does it: a sheet that slides up from the foot, the song named at
 * the top and each fact under a small heading. A fact YouTube doesn't give has no row. It is a
 * window of its own, so it also comes up over the player and its menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SongInfoDialog(song: Song, onDismiss: () -> Unit) {
    var retry by remember(song.videoId) { mutableIntStateOf(0) }
    val info by produceState<SongInfo?>(null, song, retry) {
        value = null
        value = SongInfoRepository.load(song)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text(stringResource(R.string.song_info), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    listOf(song.title, song.artist).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val facts = info
            if (facts == null) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            DetailRow(stringResource(R.string.song_info_album), facts?.album ?: song.albumName)
            DetailRow(stringResource(R.string.song_info_release_date), facts?.releaseDate ?: facts?.releaseYear)
            DetailRow(stringResource(R.string.song_info_views), facts?.views?.let { v -> v.toLongOrNull()?.let { NumberFormat.getIntegerInstance().format(it) } ?: v })
            DetailRow(stringResource(R.string.song_info_likes), facts?.likes)
            DetailRow(stringResource(R.string.song_info_comments), facts?.comments)
            facts?.credits?.forEach { DetailRow(it.role, it.text) }
            if (facts?.failed == true) {
                Text(stringResource(R.string.song_info_error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { retry++ }) { Text(stringResource(R.string.song_info_retry)) }
            }
        }
    }
}

/** A small heading over its fact, on a soft card. */
@Composable
private fun DetailRow(label: String, value: Any?) {
    val words = value?.toString()?.takeIf { it.isNotBlank() } ?: return
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(glassFill(MaterialTheme.colorScheme.surfaceVariant))
            .glassPane(shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(words, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}
