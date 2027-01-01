package com.music.bitchord.ui.screens

import com.music.bitchord.ui.appear
import com.music.bitchord.ui.glassOver
import com.music.bitchord.ui.glassPane

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Radio
import kotlinx.coroutines.launch
import com.music.bitchord.ui.podcasts.PodcastCategory
import com.music.bitchord.ui.podcasts.PodcastNav
import com.music.bitchord.ui.podcasts.PodcastPage
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.MoodGenre
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.model.youTubeThumbnailFallback
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.discover.DiscoverEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * Audiomix Explore, design 01 "Apple classic": Discover on top, then bold colour tiles for
 * every genre and every decade, each carrying a real, uncropped album cover from that
 * genre or decade. The covers are picked at random from what YouTube Music finds for the
 * category, so they change each time Explore is refreshed.
 */
internal class ExploreTile(val title: String, val query: String, val color: Long, val match: List<String>)

internal val ExploreGenres = listOf(
    ExploreTile("Country", "country", 0xFFC9762A, listOf("country")),
    ExploreTile("Hip-Hop", "hip hop", 0xFF2A2A33, listOf("hip-hop", "hip hop", "rap")),
    ExploreTile("R&B", "r&b", 0xFF6A2CB0, listOf("r&b")),
    ExploreTile("Soul", "soul", 0xFF8E2B2B, listOf("soul")),
    ExploreTile("Jazz", "jazz", 0xFF1D3557, listOf("jazz")),
    ExploreTile("Afrobeats", "afrobeats", 0xFF1F8A7E, listOf("afro", "african")),
    ExploreTile("Amapiano", "amapiano", 0xFF3F7D20, listOf("amapiano")),
    ExploreTile("Zambian", "zambian music", 0xFF198754, listOf("zambia")),
    ExploreTile("Gospel", "gospel", 0xFF8C6D1F, listOf("gospel", "christian")),
    ExploreTile("Reggae", "reggae", 0xFF2D6A4F, listOf("reggae")),
    ExploreTile("Dancehall", "dancehall", 0xFFD1495B, listOf("dancehall")),
    ExploreTile("Pop", "pop", 0xFFE4407A, listOf("pop")),
    ExploreTile("Rock", "rock", 0xFF3A3A3A, listOf("rock")),
    ExploreTile("Blues", "blues", 0xFF1E4D8C, listOf("blues")),
    ExploreTile("Classical", "classical music", 0xFF6B4E3D, listOf("classical")),
    ExploreTile("Electronic", "electronic dance", 0xFF3D2C8D, listOf("electronic", "dance")),
    ExploreTile("House", "house music", 0xFF0F6E8C, listOf("house")),
    ExploreTile("Latin", "latin", 0xFFD9482B, listOf("latin")),
    ExploreTile("K-Pop", "k-pop", 0xFFE05297, listOf("k-pop", "korean")),
    ExploreTile("Bongo Flava", "bongo flava", 0xFFB5501E, listOf("bongo")),
    ExploreTile("Kalindula", "kalindula", 0xFF7A5C14, listOf("kalindula")),
    ExploreTile("Rhumba", "congolese rumba", 0xFFA4243B, listOf("rumba", "rhumba")),
    ExploreTile("Gqom", "gqom", 0xFF22223B, listOf("gqom")),
    ExploreTile("Funk", "funk", 0xFFCC5A1E, listOf("funk")),
    ExploreTile("Disco", "disco", 0xFFB83280, listOf("disco")),
    ExploreTile("Metal", "metal", 0xFF2B2B2B, listOf("metal")),
    ExploreTile("Indie", "indie", 0xFF4F772D, listOf("indie", "alternative")),
    ExploreTile("Lo-fi", "lofi", 0xFF5E548E, listOf("lo-fi", "lofi")),
    ExploreTile("Folk", "folk", 0xFF8A6A3B, listOf("folk")),
    ExploreTile("Afro-soul", "afro soul", 0xFF7B3F61, listOf("afro soul")),
)

internal val ExploreDecades = listOf(
    ExploreTile("1950s", "1950s hits", 0xFF7D5A50, listOf("1950", "50s")),
    ExploreTile("1960s", "1960s hits", 0xFFD9603F, listOf("1960", "60s")),
    ExploreTile("1970s", "1970s hits", 0xFF9C5A1E, listOf("1970", "70s")),
    ExploreTile("1980s", "1980s hits", 0xFFE0006A, listOf("1980", "80s")),
    ExploreTile("1990s", "1990s hits", 0xFF2F6BD9, listOf("1990", "90s")),
    ExploreTile("2000s", "2000s hits", 0xFF0E9AA7, listOf("2000s")),
    ExploreTile("2010s", "2010s hits", 0xFF7B2CBF, listOf("2010")),
    ExploreTile("2020s", "2020s hits", 0xFF1B998B, listOf("2020")),
)

/**
 * The album cover each category shows, picked once a day and kept on the phone, so
 * Explore paints them at once and they change the next day rather than on every visit.
 * Kept in the app's cache folder (Android points java.io.tmpdir there).
 */
internal object ExploreCovers {
    private val found = ConcurrentHashMap<String, List<String>>()
    private val today = ConcurrentHashMap<String, String>()
    private val gate = Semaphore(4)
    private val file by lazy { java.io.File(System.getProperty("java.io.tmpdir") ?: ".", "audiomix_explore_covers.txt") }
    private fun day() = java.time.LocalDate.now().toString()
    @Volatile private var loadedDay: String? = null

    @Synchronized
    private fun loadToday() {
        val d = day()
        if (loadedDay == d) return
        today.clear()
        runCatching {
            val lines = file.readLines()
            if (lines.firstOrNull() == d) lines.drop(1).forEach { l ->
                val i = l.indexOf('\t')
                if (i > 0) today[l.substring(0, i)] = l.substring(i + 1)
            }
        }
        loadedDay = d
    }

    @Synchronized
    private fun save() {
        runCatching { file.writeText(day() + "\n" + today.entries.joinToString("\n") { "${it.key}\t${it.value}" }) }
    }

    /** Today's cover for [t] if it is already known, without asking anything. */
    fun cached(t: ExploreTile): String? { loadToday(); return today[t.query] }

    /** Today's cover for [t]: the kept one, or a new one picked at random from what YouTube Music finds. */
    suspend fun pick(t: ExploreTile): String? {
        cached(t)?.let { return it }
        val cover = of(t).randomOrNull() ?: return null
        today[t.query] = cover
        save()
        return cover
    }

    suspend fun of(t: ExploreTile): List<String> = found[t.query] ?: withContext(Dispatchers.IO) {
        if (t.query.startsWith("pod:")) {
            return@withContext com.music.bitchord.data.Podcasts.top(t.query.removePrefix("pod:").toInt().takeIf { it > 0 })
                .take(8).map { it.art }.also { if (it.isNotEmpty()) found[t.query] = it }
        }
        val published = when (t.query) {
            "podcast" -> com.music.bitchord.data.Podcasts.top(null).take(8).map { it.art }
            "audiobook" -> listOfNotNull(com.music.bitchord.data.OfficialArt.find("audiobook", "Pride and Prejudice", ""))
            "new music" -> com.music.bitchord.data.ListenBrainzCharts.topAlbums().mapNotNull { it.cover }.take(8)
            else -> emptyList()
        }
        if (published.isNotEmpty()) return@withContext published.also { found[t.query] = it }
        gate.withPermit {
            found[t.query] ?: run {
                val covers = com.music.bitchord.data.ContentFilter.results(YtMusicRepository.search("${t.query} albums", SearchFilter.ALBUMS).getOrNull().orEmpty())
                    .filterIsInstance<SearchResult.Browse>()
                    .mapNotNull { it.item.thumbnailUrl.artworkAt(544) }
                    .distinct()
                if (covers.isNotEmpty()) found[t.query] = covers
                covers
            }
        }
    }
}

/**
 * One picture for each Browse card, fetched once and kept as a file, so the cards are
 * full the moment they are seen and never wait on the network again.
 */
internal object TileArt {
    private val gate = Semaphore(3)
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val kept = androidx.compose.runtime.mutableStateMapOf<String, java.io.File>()
    private val folder by lazy { java.io.File(System.getProperty("java.io.tmpdir") ?: ".", "audiomix_tiles").apply { mkdirs() } }
    private fun file(t: ExploreTile) = java.io.File(folder, Integer.toHexString(t.query.hashCode()))

    fun of(t: ExploreTile): java.io.File? = kept[t.query] ?: file(t).takeIf { it.length() > 0 }

    /** Fetches every picture still missing, trying again for any that fail. */
    fun fill(tiles: List<ExploreTile>) {
        scope.launch {
            repeat(4) { round ->
                kotlinx.coroutines.coroutineScope {
                    tiles.filter { of(it) == null }.forEach { t -> launch { gate.withPermit { keep(t) } } }
                }
                if (tiles.all { of(it) != null }) return@launch
                kotlinx.coroutines.delay(15_000L * (round + 1))
            }
        }
    }

    suspend fun keep(t: ExploreTile) = withContext(Dispatchers.IO) {
        if (of(t) != null) return@withContext
        runCatching {
            val from = when (t.query) {
                "news" -> NewsEntry.picture?.invoke()
                "liveradio" -> RadioEntry.picture?.invoke()
                else -> ExploreCovers.pick(t) ?: YtMusicRepository.search(t.query, SearchFilter.SONGS).getOrNull().orEmpty()
                    .let { com.music.bitchord.data.ContentFilter.results(it) }
                    .filterIsInstance<SearchResult.Track>().firstNotNullOfOrNull { it.song.thumbnailUrl.artworkAt(544) }
            } ?: return@runCatching
            val connection = (if (from.startsWith("file:")) java.net.URI(from).toURL() else java.net.URL(from)).openConnection()
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) Audiomix")
            val to = file(t)
            val part = java.io.File(to.path + ".part")
            connection.getInputStream().use { input -> part.outputStream().use { input.copyTo(it) } }
            if (part.length() > 0 && part.renameTo(to)) kept[t.query] = to
        }
        Unit
    }
}

/** Adds Discover and the Browse sections to Explore's list. */
internal fun LazyListScope.appleExplore(
    categories: List<MoodGenre>,
    refreshTick: Int,
    onCategoryClick: (MoodGenre) -> Unit,
    onSearch: ((String) -> Unit)?,
    /** Whether News is to be shown. */
    news: Boolean,
) {
    item(key = "discover") { ExploreDiscover(refreshTick) }
    // Audiomix: Podcasts, Audiobooks and the rest of Browse; no genre or year tiles.
    val open: (ExploreTile) -> Unit = { openTile(it) }
    BrowseSections.forEach { (heading, all) ->
        val tiles = all.filter { news || it.query != "news" }
        item(key = "explore-title-$heading") { SectionTitle(heading) }
        items(tiles.chunked(2), key = { "ex-" + it.first().title }) { row -> TileRow(row, 2, refreshTick, open) }
    }
    item(key = "end") { Spacer(Modifier.height(24.dp)) }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 22.dp, bottom = 10.dp),
    )
}

@Composable
private fun TileRow(row: List<ExploreTile>, columns: Int, tick: Int, onClick: (ExploreTile) -> Unit) {
    Row(
        Modifier.appear().padding(horizontal = PAGE_GUTTER).padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        row.forEach { t -> GenreTile(t, columns, tick, Modifier.weight(1f)) { onClick(t) } }
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

/**
 * A bold colour tile: the name at the top, a whole album cover tilted in the corner. The
 * cover sits fully inside the tile with room to spare, so nothing of it is ever cut off.
 */
@Composable
private fun GenreTile(t: ExploreTile, columns: Int, tick: Int, modifier: Modifier, onClick: () -> Unit) {
    val picture = TileArt.of(t)
    LaunchedEffect(t.query) { TileArt.keep(t) }
    val color = Color(t.color)
    val small = columns >= 3
    Box(
        modifier
            .aspectRatio(if (small) 0.82f else 1.25f)
            .clip(com.music.bitchord.ui.appCorner(16))
            .background(Brush.linearGradient(listOf(glassTint(color), glassTint(lerpDark(color)))))
            .glassPane(com.music.bitchord.ui.appCorner(16))
            .clickable(onClick = onClick),
    ) {
        Text(
            t.title, color = Color.White, fontWeight = FontWeight.Bold,
            fontSize = if (small) 16.sp else 18.sp, lineHeight = 21.sp,
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
        )
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 12.dp)
                // Small enough to stay under a two-line name.
                .fillMaxWidth(if (small) 0.62f else 0.38f)
                .aspectRatio(1f)
                .rotate(8f)
                .shadow(10.dp, com.music.bitchord.ui.appCorner(8))
                .clip(com.music.bitchord.ui.appCorner(8))
                .background(Color.White.copy(alpha = 0.18f)).glassPane(com.music.bitchord.ui.appCorner(8)),
        ) {
            // Never an empty square, even before the very first picture has arrived.
            androidx.compose.material3.Icon(
                when {
                    t.query == "news" -> Icons.Rounded.Newspaper
                    t.query == "liveradio" || t.query == "radio" -> Icons.Rounded.Radio
                    t.query.startsWith("pod") -> Icons.Rounded.Mic
                    t.query.endsWith("audiobook") -> Icons.Rounded.MenuBook
                    else -> Icons.Rounded.MusicNote
                },
                null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.align(Alignment.Center).fillMaxSize(0.55f),
            )
            if (picture != null) {
                AsyncImage(picture, t.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        if (t.query == "liveradio") LiveMark(Modifier.align(Alignment.BottomStart).padding(12.dp))
    }
}

/** A red LIVE that blinks, on the Live Radio card. */
@Composable
private fun LiveMark(modifier: Modifier) {
    val blink by rememberInfiniteTransition(label = "live").animateFloat(
        1f, 0.25f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "blink",
    )
    Row(
        modifier.clip(CircleShape).background(Color(0xFFD32F2F)).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(7.dp).graphicsLayer { alpha = blink }.background(Color.White, CircleShape))
        Text("LIVE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.graphicsLayer { alpha = blink })
    }
}

/** A tile's colour, let through a little on glass while its white name stays easy to read. */
private fun glassTint(c: Color): Color = if (com.music.bitchord.ui.GlassLook.level == 0) c else c.copy(alpha = 0.74f)

private fun lerpDark(c: Color): Color = androidx.compose.ui.graphics.lerp(c, Color.Black, 0.25f)

/** The Discover card: a cover picture behind it that changes with each refresh. */
@Composable
private fun ExploreDiscover(tick: Int) {
    val preview by DiscoverEntry.covers.collectAsState()
    var genreCover by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(tick) {
        if (preview.isEmpty()) genreCover = ExploreCovers.of(ExploreGenres.random()).randomOrNull()
    }
    val picture = remember(preview, tick, genreCover) { preview.randomOrNull() ?: genreCover }
    Box(
        Modifier
            .appear()
            .padding(horizontal = PAGE_GUTTER)
            .fillMaxWidth()
            .height(176.dp)
            .clip(com.music.bitchord.ui.appCorner(24))
            .background(Color(0xFF15131C))
            .glassPane(com.music.bitchord.ui.appCorner(24))
            .clickable { DiscoverEntry.open.value = true },
    ) {
        if (picture != null) {
            AsyncImage(picture, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.72f)))))
        DiscoverText()
    }
}

@Composable
private fun BoxScope.DiscoverText() {
    Text(
        "NEW TO YOU", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp,
        modifier = Modifier.align(Alignment.TopStart).padding(18.dp),
    )
    Column(Modifier.align(Alignment.BottomStart).padding(18.dp).fillMaxWidth(0.68f)) {
        Text("Discover", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Swipe through songs you've never heard.", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp, lineHeight = 17.sp)
    }
}

/**
 * Audiomix: Spotify's Browse sections under the search box, each a colour tile with a cover;
 * a tap opens its ready-made page. Podcasts and Audiobooks come first; there are no genre or year tiles.
 */
/** Something a "Discover something new" card can stand for: its name, picture and snippets. */
class Snip(val title: String, val picture: String?, val open: () -> Unit)

/** The News tile, opened by the app. Without it there is no tile. */
object NewsEntry {
    var open: (() -> Unit)? = null
    var snips: (suspend () -> List<Snip>)? = null
    var picture: (suspend () -> String?)? = null
}

/** The Live Radio tile, opened by the app. */
object RadioEntry {
    var open: (() -> Unit)? = null
    var snips: (suspend () -> List<Snip>)? = null
    var picture: (suspend () -> String?)? = null
}

private fun browseTile(title: String, query: String, color: Long) = ExploreTile(title, query, color, emptyList())

private val BrowseSections = listOf(
    "Browse all" to listOf(
        browseTile("Music", "new music", 0xFFE13300),
        browseTile("Podcasts", "podcast", 0xFF006450),
        browseTile("Audiobooks", "audiobook", 0xFF1E3264),
        browseTile("News", "news", 0xFF7A3B52),
        browseTile("Live Radio", "liveradio", 0xFF2E5E57),
    ),
    "Podcasts" to listOf(
        browseTile("Podcast Charts", "pod:0", 0xFF1E3264),
        browseTile("Arts & Entertainment", "pod:1301", 0xFF8D67AB),
        browseTile("Business & Technology", "pod:1321", 0xFFE91429),
        browseTile("Comedy", "pod:1303", 0xFFE91429),
        browseTile("Educational", "pod:1304", 0xFFE1118C),
        browseTile("History", "pod:1487", 0xFF006450),
    ),
    "Audiobooks" to listOf(
        browseTile("Nonfiction", "nonfiction audiobook", 0xFF5F8100),
        browseTile("Biography & Memoir", "biography audiobook", 0xFF006450),
        browseTile("Business & Careers", "business audiobook", 0xFFE13300),
        browseTile("Comedy & Humor", "comedy audiobook", 0xFFE8105B),
        browseTile("Fiction & Literature", "fiction audiobook", 0xFF477D95),
        browseTile("History", "history audiobook", 0xFF777777),
    ),
    "More for you" to listOf(
        browseTile("Made For You", "daily mix", 0xFF8D67AB),
        browseTile("New Releases", "new releases", 0xFFD84000),
        browseTile("Fresh Finds", "fresh finds", 0xFFE8008C),
        browseTile("Upcoming Releases", "upcoming releases", 0xFF006450),
        browseTile("Charts", "top charts", 0xFF8D67AB),
        browseTile("Trending", "trending", 0xFFAF2896),
    ),
    "Moods & Activities" to listOf(
        browseTile("Mood", "mood", 0xFFE1118C),
        browseTile("Workout Music", "workout", 0xFF777777),
        browseTile("Chill", "chill", 0xFFBA6A3C),
        browseTile("Sleep", "sleep", 0xFF1E3264),
        browseTile("Party", "party", 0xFF8D67AB),
        browseTile("At Home", "at home", 0xFF477D95),
    ),
    "Explore" to listOf(
        browseTile("Discover", "discover weekly", 0xFF8D67AB),
        browseTile("Radio", "radio", 0xFFE1118C),
        browseTile("Surround Sound", "surround sound", 0xFFE91429),
        browseTile("Educational", "educational", 0xFF477D95),
        browseTile("Documentary", "documentary", 0xFF503750),
    ),
)

/** What each music tile's ready-made page is filled from, by the tile's own word. */
private val TileMixes = mapOf(
    "daily mix" to "mix:feel good favourites|all time favourite hits",
    "new releases" to "mix:new music this week|new releases songs",
    "fresh finds" to "mix:fresh finds new artists",
    "upcoming releases" to "mix:new music friday|just released songs",
    "trending" to "mix:trending songs|viral hits",
    "mood" to "mix:mood booster|happy songs",
    "workout" to "mix:workout songs",
    "chill" to "mix:chill songs",
    "sleep" to "mix:sleep songs calm",
    "party" to "mix:party hits",
    "at home" to "mix:relaxing at home|cooking at home songs",
    "discover weekly" to "mix:hidden gems songs|discover new music",
    "radio" to "mix:radio hits|top 40 hits",
    "surround sound" to "mix:8d audio songs",
    "educational" to "long:educational lecture explained",
    "documentary" to "long:full documentary",
)

/** Fills the tiles' pages ahead. */
internal fun preloadBrowse() {
    val cards = ExploreGenres.map { discoverTopic(it, true) } + DiscoverTalks.map { discoverTopic(it, false) }
    DiscoverEntry.topics.value = cards
    com.music.bitchord.ui.podcasts.Mixes.preload(TileMixes.values.toList() + cards.map { it.key })
    TileArt.fill(BrowseSections.flatMap { it.second })
    NewCards.keepReady()
}

/** Where a Discover card's snippets come from. */
private fun discoverTopic(t: ExploreTile, isGenre: Boolean): DiscoverEntry.Topic {
    val key = when {
        isGenre -> "tag:${t.query}"
        t.query.startsWith("pod:") -> "long:${t.title.lowercase().removeSuffix(" podcasts")} podcast full episode"
        t.query.endsWith(" audiobook") -> "long:${t.query.removeSuffix(" audiobook")} full audiobook"
        else -> TileMixes[t.query] ?: "mix:${t.query}"
    }
    return DiscoverEntry.Topic(t.title.lowercase(), key)
}

/** Every tile opens a page of its own; none of them searches. */
private fun openTile(t: ExploreTile) {
    if (t.query == "news") { NewsEntry.open?.invoke(); return }
    if (t.query == "liveradio") { RadioEntry.open?.invoke(); return }
    val page = when {
        t.query == "podcast" -> PodcastPage.Hub
        t.query == "new music" || t.query == "top charts" -> PodcastPage.Music
        t.query == "audiobook" -> PodcastPage.AllBooks
        t.query.endsWith(" audiobook") -> PodcastPage.Books(PodcastCategory(t.title, null, "${t.query.removeSuffix(" audiobook")} full audiobook", t.color))
        t.query.startsWith("pod:") -> {
            val genre = t.query.removePrefix("pod:").toInt().takeIf { it > 0 }
            PodcastPage.Category(PodcastCategory(t.title, genre, null, t.color))
        }
        else -> PodcastPage.Chart(t.title, TileMixes[t.query] ?: "mix:${t.query}")
    }
    PodcastNav.open(page)
}

internal fun LazyListScope.browseAll(news: Boolean, onPick: (String) -> Unit) {
    val open: (ExploreTile) -> Unit = { openTile(it) }
    item(key = "discover-new") { DiscoverSomethingNew() }
    BrowseSections.forEach { (heading, all) ->
        val tiles = all.filter { news || it.query != "news" }
        item(key = "browse-title-$heading") { SectionTitle(heading) }
        items(tiles.chunked(2), key = { "ba-" + it.first().title }) { row -> TileRow(row, 2, 0, open) }
    }
    item(key = "browse-all-end") { Spacer(Modifier.height(24.dp)) }
}

/** The podcast, audiobook and learning cards that sit among the genres. */
private val DiscoverTalks = listOf(
    browseTile("Comedy Podcasts", "pod:1303", 0xFFE91429),
    browseTile("Educational Podcasts", "pod:1304", 0xFFE1118C),
    browseTile("Educational", "educational", 0xFF477D95),
    browseTile("History Podcasts", "pod:1487", 0xFF006450),
    browseTile("Documentary", "documentary", 0xFF503750),
    browseTile("Science Podcasts", "pod:1533", 0xFF1E3264),
    browseTile("Biography", "biography audiobook", 0xFF006450),
    browseTile("Health Podcasts", "pod:1512", 0xFF5F8100),
    browseTile("Business Podcasts", "pod:1321", 0xFFBA6A3C),
    browseTile("Fiction Books", "fiction audiobook", 0xFF477D95),
    browseTile("News Podcasts", "pod:1489", 0xFF777777),
    browseTile("Sports Podcasts", "pod:1545", 0xFF198754),
    browseTile("True Crime", "pod:1488", 0xFF2A2A33),
    browseTile("Business Books", "business audiobook", 0xFFE13300),
    browseTile("Tech Podcasts", "pod:1318", 0xFF3D2C8D),
)

/** One "Discover something new" card as dealt this hour. */
private class NewCard(
    val tag: String, val color: Long, val whole: Boolean,
    val picture: suspend () -> String?, val open: () -> Unit,
) {
    /** Where else to look when [picture] brings nothing: a music card's own song list. */
    var mix: String? = null
}

/**
 * The large copy of a card's picture first, then the one that was handed in, for when
 * the large one isn't there. A tall card stretches a small thumbnail until it blurs.
 */
private fun largeFirst(url: String): List<String> {
    if (url.startsWith("file:")) return listOf(url)
    val large = when {
        "mzstatic.com" in url -> url.replace(Regex("/\\d+x\\d+bb"), "/1200x1200bb")
        "ichef.bbci.co.uk" in url -> url.replace(Regex("/(standard|news)/\\d+/"), "/$1/976/")
        else -> url.artworkAt(1080) ?: url
    }
    return listOfNotNull(large, youTubeThumbnailFallback(large), url).distinct()
}

/**
 * The "Discover something new" deck: music, podcasts, radio, audiobooks and news, three at a
 * time, dealt again every hour and on refresh, with pictures fetched before they are seen.
 */
private object NewCards {
    private const val PAGES = 5
    private val kept = androidx.compose.runtime.mutableStateMapOf<String, String>()
    private val folder by lazy { java.io.File(System.getProperty("java.io.tmpdir") ?: ".", "audiomix_cards_hd").apply { mkdirs() } }
    var deck by mutableStateOf<List<NewCard>>(emptyList())
        private set
    private var dealt = -1L
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main)
    private var job: kotlinx.coroutines.Job? = null

    private fun saved(tag: String) = java.io.File(folder, Integer.toHexString(tag.hashCode()))

    fun picture(card: NewCard): Any? = kept[card.tag]?.let { java.io.File(it) } ?: saved(card.tag).takeIf { it.length() > 0 }

    /** Brings [from] onto the phone as this card's picture; false if it would not come. */
    private suspend fun save(tag: String, from: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (if (from.startsWith("file:")) java.net.URI(from).toURL() else java.net.URL(from)).openConnection()
            connection.connectTimeout = 8_000
            connection.readTimeout = 12_000
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) Audiomix")
            val part = java.io.File(saved(tag).path + ".part")
            connection.getInputStream().use { input -> part.outputStream().use { input.copyTo(it) } }
            // A new name each time, so the picture on screen is seen to have changed.
            val to = java.io.File(folder, saved(tag).name + "-" + System.currentTimeMillis())
            if (part.length() == 0L || !part.renameTo(to)) return@runCatching false
            folder.listFiles()?.filter { it.name.startsWith(saved(tag).name) && it != to }?.forEach { it.delete() }
            to.copyTo(saved(tag), overwrite = true)
            withContext(Dispatchers.Main) { kept[tag] = to.path }
            true
        }.getOrDefault(false)
    }

    fun keepReady() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (true) {
                deal(com.music.bitchord.ui.discover.DiscoverEntry.refresh.value)
                kotlinx.coroutines.delay(60_000)
            }
        }
    }

    /** Deals a new deck when the hour or the refresh count has moved on. */
    suspend fun deal(refresh: Int) {
        val seed = System.currentTimeMillis() / 3_600_000 * 1000 + refresh
        if (seed == dealt && deck.isNotEmpty()) return
        dealt = seed
        val random = kotlin.random.Random(seed)
        val radio = runCatching { RadioEntry.snips?.invoke() }.getOrNull().orEmpty().shuffled(random)
        val news = runCatching { NewsEntry.snips?.invoke() }.getOrNull().orEmpty().shuffled(random)
        val music = ExploreGenres.shuffled(random).map { t ->
            val topic = discoverTopic(t, true)
            NewCard(t.title.lowercase(), t.color, false, { musicPicture(t, random) }) {
                com.music.bitchord.ui.discover.DiscoverEntry.openOn(topic.title, topic.key)
            }.also { it.mix = topic.key }
        }
        val pods = DiscoverTalks.filter { it.query.startsWith("pod:") }.shuffled(random).map { t ->
            val genre = t.query.removePrefix("pod:").toInt()
            val tag = t.title.lowercase()
            NewCard(tag, t.color, true, { com.music.bitchord.data.Podcasts.top(genre).take(20).map { it.art }.randomOrNull(random) }) {
                com.music.bitchord.ui.podcasts.openPodcastSnippets(tag, genre)
            }
        }
        val books = listOf("Classics", "Mystery & Thriller", "Sci-Fi & Fantasy", "Self-Help", "Biography & Memoir", "Kids & Family").shuffled(random).map { c ->
            val tag = c.lowercase() + " audiobooks"
            NewCard(tag, 0xFF1E3264, true, {
                com.music.bitchord.ui.podcasts.famousBooks(c).shuffled(random).take(3).firstNotNullOfOrNull {
                    com.music.bitchord.data.OfficialArt.find("audiobook", "${it.title} by ${it.author}", "")
                }
            }) { com.music.bitchord.ui.podcasts.openBookSnippets(tag, c) }
        }
        fun live(list: List<Snip>, tag: String, color: Long) = list.take(PAGES).mapIndexed { i, s ->
            val name = if (i == 0) tag else "$tag ${i + 1}"
            NewCard(name, color, true, { s.picture }, s.open)
        }
        val kinds = listOf(music, pods, live(radio, "live radio", 0xFF2E5E57), books, live(news, "news", 0xFF7A3B52)).filter { it.isNotEmpty() }
        val next = ArrayList<NewCard>()
        var i = 0
        while (next.size < PAGES * 3 && i < 12) {
            kinds.forEach { k -> k.getOrNull(i)?.let { if (next.size < PAGES * 3) next.add(it) } }
            i++
        }
        deck = next
        fetch(next)
    }

    private suspend fun musicPicture(t: ExploreTile, random: kotlin.random.Random): String? =
        ExploreCovers.of(t).randomOrNull(random)
            ?: com.music.bitchord.data.ContentFilter.results(YtMusicRepository.search("${t.query} songs", SearchFilter.SONGS).getOrNull().orEmpty())
                .filterIsInstance<SearchResult.Track>().mapNotNull { it.song.thumbnailUrl.artworkAt(544) }.randomOrNull(random)

    private fun fetch(cards: List<NewCard>) {
        scope.launch {
            val gate = Semaphore(3)
            kotlinx.coroutines.coroutineScope {
                cards.forEach { c ->
                    launch {
                        gate.withPermit {
                            // The last picture stays up until the new one is in, so a card is never bare.
                            var done = false
                            var tries = 0
                            while (!done && tries++ < 4) {
                                // The covers of the card's own songs load where a fresh search may not.
                                val own = c.mix?.let { key ->
                                    com.music.bitchord.ui.podcasts.topicSongs(key).shuffled().take(3).mapNotNull { it.thumbnailUrl }
                                }.orEmpty()
                                val found = own + listOfNotNull(runCatching { c.picture() }.getOrNull())
                                done = found.any { picture -> largeFirst(picture).any { save(c.tag, it) } }
                                if (!done) kotlinx.coroutines.delay(4_000)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Three tall cards across; a swipe brings the next three, so none is ever cut. */
@Composable
private fun DiscoverSomethingNew() {
    val refresh by com.music.bitchord.ui.discover.DiscoverEntry.refresh.collectAsState()
    LaunchedEffect(refresh) { NewCards.deal(refresh); NewCards.keepReady() }
    val news = com.music.bitchord.ui.Customize.showNews.collectAsState().value == 1
    val pages = NewCards.deck.filter { news || !it.tag.startsWith("news") }.chunked(3)
    val spare by com.music.bitchord.ui.discover.DiscoverEntry.covers.collectAsState()
    Column {
        SectionTitle("Discover something new")
        val state = androidx.compose.foundation.pager.rememberPagerState { pages.size }
        androidx.compose.foundation.pager.HorizontalPager(
            state = state, contentPadding = PaddingValues(horizontal = PAGE_GUTTER), pageSpacing = PAGE_GUTTER * 2,
        ) { p ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pages[p].forEachIndexed { i, c ->
                    val cover: Any? = NewCards.picture(c) ?: spare.getOrNull(i)
                    Box(
                        Modifier.weight(1f).aspectRatio(0.6f).clip(com.music.bitchord.ui.appCorner(10))
                            .background(glassTint(Color(c.color))).glassOver(com.music.bitchord.ui.appCorner(10))
                            .clickable { c.open() },
                    ) {
                        if (cover != null) {
                            // Covers that carry a name are shown whole, over a soft copy of themselves.
                            if (c.whole) AsyncImage(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.45f })
                            AsyncImage(cover, null, contentScale = if (c.whole) ContentScale.Fit else ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))))
                        Text(
                            "#" + c.tag, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 17.sp,
                            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                        )
                    }
                }
                repeat(3 - pages[p].size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
