package com.music.bitchord.ui.tv.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.session.MediaController
import com.music.bitchord.beta.TvRing
import com.music.bitchord.playback.playSongs
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.components.AppLanguageDialog
import com.music.bitchord.ui.components.LyricsSourcesDialog
import com.music.bitchord.ui.components.PlaylistPickerSheet
import com.music.bitchord.ui.components.TranslationLanguageDialog
import com.music.bitchord.ui.replay.MiniReplayScreen
import com.music.bitchord.ui.replay.ReplayStoryPage
import com.music.bitchord.ui.replay.WrappedStories
import com.music.bitchord.ui.replay.rememberReplayState
import com.music.bitchord.ui.screens.HistoryScreen
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch

enum class TvPicker { LYRICS, TRANSLATION, LANGUAGE }

/** Phone pages a television opens over whatever is on screen. */
object TvExtras {
    var picker by mutableStateOf<TvPicker?>(null)
    var replay by mutableStateOf(false)
    var newPlaylist by mutableStateOf(false)
}

/** A full-screen window of its own, so the remote stays inside it. */
@Composable
private fun TvWindow(onClose: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalIndication provides TvRing) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
        }
    }
}

@Composable
fun TvExtrasHost(viewModel: MainViewModel, mediaController: MediaController?) {
    TvExtras.picker?.let { picker ->
        val haze = remember { HazeState() }
        val close = { TvExtras.picker = null }
        TvWindow(close) {
            Box(Modifier.fillMaxSize().padding(horizontal = 180.dp)) {
                when (picker) {
                    TvPicker.LYRICS -> LyricsSourcesDialog(hazeState = haze, onDismiss = close)
                    TvPicker.TRANSLATION -> TranslationLanguageDialog(hazeState = haze, onDismiss = close)
                    TvPicker.LANGUAGE -> AppLanguageDialog(hazeState = haze, onDismiss = close)
                }
            }
        }
    }

    if (TvExtras.newPlaylist) {
        val playlists by viewModel.playlists.collectAsState()
        val loading by viewModel.playlistsLoading.collectAsState()
        CompositionLocalProvider(LocalIndication provides TvRing) {
            PlaylistPickerSheet(
                playlists = playlists,
                loading = loading,
                startCreating = true,
                onDismiss = { TvExtras.newPlaylist = false },
                onAdd = {},
                onCreate = { title, privacy -> viewModel.createPlaylist(title, privacy, null) },
            )
        }
    }

    if (TvExtras.replay) TvReplay(viewModel, mediaController)
}

@Composable
private fun TvReplay(viewModel: MainViewModel, mediaController: MediaController?) {
    var story by remember { mutableStateOf<ReplayStoryPage?>(null) }
    var history by remember { mutableStateOf(false) }
    val (replay, setPeriod) = rememberReplayState(true, true)
    val scope = rememberCoroutineScope()
    val account by viewModel.account.collectAsState()
    val play: (com.music.bitchord.data.model.Song) -> Unit = { song ->
        scope.launch { mediaController?.playSongs(listOf(song), 0) }
    }
    val close = {
        when {
            story != null -> story = null
            history -> history = false
            else -> TvExtras.replay = false
        }
    }
    TvWindow(close) {
        BackHandler(onBack = close)
        val summary = replay.summary?.takeUnless { it.isEmpty }?.takeIf { it.period == replay.period }
        val start = story
        val padding = PaddingValues(start = 160.dp, end = 160.dp, top = 24.dp, bottom = 40.dp)
        if (start != null && summary != null) {
            WrappedStories(
                summary = summary,
                start = start,
                onClose = { story = null },
                onShare = { _, _ -> },
                holder = account?.name.orEmpty(),
                onSoundtrack = { song ->
                    scope.launch {
                        val c = mediaController ?: return@launch
                        if (song == null) { c.pause(); return@launch }
                        if (c.currentMediaItem?.mediaId != song.videoId) {
                            c.playSongs(listOf(song), 0)
                            c.seekTo(45_000L)
                        }
                        c.play()
                    }
                },
            )
        } else if (history) {
            val state by viewModel.history.collectAsState()
            LaunchedEffect(Unit) { viewModel.loadHistory() }
            HistoryScreen(
                state = state,
                listState = rememberLazyListState(),
                onSongClick = { songs, i -> scope.launch { mediaController?.playSongs(songs, i) } },
                onSongLongPress = {},
                onSongSwipe = {},
                onRetry = viewModel::loadHistory,
                contentPadding = padding,
            )
        } else {
            MiniReplayScreen(
                contentPadding = padding,
                listState = rememberLazyListState(),
                onPlaySong = play,
                onOpenHistory = { history = true },
                onPlayStory = { period ->
                    setPeriod(period)
                    story = ReplayStoryPage.INTRO
                },
            )
        }
    }
}
