package com.music.bitchord.beta

import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import coil3.request.ImageRequest
import coil3.SingletonImageLoader
import androidx.compose.material3.CircularProgressIndicator
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.download.Downloads
import com.music.bitchord.ui.LiveRadio
import com.music.bitchord.ui.artCorner
import com.music.bitchord.ui.prismPage
import com.music.bitchord.ui.podcasts.PodcastNav

/** The song heard on a station, on a page of its own with songs like it underneath. */
object RadioSong {
    /** What the station called the song, while its page is up. */
    var heard by mutableStateOf<String?>(null)

    /** Set by the app, which owns the hearts. */
    var liked by mutableStateOf<(Song) -> Boolean>({ false })
    var like: (Song) -> Unit = {}

    /** What was found for one heard name. [song] is null when nothing was. */
    class Found(val song: Song?, val sure: Boolean, val related: List<Song>)

    val ready = mutableStateMapOf<String, Found>()
    private val order = ArrayDeque<String>()
    private val busy = HashSet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Finds the song, the songs like it and their covers, ahead of the page being opened. */
    fun prepare(context: Context, heard: String) {
        val have = ready[heard]
        if (have?.song != null && have.related.isNotEmpty() || !busy.add(heard)) return
        scope.launch {
            try {
                val found = have?.song?.let { listOf(it) } ?: YtMusicRepository.search(heard, SearchFilter.SONGS).getOrNull().orEmpty()
                    .filterIsInstance<SearchResult.Track>().map { it.song }
                val same = found.take(6).firstOrNull { LiveRadio.matches(heard, it.title, it.artist) }
                val song = same ?: found.firstOrNull()
                val sure = have?.sure ?: (same != null)
                keep(heard, Found(song, sure, emptyList()))
                if (song != null) {
                    warm(context, listOf(song))
                    val related = YtMusicRepository.radio(song.videoId).getOrNull().orEmpty().filter { it.videoId != song.videoId }.take(30)
                    keep(heard, Found(song, sure, related))
                    warm(context, related)
                }
            } finally {
                busy.remove(heard)
            }
        }
    }

    private fun keep(heard: String, found: Found) {
        if (heard !in ready) order.addLast(heard)
        ready[heard] = found
        while (order.size > 30) ready.remove(order.removeFirst())
    }

    private fun warm(context: Context, songs: List<Song>) {
        val loader = SingletonImageLoader.get(context)
        songs.forEach { one -> one.thumbnailUrl?.let { loader.enqueue(ImageRequest.Builder(context).data(it).build()) } }
    }
}

@Composable
internal fun RadioSongPage() {
    val heard = RadioSong.heard ?: return
    val context = LocalContext.current.applicationContext
    LaunchedEffect(heard) { RadioSong.prepare(context, heard) }
    val found = RadioSong.ready[heard]
    val song = found?.song
    val sure = found?.sure != false
    val looking = found == null
    val related = found?.related.orEmpty()
    val saved by Downloads.saved.collectAsState()
    fun close() { RadioSong.heard = null }
    fun play(songs: List<Song>, index: Int) {
        PodcastNav.start(songs, index)
        close()
        BetaNav.radio = false
    }
    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val cs = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxSize(), color = cs.background) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize().prismPage(cs.background).statusBarsPadding().navigationBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(::close, Modifier.align(Alignment.Start).padding(top = 8.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = cs.onBackground)
                        }
                        val on = song
                        if (on == null) {
                            if (looking) CircularProgressIndicator(Modifier.padding(top = 32.dp), color = cs.primary)
                            Text(
                                if (looking) "Looking for $heard" else "Couldn't find $heard",
                                Modifier.padding(24.dp), color = cs.onBackground, fontSize = 16.sp, textAlign = TextAlign.Center,
                            )
                        } else {
                            AsyncImage(
                                on.thumbnailUrl, null, contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth(0.66f).aspectRatio(1f).clip(artCorner(16)).background(cs.surfaceVariant),
                            )
                            if (!sure) Text("Closest match for $heard", Modifier.padding(top = 10.dp), color = cs.onSurfaceVariant, fontSize = 12.sp, textAlign = TextAlign.Center)
                            Text(on.title, Modifier.padding(top = 14.dp), color = cs.onBackground, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                            Text(on.artist, color = cs.onSurfaceVariant, fontSize = 14.sp, textAlign = TextAlign.Center)
                            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Button({ play(listOf(on) + related, 0) }) {
                                    Icon(Icons.Rounded.PlayArrow, null)
                                    Text("Play", maxLines = 1)
                                }
                                val loved = RadioSong.liked(on)
                                FilledTonalButton({ RadioSong.like(on) }, contentPadding = PaddingValues(horizontal = 14.dp)) {
                                    Icon(if (loved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null, Modifier.size(18.dp))
                                    Text(if (loved) " Liked" else " Like", maxLines = 1)
                                }
                                val down = saved.containsKey(on.videoId)
                                FilledTonalButton(
                                    {
                                        Downloads.enqueue(context, on)
                                        Toast.makeText(context, "Downloading ${on.title}", Toast.LENGTH_SHORT).show()
                                    },
                                    enabled = !down, contentPadding = PaddingValues(horizontal = 14.dp),
                                ) {
                                    Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                                    Text(if (down) " Saved" else " Download", maxLines = 1)
                                }
                            }
                        }
                        if (related.isNotEmpty()) Text(
                            "Related songs", Modifier.fillMaxWidth().padding(top = 22.dp), color = cs.onBackground,
                            fontSize = 20.sp, fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
                items(related.size) { i ->
                    val one = related[i]
                    Column(Modifier.clickable { play(related, i) }) {
                        AsyncImage(
                            one.thumbnailUrl, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(artCorner(8)).background(cs.surfaceVariant),
                        )
                        Text(one.title, Modifier.padding(top = 6.dp), color = cs.onBackground, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(one.artist, color = cs.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
