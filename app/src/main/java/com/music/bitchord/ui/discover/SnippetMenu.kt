package com.music.bitchord.ui.discover

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.beta.NewsSaved
import com.music.bitchord.beta.Radio
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.home.Loved
import com.music.bitchord.ui.icons.PrismGlyphs
import kotlinx.coroutines.launch

/** What the app does for a song picked from a snippet's menu. */
class SnippetActions(
    val playNext: (Song) -> Unit,
    val startRadio: (Song) -> Unit,
    val addToPlaylist: (Song) -> Unit,
    val download: (Song) -> Unit,
    val openAlbum: (Song, String) -> Unit,
)

private enum class Kind { SONG, EPISODE, BOOK, RADIO, NEWS }

private fun kindOf(song: Song): Kind = when {
    song.videoId.startsWith("news:") -> Kind.NEWS
    else -> when (DiscoverEntry.extras[song.videoId]?.label) {
        null -> Kind.SONG
        "Play the book" -> Kind.BOOK
        "Listen live" -> Kind.RADIO
        else -> Kind.EPISODE
    }
}

private fun send(context: Context, subject: String, text: String) {
    context.startActivity(
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            },
            subject,
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

/**
 * The slide-up behind a snippet's three dots. What it offers follows what the card is:
 * a song, a podcast episode, a book, a radio station or a news story.
 */
@Composable
internal fun SnippetMenu(
    song: Song,
    liked: Boolean,
    actions: SnippetActions,
    onLike: () -> Unit,
    onQueue: () -> Unit,
    onPlayFull: () -> Unit,
    onOpenArtist: (String?, String) -> Unit,
    onLeave: () -> Unit,
    onShow: () -> Unit,
    onSaid: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val kind = remember(song.videoId) { kindOf(song) }
    // A song found in a mix often doesn't know its artist or album page yet.
    var links by remember(song.videoId) { mutableStateOf<Song?>(null) }
    LaunchedEffect(song.videoId) {
        if (kind == Kind.SONG && (song.artistId == null || song.albumId == null)) {
            links = YtMusicRepository.trackLinks(song.videoId).getOrNull()
        }
    }
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
    var closing by remember { mutableStateOf(false) }
    fun close(then: () -> Unit = {}) {
        if (closing) return
        closing = true
        scope.launch {
            shown.animateTo(0f, tween(160))
            onDismiss()
            then()
        }
    }
    BackHandler { close() }
    var pulled by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableFloatStateOf(2000f) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tallest = maxHeight * 0.82f
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }.background(Color.Black.copy(alpha = 0.55f))
                .clickable(remember { MutableInteractionSource() }, null) { close() },
        )
        val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = tallest)
                .graphicsLayer {
                    height = size.height
                    translationY = (1f - shown.value) * size.height + pulled
                }
                .clip(shape).background(Color(0xFF1D1D21))
                .clickable(remember { MutableInteractionSource() }, null) {}
                .navigationBarsPadding().padding(bottom = 10.dp),
        ) {
            // The handle and the card's own line: pull them down to close.
            Column(
                Modifier.fillMaxWidth().pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = { if (pulled > height * 0.2f) close() else pulled = 0f },
                        onDragCancel = { pulled = 0f },
                    ) { _, by -> pulled = (pulled + by).coerceAtLeast(0f) }
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.padding(top = 10.dp).width(38.dp).height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)))
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(song.thumbnailUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp).clip(com.music.bitchord.ui.appCorner(8)).background(Color.White.copy(alpha = 0.08f)))
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(song.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(song.artist, color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                @Composable
                fun row(icon: ImageVector, label: String, tint: Color = Color.White, act: () -> Unit) {
                    Row(Modifier.fillMaxWidth().clickable { close(act) }.padding(horizontal = 24.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, tint = tint, modifier = Modifier.size(23.dp))
                        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 18.dp))
                    }
                }
                @Composable
                fun favourite(on: Boolean, add: String, remove: String, act: () -> Unit) {
                    row(if (on) PrismGlyphs.HeartFilled else PrismGlyphs.Heart, if (on) remove else add, if (on) Color(0xFF9D85FF) else Color.White, act)
                }
                val link = "https://music.youtube.com/watch?v=${song.videoId}"
                when (kind) {
                    Kind.SONG -> {
                        favourite(liked, "Add to Liked Songs", "Remove from Liked Songs", onLike)
                        row(PrismGlyphs.PlaylistAdd, "Add to playlist") { actions.addToPlaylist(song.copy(artistId = song.artistId ?: links?.artistId, albumId = song.albumId ?: links?.albumId)) }
                        row(PrismGlyphs.PlaylistPlay, "Play next") { actions.playNext(song); onSaid("Playing next.") }
                        row(PrismGlyphs.QueueMusic, "Add to queue", act = onQueue)
                        row(PrismGlyphs.Radio, "Start radio") { onLeave(); actions.startRadio(song) }
                        row(PrismGlyphs.Download, "Download") { actions.download(song); onSaid("Downloading.") }
                        val artist = song.artistId ?: song.artists.firstOrNull()?.browseId ?: links?.artistId
                        row(PrismGlyphs.Person, "Go to artist") { onOpenArtist(artist, song.artist) }
                        (song.albumId ?: links?.albumId)?.let { album ->
                            row(PrismGlyphs.Album, "Go to album") { onLeave(); actions.openAlbum(song.copy(albumName = song.albumName ?: links?.albumName), album) }
                        }
                        row(PrismGlyphs.Play, "Play full song", act = onPlayFull)
                        row(PrismGlyphs.Share, "Share") { send(context, song.title, "${song.title} · ${song.artist}\n$link") }
                    }
                    Kind.EPISODE, Kind.BOOK -> {
                        val book = kind == Kind.BOOK
                        favourite(if (book) Loved.has(song) else Loved.hasEpisode(song), "Add to favourites", "Remove from favourites") {
                            onSaid(if (if (book) Loved.has(song) else Loved.hasEpisode(song)) "Removed from favourites." else "Added to favourites.")
                            if (book) Loved.toggle(song) else Loved.toggleEpisode(song)
                        }
                        row(PrismGlyphs.Play, if (book) "Play the book" else "Play full episode", act = onPlayFull)
                        row(if (book) PrismGlyphs.Library else PrismGlyphs.Podcasts, if (book) "Go to book" else "Go to podcast") {
                            onShow()
                        }
                        row(PrismGlyphs.Share, "Share") { send(context, song.title, "${song.title} · ${song.artist}\n${song.videoId}") }
                    }
                    Kind.RADIO -> {
                        favourite(Radio.isFavourite(song.videoId), "Add to favourites", "Remove from favourites") {
                            onSaid(if (Radio.isFavourite(song.videoId)) "Removed from favourites." else "Added to favourites.")
                            Radio.favourite(context, song)
                        }
                        row(PrismGlyphs.Play, "Listen live", act = onPlayFull)
                        row(PrismGlyphs.Share, "Share") { send(context, song.title, "${song.title}\n${Radio.station(song.videoId)?.url ?: song.videoId.substringBefore('#')}") }
                    }
                    Kind.NEWS -> {
                        val address = song.videoId.removePrefix("news:")
                        remember { NewsSaved.load(context); true }
                        favourite(NewsSaved.has(address), "Add to favourites", "Remove from favourites") {
                            onSaid(if (NewsSaved.toggle(context, address)) "Saved. Find it in News under the clock button." else "Removed from favourites.")
                        }
                        row(PrismGlyphs.OpenInNew, "Read the story", act = onPlayFull)
                        row(PrismGlyphs.Share, "Share") { send(context, song.title, "${song.title}\n$address") }
                    }
                }
            }
        }
    }
}
