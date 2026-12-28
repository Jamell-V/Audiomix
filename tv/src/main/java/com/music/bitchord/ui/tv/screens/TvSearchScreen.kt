package com.music.bitchord.ui.tv.screens

import android.view.KeyEvent
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.media3.session.MediaController
import com.music.bitchord.data.model.EntityType
import com.music.bitchord.data.model.SearchHistoryEntity
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.PlayerState
import com.music.bitchord.playback.toMediaItem
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.screens.SearchScreen
import com.music.bitchord.ui.tv.dialogs.TvSongMenu
import com.music.bitchord.ui.tv.dialogs.startStation
import com.music.bitchord.ui.tv.theme.TvDimensions
import kotlinx.coroutines.launch

/** Search is the phone's own page, worked with the remote. */
@Composable
fun TvSearchScreen(
    viewModel: MainViewModel,
    mediaController: MediaController?,
    playerState: PlayerState,
    onNavigateToDetail: (browseId: String, title: String, subtitle: String, thumbnailUrl: String?, type: BrowseType) -> Unit,
    onNavigateToNowPlaying: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val query by viewModel.query.collectAsState()
    val results by viewModel.results.collectAsState()
    val filter by viewModel.filter.collectAsState()
    val history by viewModel.searchHistory.collectAsState()
    val suggestions by viewModel.suggestions.collectAsState()
    val typeahead by viewModel.typeaheadResults.collectAsState()
    val loadingMore by viewModel.searchLoadingMore.collectAsState()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    var menuSong by remember { mutableStateOf<Song?>(null) }

    // As on the phone: a search hit plays and builds a station from itself.
    val playRadio: (Song) -> Unit = { song ->
        scope.launch { mediaController?.startStation(song) }
        onNavigateToNowPlaying()
    }
    val keep: (Song) -> Unit = { song ->
        viewModel.recordEntity(
            SearchHistoryEntity(
                id = song.videoId,
                title = song.title,
                subtitle = song.artist,
                artworkUrl = song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ),
        )
    }

    CompositionLocalProvider(LocalIndication provides com.music.bitchord.beta.TvRing) {
        Box(
            modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp)
                // The text field would otherwise keep the remote to itself.
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_DOWN -> focusManager.moveFocus(FocusDirection.Down)
                        KeyEvent.KEYCODE_DPAD_UP -> focusManager.moveFocus(FocusDirection.Up)
                        else -> false
                    }
                },
        ) {
            SearchScreen(
                query = query,
                onQueryChange = viewModel::onQueryChange,
                filter = filter,
                currentSong = playerState.song,
                isPlaying = playerState.isPlaying,
                onFilterChange = viewModel::onFilterChange,
                results = results,
                loadingMore = loadingMore,
                onLoadMore = viewModel::loadMoreSearchResults,
                listState = listState,
                scrollResetTrigger = 0,
                focusRequested = false,
                onFocusHandled = {},
                onSongClick = { songs, index -> songs.getOrNull(index)?.let { keep(it); playRadio(it) } },
                onSongLongPress = { menuSong = it },
                onSongSwipe = { mediaController?.let { c -> c.addMediaItem(c.currentMediaItemIndex + 1, it.toMediaItem()) } },
                onTopResultPlay = { keep(it); playRadio(it) },
                onTopResultPlaylist = { menuSong = it },
                onBrowseClick = { item ->
                    viewModel.recordEntity(
                        SearchHistoryEntity(
                            id = item.browseId,
                            title = item.title,
                            subtitle = item.subtitle,
                            artworkUrl = item.thumbnailUrl,
                            entityType = when (item.type) {
                                BrowseType.ALBUM -> EntityType.ALBUM
                                BrowseType.ARTIST -> EntityType.ARTIST
                                BrowseType.PLAYLIST -> EntityType.PLAYLIST
                                BrowseType.OTHER -> EntityType.OTHER
                            },
                        ),
                    )
                    onNavigateToDetail(item.browseId, item.title, item.subtitle, item.thumbnailUrl, item.type)
                },
                history = history,
                suggestions = suggestions,
                typeaheadResults = typeahead,
                onSubmit = viewModel::submitSearch,
                onSuggestionClick = viewModel::searchFor,
                onHistoryClick = { entity ->
                    if (entity.entityType == EntityType.TRACK) {
                        playRadio(Song(videoId = entity.id, title = entity.title, artist = entity.subtitle, thumbnailUrl = entity.artworkUrl))
                    } else {
                        val type = when (entity.entityType) {
                            EntityType.ALBUM -> BrowseType.ALBUM
                            EntityType.ARTIST -> BrowseType.ARTIST
                            EntityType.PLAYLIST -> BrowseType.PLAYLIST
                            else -> BrowseType.OTHER
                        }
                        onNavigateToDetail(entity.id, entity.title, entity.subtitle, entity.artworkUrl, type)
                    }
                },
                onHistoryRemove = viewModel::removeSearch,
                onHistoryClear = viewModel::clearSearchHistory,
                onTypeaheadLongPress = { menuSong = it },
                contentPadding = PaddingValues(bottom = 45.dp),
                topPadding = TvDimensions.ContentTop,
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
