package com.music.bitchord.ui.screens

import com.music.bitchord.ui.appear
import com.music.bitchord.ui.glassPane
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.ui.graphics.vector.ImageVector
import com.music.bitchord.ui.home.Loved
import com.music.bitchord.ui.podcasts.PodcastNav
import com.music.bitchord.ui.podcasts.PodcastPage
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.LikedMusicArt
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.isLikedMusicId
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Audiomix: Your Library laid out as Spotify's: the title with a + to make a playlist,
 * chips for Playlists, Podcasts, Albums and Artists, a "Recents" row with the list/grid
 * switch, then everything as one list, Liked Songs first, artists in circles.
 */
object SpotifyLibraryState {
    /** -1 everything, else the chip: 0 Playlists, 1 Podcasts, 2 Albums, 3 Artists. */
    val chip = MutableStateFlow(-1)
    val grid = MutableStateFlow(false)
    val chips = listOf("Playlists", "Podcasts", "Albums", "Artists")
}

private fun kindOf(shelf: HomeShelf): Int {
    val t = shelf.title.lowercase()
    return when {
        "podcast" in t || "episode" in t -> 1
        "album" in t || "single" in t || "ep" == t -> 2
        "artist" in t || "subscription" in t -> 3
        else -> 0
    }
}

private fun isArtist(item: ShelfItem) = item.browseId?.startsWith("UC") == true

/** One row of the library: the item, what kind it is, and its line under the name. */
private class LibraryEntry(val item: ShelfItem, val kind: Int, val line: String, val icon: ImageVector? = null, val open: (() -> Unit)? = null)

private const val TOP_ARTISTS = 5
/** A folder on this phone: no chip of its own. */
private const val FOLDER = -2

internal fun LazyListScope.spotifyLibrary(
    shelves: List<HomeShelf>,
    likedCount: Int,
    links: List<LibraryLink>,
    deviceItems: List<ShelfItem>,
    replay: @Composable () -> Unit,
    topArtists: List<String>,
    chip: Int,
    grid: Boolean,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    onNewPlaylist: () -> Unit,
) {
    item(key = "sp-lib-head") { LibraryHeader(onNewPlaylist) }
    item(key = "sp-lib-chips") { LibraryChips() }
    item(key = "sp-lib-replay") { replay() }
    item(key = "sp-lib-sort") { LibrarySortRow() }
    val kinds = listOf("Playlist", "Podcast", "Album", "Artist")
    val liked = LibraryEntry(
        ShelfItem(title = "Liked Songs", subtitle = "", thumbnailUrl = null, videoId = null, browseId = "VLLM"),
        0, "Playlist" + if (likedCount > 0) " \u2022 $likedCount songs" else "",
    )
    val shows = Loved.shows.filter { it.genre != "Audiobook" }
    val episodes = Loved.episodes
    val bookShows = Loved.shows.filter { it.genre == "Audiobook" }
    val books = Loved.books
    val podcasts = LibraryEntry(
        ShelfItem(title = "Liked Podcasts", subtitle = "", thumbnailUrl = shows.firstOrNull()?.art ?: episodes.firstOrNull()?.thumbnailUrl, videoId = null, browseId = "audiomix:podcasts"),
        1, counted(shows.size, "show") + " \u2022 " + counted(episodes.size, "episode"),
        Icons.Rounded.Podcasts,
    ) { PodcastNav.open(PodcastPage.LikedPodcasts) }
    val audiobooks = LibraryEntry(
        ShelfItem(title = "Liked Audiobooks", subtitle = "", thumbnailUrl = books.firstOrNull()?.thumbnailUrl ?: bookShows.firstOrNull()?.art, videoId = null, browseId = "audiomix:audiobooks"),
        0, "Playlist \u2022 " + counted(books.size + bookShows.size, "audiobook"),
        com.music.bitchord.ui.icons.PrismGlyphs.Headphones,
    ) { PodcastNav.open(PodcastPage.LikedBooks) }
    val radios = LibraryEntry(
        ShelfItem(title = "Liked Radio Stations", subtitle = "", thumbnailUrl = com.music.bitchord.ui.LiveRadio.likedArt, videoId = null, browseId = "audiomix:radio"),
        0, "Radio \u2022 " + counted(com.music.bitchord.ui.LiveRadio.likedCount, "station"),
        Icons.Rounded.Radio,
    ) { com.music.bitchord.ui.LiveRadio.openLiked?.invoke() }
    val saved = shelves.flatMap { s ->
        val k = kindOf(s)
        s.items.filterNot { isLikedMusicId(it.browseId) }.map { item ->
            val kind = if (isArtist(item)) 3 else k
            LibraryEntry(item, kind, listOfNotNull(kinds[kind], item.subtitle.takeIf { it.isNotBlank() && !it.equals(kinds[kind], true) }).joinToString(" \u2022 "))
        }
    }.distinctBy { it.item.browseId ?: it.item.videoId ?: it.item.title }
    // Only the five artists listened to most, after everything else.
    val rank = topArtists.withIndex().associate { it.value.lowercase() to it.index }
    val (artists, others) = saved.partition { it.kind == 3 }
    // One row an artist: the one that counts your songs, never a second one counting subscribers.
    val oneEach = artists.groupBy { it.item.title.trim().lowercase() }.values.map { same ->
        val e = same.firstOrNull { "song" in it.item.subtitle.lowercase() } ?: same.first()
        if ("subscriber" in e.item.subtitle.lowercase()) LibraryEntry(e.item, 3, "Artist") else e
    }
    // Local music then Downloads, straight under Liked Audiobooks.
    val (marked, folders) = links.partition { it.logo != null }
    val folderEntries = folders
        // On this phone holds these two and nothing else.
        .filter { it.item.browseId == "local:all" || it.item.browseId == "local:downloads" }
        .sortedBy { when (it.item.browseId) { "local:all" -> 0; "local:downloads" -> 1; else -> 2 } }
        .map { link -> LibraryEntry(link.item, FOLDER, link.item.subtitle.ifBlank { "Folder" }, link.icon) { onItemClick(link.item) } }
    val mine = listOf(liked, podcasts, radios, audiobooks)
    val own = deviceItems.map { LibraryEntry(it, 0, listOfNotNull("Playlist", it.subtitle.takeIf { s -> s.isNotBlank() }).joinToString(" \u2022 ")) }
    val topTen = oneEach.sortedBy { rank[it.item.title.lowercase()] ?: Int.MAX_VALUE }.take(TOP_ARTISTS)
    val more = marked.map { link -> LibraryEntry(link.item, FOLDER, link.item.subtitle.ifBlank { "Folder" }, link.icon) { onItemClick(link.item) } }
    // Sorted into kinds, each kind on one soft card of its own.
    val groups = listOf(
        "Your likes" to mine,
        "On this phone" to folderEntries,
        "Playlists" to own + others.filter { it.kind == 0 },
        "Podcasts" to others.filter { it.kind == 1 },
        "Top artists" to topTen,
        "More" to if (chip < 0) more else emptyList(),
    ).map { (name, list) -> name to if (chip < 0) list else list.filter { it.kind == chip } }
        .filter { it.second.isNotEmpty() }
    // One lazy row each, so only what is on screen is drawn; the rows of a kind join into its card.
    groups.forEach { (name, list) ->
        if (grid) {
            val rows = list.chunked(3)
            items(rows.size, key = { "sp-lib-$name-grid-$it" }) { i ->
                CardPiece(name, first = i == 0, last = i == rows.lastIndex) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        rows[i].forEach { e -> GridEntry(e, Modifier.weight(1f), onItemClick, onItemLongPress) }
                        repeat(3 - rows[i].size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        } else {
            items(list.size, key = { "sp-lib-$name-$it" }) { i ->
                CardPiece(name, first = i == 0, last = i == list.lastIndex) { ListEntry(list[i], onItemClick, onItemLongPress) }
            }
        }
    }
    if (groups.isEmpty()) {
        item {
            Text(
                "Nothing here yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
                modifier = Modifier.padding(PAGE_GUTTER),
            )
        }
    }
    item { Spacer(Modifier.height(16.dp)) }
}

private fun counted(n: Int, word: String) = "$n $word" + if (n == 1) "" else "s"

/**
 * One row on a mild card of its own, a hair apart from the next, as the Replay lists its artists:
 * large round corners at the two ends of a kind, small ones in between. The kind's name sits above.
 */
@Composable
private fun CardPiece(name: String, first: Boolean, last: Boolean, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val top = if (first) 28.dp else 6.dp
    val foot = if (last) 28.dp else 6.dp
    val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = foot, bottomEnd = foot)
    Column(Modifier.appear().fillMaxWidth().padding(bottom = if (last) 8.dp else 0.dp)) {
        if (first) {
            Text(
                name, color = colors.onBackground, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 10.dp, bottom = 8.dp),
            )
        }
        Box(
            Modifier.padding(horizontal = PAGE_GUTTER, vertical = 1.5.dp).fillMaxWidth()
                .clip(shape).background(colors.surfaceContainer).glassPane(shape)
                .padding(vertical = 3.dp),
        ) { content() }
    }
}

@Composable
private fun LibraryHeader(onNewPlaylist: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground
    Row(Modifier.fillMaxWidth().padding(start = PAGE_GUTTER, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Library", color = ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Icon(com.music.bitchord.ui.components.ThickIcons.Add, "New playlist", tint = ink, modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onNewPlaylist).padding(10.dp))
    }
}

@Composable
private fun LibraryChips() {
    val chip by SpotifyLibraryState.chip.collectAsState()
    val ink = MaterialTheme.colorScheme.onBackground
    // All of them on one row, each whole. Albums have no chip of their own.
    val shown = listOf(0, 1, 3)
    com.music.bitchord.ui.components.FitRow(
        shown.map { SpotifyLibraryState.chips[it] },
        androidx.compose.ui.text.TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
        modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 4.dp, bottom = 10.dp),
        padding = 14.dp,
        fill = true,
    ) { i, size, style ->
        val kind = shown[i]
        val on = chip == kind
        Text(
            SpotifyLibraryState.chips[kind],
            color = if (on) MaterialTheme.colorScheme.background else ink, style = style,
            maxLines = 1, softWrap = false, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = size.clip(RoundedCornerShape(50))
                .background(if (on) ink else ink.copy(alpha = 0.07f))
                .glassPane(RoundedCornerShape(50))
                .clickable { SpotifyLibraryState.chip.value = if (on) -1 else kind }
                .padding(vertical = 8.dp),
        )
    }
}

@Composable
private fun LibrarySortRow() {
    val ink = MaterialTheme.colorScheme.onBackground
    val grid by SpotifyLibraryState.grid.collectAsState()
    Row(Modifier.fillMaxWidth().padding(start = PAGE_GUTTER, end = 8.dp, top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(com.music.bitchord.ui.icons.PrismGlyphs.Sort, null, tint = ink, modifier = Modifier.size(16.dp))
        Text("Recents", color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp).weight(1f))
        Icon(
            if (grid) Icons.Rounded.ViewList else Icons.Rounded.GridView, if (grid) "List" else "Grid", tint = ink,
            modifier = Modifier.size(40.dp).clip(CircleShape).clickable { SpotifyLibraryState.grid.value = !grid }.padding(11.dp),
        )
    }
}

@Composable
private fun EntryArt(e: LibraryEntry, modifier: Modifier) {
    val item = e.item
    val ink = MaterialTheme.colorScheme.onBackground
    val shape = if (e.kind == 3) CircleShape else RoundedCornerShape(18.dp)
    Box(modifier.clip(shape).background(ink.copy(alpha = 0.08f)).glassPane(shape)) {
        if (e.icon != null && item.thumbnailUrl == null) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                Icon(e.icon, null, tint = ink.copy(alpha = 0.55f), modifier = Modifier.fillMaxWidth(0.45f).aspectRatio(1f))
            }
        } else if (isLikedMusicId(item.browseId)) LikedMusicArt(Modifier.fillMaxWidth().aspectRatio(1f))
        else AsyncImage(item.thumbnailUrl.artworkAt(226), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListEntry(e: LibraryEntry, onClick: (ShelfItem) -> Unit, onLongPress: (ShelfItem) -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = { e.open?.invoke() ?: onClick(e.item) }, onLongClick = { if (e.open == null) onLongPress(e.item) })
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EntryArt(e, Modifier.size(60.dp))
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(e.item.title, color = ink, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(e.line, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridEntry(e: LibraryEntry, modifier: Modifier, onClick: (ShelfItem) -> Unit, onLongPress: (ShelfItem) -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground
    Column(modifier.combinedClickable(onClick = { e.open?.invoke() ?: onClick(e.item) }, onLongClick = { if (e.open == null) onLongPress(e.item) })) {
        EntryArt(e, Modifier.fillMaxWidth())
        Text(e.item.title, color = ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(e.line, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
