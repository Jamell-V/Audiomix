package com.music.bitchord.ui.tv.player

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.components.SongRow
import com.music.bitchord.ui.icons.PrismGlyphs
import com.music.bitchord.ui.player.SyncedLyricsPanel
import com.music.bitchord.ui.tv.components.TvArtwork
import com.music.bitchord.ui.tv.theme.TvDarkGlass
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.music.bitchord.data.lyrics.LyricLine

internal enum class TvPanel { Lyrics, Queue }

@Composable
internal fun TvPlayerLayout(
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean,
    position: PlaybackPosition,
    durationMs: Long,
    scrubTarget: Long?,
    queue: List<Song>,
    queueIndex: Int,
    panel: TvPanel?,
    isLiked: Boolean,
    shuffle: Boolean,
    repeatMode: Int,
    autoplay: Boolean,
    lyrics: List<LyricLine>,
    lyricsLoading: Boolean,
    scrubberFocus: FocusRequester,
    playFocus: FocusRequester,
    onScrub: (Long) -> Unit,
    onSelectOnScrubber: () -> Unit,
    onSeek: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onToggleLike: () -> Unit,
    onPanel: (TvPanel) -> Unit,
    onJump: (Int) -> Unit,
    onMore: () -> Unit,
) {
    val showStats by AppSettings.showNerdStats.collectAsState()
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 32.dp)) {
        val cover = minOf(340.dp, maxHeight * 0.82f, maxWidth * 0.38f)
        val small = minOf(200.dp, maxHeight * 0.38f)
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (panel == null) {
                Cover(song, cover)
                Spacer(Modifier.width(52.dp))
            }
            // Always this same column, so the remote keeps its place when a panel opens.
            Column(if (panel == null) Modifier.weight(1f) else Modifier.width(340.dp)) {
                if (panel != null) {
                    Cover(song, small)
                    Spacer(Modifier.height(16.dp))
                }
                Text(
                    song.title, color = Color.White, fontWeight = FontWeight.Bold,
                    fontSize = if (panel == null) 30.sp else 20.sp, lineHeight = if (panel == null) 36.sp else 24.sp,
                    maxLines = if (panel == null) 2 else 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(song.artist, song.albumName.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
                    color = TvDarkGlass.TextSecondary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
                TvQualityLine(showStats = showStats, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(14.dp))
                TvScrubber(
                    position = position, durationMs = durationMs, isPlaying = isPlaying, isLoading = isLoading,
                    scrubTarget = scrubTarget, focusRequester = scrubberFocus, onScrub = onScrub,
                    onSelect = onSelectOnScrubber, onDown = { runCatching { playFocus.requestFocus() } },
                )
                val gap = if (panel == null) 14.dp else 8.dp
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                    TvTransportButton(PrismGlyphs.Shuffle, "Shuffle", onToggleShuffle, active = shuffle, size = 40.dp)
                    TvTransportButton(PrismGlyphs.Previous, "Previous", onPrevious, size = 44.dp)
                    Box(Modifier.focusRequester(playFocus)) {
                        TvTransportButton(if (isPlaying) PrismGlyphs.Pause else PrismGlyphs.Play, "Play or pause", onTogglePlay, active = true, size = 58.dp)
                    }
                    TvTransportButton(PrismGlyphs.Next, "Next", onNext, size = 44.dp)
                    TvTransportButton(
                        if (repeatMode == Player.REPEAT_MODE_ONE) null else PrismGlyphs.Repeat, "Repeat", onCycleRepeat,
                        active = repeatMode != Player.REPEAT_MODE_OFF, size = 40.dp, badge = "1",
                    )
                }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    TvTransportButton(if (isLiked) PrismGlyphs.HeartFilled else PrismGlyphs.Heart, "Favourite", onToggleLike, size = 40.dp)
                    TvTransportButton(PrismGlyphs.Lyrics, "Lyrics", { onPanel(TvPanel.Lyrics) }, active = panel == TvPanel.Lyrics, size = 40.dp)
                    TvTransportButton(PrismGlyphs.Queue, "Queue", { onPanel(TvPanel.Queue) }, active = panel == TvPanel.Queue, size = 40.dp)
                    TvTransportButton(PrismGlyphs.MoreVertical, "More", onMore, size = 40.dp)
                }
                queue.getOrNull(queueIndex + 1)?.takeIf { panel == null }?.let {
                    Text(
                        "Up next: ${it.title} · ${it.artist}", color = TvDarkGlass.TextSecondary, fontSize = 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 18.dp),
                    )
                }
            }
            if (panel != null) {
                Spacer(Modifier.width(36.dp))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when (panel) {
                        TvPanel.Lyrics -> {
                            // The phone's panel; only its type is shrunk for the television.
                            val density = LocalDensity.current
                            val smaller = remember(density) { Density(density.density, density.fontScale * 0.8f) }
                            CompositionLocalProvider(LocalDensity provides smaller) {
                                SyncedLyricsPanel(
                                    lines = lyrics, trackKey = song.videoId, position = position, looking = lyricsLoading,
                                    isPlaying = isPlaying, onSeekToLine = onSeek, centerFocus = true,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        TvPanel.Queue -> CompositionLocalProvider(LocalIndication provides com.music.bitchord.beta.TvRingOnDark) {
                            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                                item {
                                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("Up next", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        TvTransportButton(PrismGlyphs.Autoplay, "Autoplay", onToggleAutoplay, active = autoplay, size = 38.dp)
                                    }
                                }
                                val upcoming = queue.drop(queueIndex + 1)
                                itemsIndexed(upcoming, key = { i, s -> "$i-${s.videoId}" }) { index, next ->
                                    SongRow(
                                        song = next,
                                        onClick = { onJump(queueIndex + 1 + index) },
                                        subtitleColor = TvDarkGlass.TextSecondary,
                                    )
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
private fun Cover(song: Song, size: androidx.compose.ui.unit.Dp) {
    TvArtwork(url = song.thumbnailUrl, px = 720, shape = RoundedCornerShape(10.dp), modifier = Modifier.size(size))
}
