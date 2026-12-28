package com.music.bitchord.ui.tv.screens

import com.music.bitchord.data.model.ShelfItem
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.media3.session.MediaController
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.playback.PlayerState
import com.music.bitchord.playback.playSongs
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.tv.components.TvActivityIndicator
import com.music.bitchord.ui.tv.components.TvButton
import com.music.bitchord.ui.tv.components.TvChromePinned
import com.music.bitchord.ui.tv.components.TvChromeScrollEffect
import com.music.bitchord.ui.tv.components.TvEmptyState
import com.music.bitchord.ui.tv.components.TvErrorState
import com.music.bitchord.ui.tv.components.TvListRow
import com.music.bitchord.ui.tv.components.TvLockup
import com.music.bitchord.ui.tv.components.TvSongRow
import com.music.bitchord.ui.tv.dialogs.TvSongMenu
import com.music.bitchord.ui.tv.theme.TvDimensions
import com.music.bitchord.ui.tv.theme.TvGlass
import kotlinx.coroutines.launch

/** One entry in Library's sidebar. [key] survives the library reloading under it. */
private sealed class LibraryCategory(val key: String, val title: String) {
    data object RecentlyPlayed : LibraryCategory("recent", "Recently Played")
    data object Liked : LibraryCategory("liked", "Liked Songs")
    data object Songs : LibraryCategory("songs", "Songs")
    class Collection(val shelf: HomeShelf) : LibraryCategory("shelf:${shelf.title}", shelf.title)
}

/**
 * Library, as Apple Music lays it out on tvOS: categories down the left, the
 * focused one's contents on the right. The sidebar follows focus, so moving
 * down it previews each category; Downloaded and On This Device open pages.
 */
/** Library is the phone's own page; only "Show all" opens the TV grid. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TvLibraryScreen(
    viewModel: MainViewModel,
    mediaController: MediaController?,
    playerState: PlayerState,
    onNavigateToDetail: (browseId: String, title: String, subtitle: String, thumbnailUrl: String?, type: BrowseType) -> Unit,
    onNavigateToNowPlaying: () -> Unit,
    onOpenAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val signedIn by viewModel.signedIn.collectAsState()
    val libraryState by viewModel.library.collectAsState()
    val scope = rememberCoroutineScope()
    var menuSong by remember { mutableStateOf<Song?>(null) }
    var showAll by remember { mutableStateOf<HomeShelf?>(null) }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    TvChromeScrollEffect(list)

    val play: (Song) -> Unit = { song ->
        scope.launch { mediaController?.playSongs(listOf(song), 0) }
        onNavigateToNowPlaying()
    }
    val open: (ShelfItem) -> Unit = { item ->
        val id = item.browseId
        when {
            id == "audiomix:podcasts" -> com.music.bitchord.ui.podcasts.PodcastNav.open(com.music.bitchord.ui.podcasts.PodcastPage.LikedPodcasts)
            id == "audiomix:audiobooks" -> com.music.bitchord.ui.podcasts.PodcastNav.open(com.music.bitchord.ui.podcasts.PodcastPage.LikedBooks)
            else -> openShelfItem(item, play, onNavigateToDetail)
        }
    }

    val shelf = showAll
    if (shelf != null) {
        androidx.activity.compose.BackHandler { showAll = null }
        Box(modifier = modifier.fillMaxSize().padding(top = TvDimensions.ContentTop)) {
            TvLibraryGrid(shelf = shelf, onPlaySong = play, onNavigateToDetail = onNavigateToDetail)
        }
    } else {
        val links = listOf(
            com.music.bitchord.ui.screens.LibraryLink(
                ShelfItem(title = "On This Device", subtitle = "", thumbnailUrl = null, videoId = null, browseId = "local:all"),
                com.music.bitchord.ui.icons.Sym.Smartphone,
            ),
            com.music.bitchord.ui.screens.LibraryLink(
                ShelfItem(title = "Downloads", subtitle = "", thumbnailUrl = null, videoId = null, browseId = "local:downloads"),
                com.music.bitchord.ui.icons.Sym.Download,
            ),
        )
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.foundation.LocalIndication provides com.music.bitchord.beta.TvRing,
        ) {
            com.music.bitchord.ui.screens.LibraryScreen(
                signedIn = signedIn,
                state = libraryState,
                listState = list,
                onShelfItemClick = open,
                onShelfItemLongPress = { item -> menuSong = item.toSong() },
                onNewPlaylist = { TvExtras.newPlaylist = true },
                onShowAll = { showAll = it },
                replay = { com.music.bitchord.ui.replay.LibraryReplayAndStreaks(onOpenReplay = { TvExtras.replay = true }) },
                topArtists = com.music.bitchord.ui.replay.rememberTopArtists(),
                onSignIn = onOpenAccount,
                onRetry = { viewModel.loadLibrary() },
                refreshing = false,
                onRefresh = { viewModel.loadLibrary() },
                pullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState(),
                modifier = modifier,
                contentPadding = PaddingValues(
                    start = TvDimensions.SafeMarginHorizontal,
                    end = TvDimensions.SafeMarginHorizontal,
                    top = TvDimensions.ContentTop,
                    bottom = 38.dp,
                ),
                links = links,
                deviceItems = emptyList(),
                showTitle = true,
            )
        }
    }

    menuSong?.let { song ->
        TvSongMenu(
            song = song,
            viewModel = viewModel,
            mediaController = mediaController,
            onNavigateToDetail = onNavigateToDetail,
            onDismiss = { menuSong = null },
        )
    }
}

@Composable
private fun TvRecentlyPlayed(
    viewModel: MainViewModel,
    playingId: String?,
    isPlaying: Boolean,
    onPlay: (List<Song>, Int) -> Unit,
    onSongMenu: (Song) -> Unit,
) {
    LaunchedEffect(Unit) { viewModel.loadHistory() }
    val history by viewModel.history.collectAsState()
    when (val state = history) {
        UiState.Loading -> TvPaneLoading()
        is UiState.Error -> TvErrorState(message = state.message, onRetry = { viewModel.loadHistory() })
        is UiState.Success -> if (state.data.isEmpty()) {
            TvEmptyState(title = "Nothing Played Yet", message = "Songs you play show up here.")
        } else {
            TvLibrarySongs(state.data, playingId, isPlaying, onPlay, onSongMenu)
        }
    }
}

@Composable
private fun TvLibrarySongs(
    songs: List<Song>,
    playingId: String?,
    isPlaying: Boolean,
    onPlay: (List<Song>, Int) -> Unit,
    onSongMenu: (Song) -> Unit,
) {
    if (songs.isEmpty()) {
        TvEmptyState(title = "No Songs", message = "There's nothing here yet.")
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = TvDimensions.SafeMarginHorizontal, top = 5.dp, bottom = 38.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(songs, key = { index, song -> "${song.videoId}#$index" }) { index, song ->
            TvSongRow(
                song = song,
                isCurrent = song.videoId == playingId,
                isPlaying = isPlaying,
                showArtwork = true,
                onClick = { onPlay(songs, index) },
                onLongClick = { onSongMenu(song) },
            )
        }
    }
}

@Composable
private fun TvLibraryGrid(
    shelf: HomeShelf,
    onPlaySong: (Song) -> Unit,
    onNavigateToDetail: (browseId: String, title: String, subtitle: String, thumbnailUrl: String?, type: BrowseType) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(120.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 22.dp, end = TvDimensions.SafeMarginHorizontal, top = 11.dp, bottom = 38.dp),
        horizontalArrangement = Arrangement.spacedBy(TvDimensions.CardSpacing),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(shelf.items, key = { it.browseId ?: it.videoId ?: it.title }) { item ->
            val artist = item.browseId?.startsWith("UC") == true
            TvLockup(
                title = item.title,
                subtitle = if (artist) null else item.subtitle,
                artworkUrl = item.thumbnailUrl,
                circle = artist,
                width = 120.dp,
                onClick = { openShelfItem(item, onPlaySong, onNavigateToDetail) },
            )
        }
    }
}

@Composable
private fun TvPaneLoading() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        TvActivityIndicator()
    }
}

/** The library failed to load; Recently Played still works, so this sits at the bottom instead of replacing it. */
@Composable
private fun TvLibraryBanner(message: String, onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(bottom = 22.dp), contentAlignment = Alignment.BottomCenter) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            androidx.compose.material3.Text(
                text = message,
                style = com.music.bitchord.ui.tv.theme.TvType.Caption,
                color = TvGlass.TextSecondary,
                maxLines = 1,
            )
            TvButton(text = "Reload Library", onClick = onRetry)
        }
    }
}
