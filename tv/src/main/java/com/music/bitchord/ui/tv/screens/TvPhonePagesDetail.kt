package com.music.bitchord.ui.tv.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.SongRow
import com.music.bitchord.ui.icons.PrismGlyphs
import com.music.bitchord.ui.screens.ArtistShelfGridPage
import com.music.bitchord.ui.screens.PrismArtistPage
import com.music.bitchord.ui.screens.SectionCard
import com.music.bitchord.ui.screens.headerLines
import com.music.bitchord.ui.screens.playtime
import com.music.bitchord.ui.theme.rememberArtworkPalette
import com.music.bitchord.ui.tv.components.TvActivityIndicator
import com.music.bitchord.ui.tv.components.TvErrorState
import kotlinx.coroutines.delay

/** Puts the remote on a page as soon as it has something to take it. */
@Composable
private fun rememberPageFocus(key: Any?): FocusRequester {
    val focus = remember { FocusRequester() }
    LaunchedEffect(key) {
        repeat(8) {
            delay(150)
            if (runCatching { focus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }
    return focus
}

/** An artist: the phone's own artist page, with more covers across. */
@Composable
internal fun TvPhoneArtist(
    page: DetailPage,
    playing: Song?,
    isPlaying: Boolean,
    onPlay: (List<Song>, Int) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onSongMenu: (Song) -> Unit,
    onOpenItem: (ShelfItem) -> Unit,
    onToggleSubscription: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val songs = (page.songs as? UiState.Success)?.data.orEmpty()
    val palette = rememberArtworkPalette(imageUrl = page.thumbnailUrl)
    val listState = rememberLazyListState()
    var shelf by remember(page.browseId) { mutableStateOf<HomeShelf?>(null) }
    val focus = rememberPageFocus(page.browseId to (shelf == null))
    BackHandler(enabled = shelf != null) { shelf = null }
    CompositionLocalProvider(LocalIndication provides com.music.bitchord.beta.TvRing) {
        Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).focusRequester(focus).focusGroup()) {
            val open = shelf
            if (open == null) {
                PrismArtistPage(
                    page = page, palette = palette, songs = songs, listState = listState,
                    currentSong = playing, isPlaying = isPlaying, bottomPadding = 48.dp,
                    onSongClick = onPlay, onSongLongPress = onSongMenu,
                    onPlay = { onPlay(it, 0) }, onShuffle = onShuffle,
                    onItemClick = onOpenItem, onItemLongPress = null,
                    onShowAll = { shelf = it },
                    subscription = page.subscription?.takeIf { onToggleSubscription != null },
                    onToggleSubscription = onToggleSubscription,
                    columns = 5,
                )
            } else {
                ArtistShelfGridPage(
                    shelf = open, palette = palette, onItemClick = onOpenItem,
                    onItemLongPress = null, contentPadding = PaddingValues(bottom = 48.dp),
                )
            }
        }
    }
}

/**
 * An album or playlist: the cover, its names and buttons stay on the left, the
 * phone's own song rows run down the right.
 */
@Composable
internal fun TvPhoneRelease(
    page: DetailPage,
    playing: Song?,
    isPlaying: Boolean,
    numbered: Boolean,
    onPlay: (List<Song>, Int) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onSongMenu: (Song) -> Unit,
    onOpenItem: (ShelfItem) -> Unit,
    onToggleLibrary: (() -> Unit)?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val songs = (page.songs as? UiState.Success)?.data.orEmpty()
    val (credit, meta) = page.headerLines(songs.size, songs.playtime())
    val tinted = rememberArtworkPalette(imageUrl = page.thumbnailUrl)
    val paper = MaterialTheme.colorScheme.background
    val ink = MaterialTheme.colorScheme.onBackground
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val palette = tinted.copy(
        background = paper, wash = paper, onBackground = ink, onBackgroundVariant = grey,
        elevated = ink.copy(alpha = 0.07f).compositeOver(paper), divider = ink.copy(alpha = 0.08f),
    )
    val focus = rememberPageFocus(page.browseId to songs.isNotEmpty())
    CompositionLocalProvider(LocalIndication provides com.music.bitchord.beta.TvRing) {
        BoxWithConstraints(modifier.fillMaxSize().background(paper)) {
            val sleeve = minOf(maxWidth * 0.26f, maxHeight * 0.48f)
            Row(Modifier.fillMaxSize().padding(start = 28.dp, end = 12.dp)) {
                Column(Modifier.width(sleeve).fillMaxHeight().padding(top = 32.dp)) {
                    AsyncImage(
                        model = page.thumbnailUrl.artworkAt(720),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(com.music.bitchord.ui.artCorner(8)).background(palette.elevated),
                    )
                    Text(page.title, color = ink, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp))
                    if (credit.isNotBlank()) Text(credit, color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    if (meta.isNotBlank()) Text(meta, color = grey, fontSize = 13.sp, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
                    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Round(PrismGlyphs.Play, "Play", ink, Modifier.focusRequester(focus)) { if (songs.isNotEmpty()) onPlay(songs, 0) }
                        Round(com.music.bitchord.ui.icons.BitChordIcons.Shuffle, "Shuffle", ink) { onShuffle(songs) }
                        val saved = page.library?.saved
                        if (saved != null && onToggleLibrary != null) {
                            Round(
                                if (saved) PrismGlyphs.CheckCircle else PrismGlyphs.Add, if (saved) "Saved" else "Save",
                                if (saved) MaterialTheme.colorScheme.primary else ink, onClick = onToggleLibrary,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(20.dp))
                LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(top = 24.dp, bottom = 48.dp)) {
                    when (val state = page.songs) {
                        is UiState.Loading -> item {
                            Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) { TvActivityIndicator() }
                        }
                        is UiState.Error -> item { TvErrorState(message = state.message, onRetry = onRetry, modifier = Modifier.height(224.dp)) }
                        is UiState.Success -> itemsIndexed(songs, key = { i, s -> "$i-${s.videoId}" }) { index, song ->
                            val current = song.videoId == playing?.videoId
                            SongRow(
                                song = if (numbered) song else song.copy(thumbnailUrl = song.thumbnailUrl ?: page.thumbnailUrl),
                                onClick = { onPlay(songs, index) },
                                onLongPress = { onSongMenu(song) },
                                trackNumber = if (numbered) index + 1 else null,
                                subtitleColor = grey,
                                isCurrent = current,
                                isPlaying = current && isPlaying,
                                activeTint = MaterialTheme.colorScheme.primary,
                                searchPlayingStyle = true,
                            )
                        }
                    }
                    val suggested = page.suggestedSongs
                    if (suggested.isNotEmpty()) {
                        item { Heading("Suggested", ink) }
                        itemsIndexed(suggested, key = { i, s -> "s$i-${s.videoId}" }) { index, song ->
                            SongRow(
                                song = song,
                                onClick = { onPlay(suggested, index) },
                                onLongPress = { onSongMenu(song) },
                                subtitleColor = grey,
                            )
                        }
                    }
                    page.sections.filterNot { it.items.isEmpty() || it.title.contains("video", ignoreCase = true) }.forEach { shelf ->
                        item { Heading(shelf.title, ink) }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(shelf.items) { item ->
                                    SectionCard(item = item, palette = palette, onClick = { onOpenItem(item) }, modifier = Modifier.width(132.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String, color: Color) {
    Text(text, color = color, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 22.dp, bottom = 10.dp))
}

@Composable
private fun Round(icon: ImageVector, label: String, tint: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(48.dp).clip(CircleShape).border(1.5.dp, tint.copy(alpha = 0.35f), CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(24.dp))
    }
}
