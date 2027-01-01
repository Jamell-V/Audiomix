package com.music.bitchord.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.data.spotify.SpotifyLibrary
import com.music.bitchord.data.spotify.SpotifyPlaylist

private val WRAPPED = Regex("(your top songs \\d{4}|your all-time top songs|.*wrapped.*)", RegexOption.IGNORE_CASE)

/**
 * Audiomix: Spotify Wrapped in Replay's place while Spotify content is on. Spotify
 * lets out each year's Wrapped as its "Your Top Songs" playlist; these are those.
 */
@Composable
fun SpotifyWrappedScreen(onOpen: (SpotifyPlaylist) -> Unit, contentPadding: PaddingValues) {
    val found by produceState<Result<List<SpotifyPlaylist>>?>(null) {
        value = runCatching {
            SpotifyLibrary.playlists().filter { WRAPPED.matches(it.name.trim()) }.sortedByDescending { it.name }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            Text(
                "Spotify Wrapped",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
        item { WrappedTest() }
        val result = found
        val years = result?.getOrNull()
        when {
            result == null -> item { CircularProgressIndicator(Modifier.padding(20.dp)) }
            years.isNullOrEmpty() -> item {
                Text(
                    if (result.isFailure) "Spotify could not be reached. Open this again."
                    else "No Wrapped in your library yet. In Spotify, add a \"Your Top Songs\" playlist to your library.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp),
                )
            }
            else -> items(years, key = { it.id }) { year ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(year) }.padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    AsyncImage(
                        model = year.imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(96.dp).clip(com.music.bitchord.ui.artCorner(12)),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(year.name, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                    }
                }
            }
        }
    }
}

/** Audiomix Beta: asks Spotify for the real Wrapped once and shows what it answers. */
@Composable
private fun WrappedTest() {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var asking by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<String?>(null) }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            enabled = !asking,
            onClick = {
                asking = true
                answer = null
                scope.launch {
                    answer = try {
                        SpotifyLibrary.wrappedProbe()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        "No answer: ${e.message ?: e.javaClass.simpleName}"
                    }
                    asking = false
                }
            },
        ) { Text(if (asking) "Asking Spotify..." else "Test real Wrapped") }
        answer?.let { text ->
            TextButton(onClick = { clipboard.setText(AnnotatedString(text)) }) { Text("Copy answer") }
            SelectionContainer {
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
