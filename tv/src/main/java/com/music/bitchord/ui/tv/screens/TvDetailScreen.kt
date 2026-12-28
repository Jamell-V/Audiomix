package com.music.bitchord.ui.tv.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.media3.session.MediaController
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.playback.PlayerState
import com.music.bitchord.playback.playSongs
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.tv.components.TvActivityIndicator
import com.music.bitchord.ui.tv.components.TvButton
import com.music.bitchord.ui.tv.dialogs.TvSongMenu
import kotlinx.coroutines.launch

@Composable
fun TvDetailScreen(
    browseId: String,
    initialTitle: String,
    initialSubtitle: String,
    initialThumbnailUrl: String?,
    type: BrowseType,
    viewModel: MainViewModel,
    mediaController: MediaController?,
    playerState: PlayerState,
    onNavigateToDetail: (browseId: String, title: String, subtitle: String, thumbnailUrl: String?, type: BrowseType) -> Unit,
    onNavigateToNowPlaying: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val detailStack by viewModel.detailStack.collectAsState()
    val page = detailStack.lastOrNull { it.browseId == browseId }
    val scope = rememberCoroutineScope()
    var menuSong by remember { mutableStateOf<Song?>(null) }

    val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    val reopen = { viewModel.openDetail(browseId, initialTitle, initialSubtitle, initialThumbnailUrl, type) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        reopen()
    }

    LaunchedEffect(browseId) { if (page == null) reopen() }

    val play: (List<Song>, Int) -> Unit = { songs, index ->
        scope.launch { mediaController?.playSongs(songs, index) }
        onNavigateToNowPlaying()
    }
    val shuffle: (List<Song>) -> Unit = { songs -> if (songs.isNotEmpty()) play(songs.shuffled(), 0) }

    val openItem: (com.music.bitchord.data.model.ShelfItem) -> Unit = { item ->
        openShelfItem(item, { song -> play(listOf(song), 0) }, onNavigateToDetail)
    }
    val signedIn by viewModel.signedIn.collectAsState()
    if (page == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TvActivityIndicator() }
    } else if (page.type == BrowseType.ARTIST) {
        TvPhoneArtist(
            page = page,
            playing = playerState.song,
            isPlaying = playerState.isPlaying,
            onPlay = play,
            onShuffle = shuffle,
            onSongMenu = { menuSong = it },
            onOpenItem = openItem,
            onToggleSubscription = if (signedIn) { { viewModel.toggleSubscription(browseId) } } else null,
            modifier = modifier,
        )
    } else {
        val songsState = page.songs
        if (songsState is UiState.Error && songsState.message.contains("permission", ignoreCase = true)) {
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                TvButton(text = "Allow Access to Music", onClick = { permissionLauncher.launch(permissions) })
            }
        } else {
            TvPhoneRelease(
                page = page,
                playing = playerState.song,
                isPlaying = playerState.isPlaying,
                numbered = page.type == BrowseType.ALBUM,
                onPlay = play,
                onShuffle = shuffle,
                onSongMenu = { menuSong = it },
                onOpenItem = openItem,
                onToggleLibrary = if (signedIn) { { viewModel.toggleLibrary(browseId) } } else null,
                onRetry = reopen,
                modifier = modifier,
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

