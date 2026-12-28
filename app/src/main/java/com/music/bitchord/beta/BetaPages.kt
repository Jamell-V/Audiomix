package com.music.bitchord.beta

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Popup
import coil3.compose.AsyncImage
import com.music.bitchord.data.PodcastShow
import com.music.bitchord.data.Podcasts
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.data.stats.TasteMemory
import com.music.bitchord.download.Downloads
import com.music.bitchord.playback.SleepTimer
import com.music.bitchord.ui.components.FullPage
import com.music.bitchord.ui.podcasts.PodcastNav
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** The pages the new features open. */
sealed interface BetaPage {
    data object Birthday : BetaPage
    data object Capsules : BetaPage
    data object Photos : BetaPage
    class Photo(val song: Song) : BetaPage
    data object Commute : BetaPage
    data object Study : BetaPage
    class Quotes(val show: PodcastShow) : BetaPage
    data object Streaks : BetaPage
    class Quizzes(val show: PodcastShow?) : BetaPage
    class GetPdf(val show: PodcastShow) : BetaPage
    data object Skipped : BetaPage
    data object SendList : BetaPage
}

object BetaNav {
    var page by mutableStateOf<BetaPage?>(null)
    var dark by mutableStateOf(false)
    var news by mutableStateOf(false)
    var reading by mutableStateOf<PodcastShow?>(null)

    fun saveMoment(context: Context, song: Song) {
        BetaStore.saveQuote(song, BetaPlayback.position())
        Toast.makeText(context, "Saved to your quotes", Toast.LENGTH_SHORT).show()
    }
}

/** Everything of the beta that floats over the app. Placed once, at the app's root. */
@Composable
fun BetaHost() {
    // The place this is called from can be on screen twice; only the first one draws.
    val me = remember { Any() }
    DisposableEffect(Unit) {
        hosts.add(me)
        onDispose { hosts.remove(me) }
    }
    if (hosts.firstOrNull() !== me) return
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        delay(1_500)
        if (BetaStore.greetToday()) BetaNav.page = BetaPage.Birthday
    }
    BetaNav.page?.let { page ->
        FullPage(onDismiss = { BetaNav.page = null }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (page) {
                    BetaPage.Birthday -> BirthdayPage()
                    BetaPage.Capsules -> CapsulesPage()
                    BetaPage.Photos -> PhotosPage()
                    is BetaPage.Photo -> PhotoPage(page.song)
                    BetaPage.Commute -> CommutePage()
                    BetaPage.Study -> StudyPage()
                    is BetaPage.Quotes -> QuotesPage(page.show)
                    BetaPage.Streaks -> StreaksPage()
                    is BetaPage.Quizzes -> QuizPage(page.show)
                    is BetaPage.GetPdf -> GetPdfPage(page.show)
                    BetaPage.Skipped -> SkippedPage()
                    BetaPage.SendList -> SendListPage()
                }
            }
        }
    }
    if (BetaNav.dark) DarkScreen()
    BetaNav.reading?.let { PdfReader(it) }
    if (BetaNav.news) NewsScreen()
    if (BetaNav.page != null || BetaNav.dark || BetaNav.reading != null || BetaNav.news) return

    // The photo kept with a song shows for a while when that song comes on.
    var shown by remember { mutableStateOf<Pair<Song, File>?>(null) }
    val playing = PodcastNav.playingId
    LaunchedEffect(playing) {
        shown = BetaStore.photoFor(playing)
        delay(8_000)
        shown = null
    }
    shown?.let { (song, file) ->
        Popup(alignment = Alignment.TopEnd, offset = IntOffset(-24, 160)) {
            Column(
                Modifier.width(112.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface)
                    .clickable { shown = null; BetaNav.page = BetaPage.Photo(song) }.padding(6.dp),
            ) {
                AsyncImage(file, null, Modifier.size(100.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
            }
        }
    }

    // One tap keeps the moment while a podcast or book is playing.
    val id = playing
    if (id != null && PodcastNav.playing && (PodcastNav.owners.containsKey(id) || id.startsWith("http"))) {
        Popup(alignment = Alignment.CenterEnd, offset = IntOffset(-12, 180)) {
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).clickable {
                    val show = PodcastNav.owners[id]
                    currentSong?.takeIf { it.videoId == id }?.let { BetaNav.saveMoment(context, it) }
                        ?: BetaNav.saveMoment(context, Song(id, show?.title ?: "Saved moment", show?.title.orEmpty(), show?.art))
                },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.FormatQuote, "Save quote", tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        }
    }
    BetaStore.quizReady?.let { episode ->
        Popup(alignment = Alignment.BottomCenter, offset = IntOffset(0, -520)) {
            Row(
                Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).padding(start = 18.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Quiz on this episode", color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.clickable { BetaNav.page = BetaPage.Quizzes(null) }.padding(vertical = 12.dp))
                Text("✕", color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.clickable { BetaStore.quizReady = null }.padding(14.dp))
            }
        }
    }
}

private val hosts = mutableStateListOf<Any>()

/** The song the player holds, as the player last described it. */
var currentSong: Song? = null

// ── Pieces ──

@Composable
internal fun Title(text: String, under: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    Text(under, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun Note(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

@Composable
internal fun Pill(text: String, on: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier.clip(CircleShape).background(if (on) cs.primaryContainer else cs.surfaceVariant).clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (on) cs.onPrimaryContainer else cs.onSurfaceVariant, fontWeight = FontWeight.SemiBold) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(options: List<T>, chosen: T, label: (T) -> String, onChoose: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { Pill(label(it), it == chosen) { onChoose(it) } }
    }
}

@Composable
private fun Field(value: String, hint: String, onChange: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surfaceVariant).padding(14.dp)) {
        if (value.isEmpty()) Text(hint, color = cs.onSurfaceVariant)
        BasicTextField(value, onChange, Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface), cursorBrush = SolidColor(cs.primary))
    }
}

@Composable
private fun SongLine(song: Song, under: String = song.artist, action: String? = null, onAction: () -> Unit = {}, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AsyncImage(song.thumbnailUrl, null, Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f)) {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
            Text(under, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        action?.let { Pill(it, on = false, onClick = onAction) }
    }
}

private fun play(songs: List<Song>, from: Int = 0) {
    if (songs.isNotEmpty()) PodcastNav.start(songs, from)
}

/** What has been listened to most, or what is saved on the phone when there is no history yet. */
private suspend fun favourites(): List<Song> = ListeningStats.taste().ifEmpty { Downloads.savedSongs() }
    .filterNot(BetaStore::isSpoken)

private fun day(date: LocalDate) = "${date.dayOfMonth} ${date.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${date.year}"

private fun clock(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

// ── Birthday ──

private suspend fun birthdaySongs(): List<Song> = withContext(Dispatchers.IO) {
    YtMusicRepository.search("happy birthday song", SearchFilter.SONGS).getOrNull().orEmpty()
        .mapNotNull { (it as? SearchResult.Track)?.song ?: (it as? SearchResult.TopTrack)?.song }.take(6)
}

/** A birthday song to open, then the listener's own favourites with another every few songs. */
private suspend fun birthdayMix(): List<Song> {
    val wishes = birthdaySongs()
    val mine = favourites().take(30).shuffled()
    val mix = ArrayList<Song>()
    wishes.firstOrNull()?.let(mix::add)
    var next = 1
    mine.forEachIndexed { i, song ->
        mix.add(song)
        if (i % 4 == 3 && next < wishes.size) mix.add(wishes[next++])
    }
    if (mine.isEmpty()) mix.addAll(wishes.drop(1))
    return mix.distinctBy { it.videoId }
}

@Composable
private fun ColumnScope.BirthdayPage() {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var making by remember { mutableStateOf(false) }
    val saved = BetaStore.birthday
    val name = BetaStore.birthdayName
    if (BetaStore.isBirthday()) Title("Happy birthday${if (name.isBlank()) "" else ", $name"}! 🎂", "Your mix for today is ready: birthday songs and the music you play most.")
    else Title("Birthday", "On the day, Audiomix greets you with birthday songs and your favourites.")
    Pill(if (making) "Making your mix…" else "Play my birthday mix", modifier = Modifier.fillMaxWidth()) {
        if (!making) {
            making = true
            scope.launch {
                val mix = birthdayMix()
                making = false
                if (mix.isEmpty()) Toast.makeText(context, "Couldn't find songs. Check your internet.", Toast.LENGTH_SHORT).show()
                else { play(mix); BetaNav.page = null }
            }
        }
    }
    Field(name, "Name") { BetaStore.birthdayName = it }
    val month = saved?.first ?: 0
    val date = saved?.second ?: 1
    Note("Month")
    Choices((1..12).toList(), month, { Month.of(it).getDisplayName(TextStyle.SHORT, Locale.getDefault()) }) {
        BetaStore.birthday = it to date.coerceAtMost(Month.of(it).maxLength())
    }
    if (saved != null) {
        Note("Day")
        Choices((1..Month.of(month).maxLength()).toList(), date, { "$it" }) { BetaStore.birthday = month to it }
        Note("Saved: $date ${Month.of(month).getDisplayName(TextStyle.FULL, Locale.getDefault())}")
        Pill("Remove birthday", on = false) { BetaStore.birthday = null }
    }
}

// ── Time capsule ──

@Composable
private fun ColumnScope.CapsulesPage() {
    val scope = rememberCoroutineScope()
    Title("Time capsule", "Seal today's music away and open it later.")
    var name by remember { mutableStateOf("") }
    var months by remember { mutableStateOf(12L) }
    var top by remember { mutableStateOf<List<Song>>(emptyList()) }
    LaunchedEffect(Unit) { top = favourites().take(20) }
    val draft = BetaStore.draft
    Field(name, "Name it, e.g. December 2026") { name = it }
    Choices(listOf(1L, 6L, 12L), months, { if (it == 12L) "1 year" else if (it == 1L) "1 month" else "$it months" }) { months = it }
    val inside = draft.ifEmpty { top }
    Note(
        if (draft.isNotEmpty()) "${draft.size} songs you picked will go in."
        else "Your ${top.size} most played songs will go in. To pick your own, use “Add to time capsule” in a song's menu.",
    )
    Pill("Seal the capsule", modifier = Modifier.fillMaxWidth()) {
        if (inside.isNotEmpty()) scope.launch {
            BetaStore.seal(name.ifBlank { day(LocalDate.now()) }, months, inside)
            name = ""
        }
    }
    var removing by remember { mutableStateOf(-1) }
    BetaStore.capsules.forEachIndexed { index, capsule ->
        val left = ChronoUnit.DAYS.between(LocalDate.now(), capsule.opens)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(capsule.name, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Note(if (left > 0) "🔒 ${capsule.songs.size} songs. Opens ${day(capsule.opens)}, in $left days." else "Open! Sealed ${day(capsule.sealed)}.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (left <= 0) Pill("Play") { play(capsule.songs) }
                Pill(if (removing == index) "Tap again to delete" else "Delete", on = false) {
                    if (removing == index) { BetaStore.forgetCapsule(index); removing = -1 } else removing = index
                }
            }
        }
    }
}

// ── Photos ──

@Composable
private fun ColumnScope.PhotoPage(song: Song) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && !BetaStore.attach(song, uri)) Toast.makeText(context, "Couldn't read that picture", Toast.LENGTH_SHORT).show()
    }
    Title(song.title, song.artist)
    val file = BetaStore.photoFor(song.videoId)?.second
    if (file != null) AsyncImage(file, null, Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)), contentScale = ContentScale.FillWidth)
    else Note("Add a picture to this song. It will appear when the song plays.")
    Pill(if (file == null) "Choose a photo" else "Change photo", modifier = Modifier.fillMaxWidth()) {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    if (file != null) Pill("Remove photo", on = false) { BetaStore.removePhoto(song.videoId) }
}

@Composable
private fun ColumnScope.PhotosPage() {
    Title("Photo songs", "Songs that carry a picture.")
    val photos = BetaStore.photos
    if (photos.isEmpty()) Note("None yet. Open a song's menu and choose “Add a photo”.")
    photos.forEach { (song, file) ->
        SongLine(song.copy(thumbnailUrl = file.toURI().toString()), action = "Photo", onAction = { BetaNav.page = BetaPage.Photo(song) }) { play(listOf(song)) }
    }
}

// ── Commute ──

/** Songs whose lengths add up to as near [target] as a few hundred tries can get without passing it. */
private fun fit(pool: List<Song>, target: Long): List<Song> {
    var best = emptyList<Song>()
    var bestTotal = 0L
    repeat(300) {
        var total = 0L
        val picked = ArrayList<Song>()
        for (song in pool.shuffled()) {
            val length = song.durationMillis().takeIf { it > 0 } ?: 210_000L
            if (total + length <= target + 30_000) { picked.add(song); total += length }
        }
        if (total > bestTotal) { bestTotal = total; best = picked }
    }
    return best
}

@Composable
private fun ColumnScope.CommutePage() {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    Title("Commute", "Say how long the trip is. The music lasts that long and stops when you arrive.")
    var minutes by remember { mutableStateOf(30) }
    Choices(listOf(10, 15, 20, 30, 45, 60, 90, 120), minutes, { "$it min" }) { minutes = it }
    Pill("Start the trip", modifier = Modifier.fillMaxWidth()) {
        scope.launch {
            val pool = (Downloads.savedSongs() + favourites()).distinctBy { it.videoId }.filterNot(BetaStore::isSpoken)
            val trip = withContext(Dispatchers.Default) { fit(pool, minutes * 60_000L) }
            if (trip.isEmpty()) {
                Toast.makeText(context, "Play or download a few songs first", Toast.LENGTH_SHORT).show()
            } else {
                play(trip)
                SleepTimer.minutes.value = minutes
                SleepTimer.deadline.value = SystemClock.elapsedRealtime() + minutes * 60_000L
                BetaNav.page = null
            }
        }
    }
}

// ── Study timer ──

@Composable
private fun ColumnScope.StudyPage() {
    Title("Study timer", "Four rounds of focus and rest. The music pauses for each break and comes back after it.")
    var focus by remember { mutableStateOf(25) }
    var rest by remember { mutableStateOf(5) }
    val ends = BetaPlayback.studyEnds
    if (ends == null) {
        Note("Focus")
        Choices(listOf(15, 25, 45, 50), focus, { "$it min" }) { focus = it }
        Note("Break")
        Choices(listOf(5, 10, 15), rest, { "$it min" }) { rest = it }
        Pill("Start", modifier = Modifier.fillMaxWidth()) { BetaPlayback.startStudy(focus, rest) }
    } else {
        var now by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
        LaunchedEffect(ends) { while (true) { now = SystemClock.elapsedRealtime(); delay(500) } }
        Text(clock((ends - now).coerceAtLeast(0)), style = MaterialTheme.typography.displayLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth())
        Note("${if (BetaPlayback.studyBreak) "Break" else "Focus"}, round ${BetaPlayback.studyRound} of ${BetaPlayback.ROUNDS}")
        Pill("Stop", on = false, modifier = Modifier.fillMaxWidth()) { BetaPlayback.stopStudy() }
    }
}

// ── Quotes ──

@Composable
private fun ColumnScope.QuotesPage(show: PodcastShow) {
    val context = LocalContext.current
    Title("Saved quotes", "Moments you kept from ${show.title}. Tap one to hear it again.")
    val quotes = BetaStore.quotes.filter { it.song.artist.equals(show.title, true) }
    if (quotes.isEmpty()) Note("None yet. While a podcast or book plays, tap the round quote button.")
    quotes.forEach { quote ->
        key(quote.saved) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // A few seconds early, so the words are not already half said.
                SongLine(quote.song, "${quote.song.artist} · ${clock(quote.at)}") { BetaPlayback.playFrom(quote.song, (quote.at - 12_000).coerceAtLeast(0)) }
                var text by remember { mutableStateOf(quote.note) }
                Field(text, "Write the words you want to keep") { text = it; BetaStore.note(quote, it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Share", on = false) { send(context, "“${text.ifBlank { quote.song.title }}”\n${quote.song.artist}, at ${clock(quote.at)}") }
                    Pill("Delete", on = false) { BetaStore.removeQuote(quote) }
                }
            }
        }
    }
}

// ── Reading streaks ──

private const val READ_DAY = 5 * 60L

@Composable
private fun ColumnScope.StreaksPage() {
    Title("Reading streak", "Listen to an audiobook for 5 minutes a day to keep it going.")
    val days = BetaStore.readingDays
    val today = LocalDate.now()
    fun read(date: LocalDate) = (days[date] ?: 0) >= READ_DAY
    // Today not yet read doesn't break the streak; it is still to be earned.
    var at = if (read(today)) today else today.minusDays(1)
    var streak = 0
    while (read(at)) { streak++; at = at.minusDays(1) }
    Text("🔥 $streak ${if (streak == 1) "day" else "days"}", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        (6 downTo 0).forEach { back ->
            val date = today.minusDays(back.toLong())
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(if (read(date)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant))
                Note(date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()))
            }
        }
    }
    Note("Today: ${(days[today] ?: 0) / 60} min")
    Note("All time: ${days.values.sum() / 60} min over ${days.size} days")
}

// ── Quiz ──

@Composable
private fun ColumnScope.QuizPage(of: PodcastShow?) {
    // The episode just finished, or the one playing from this page's show, or else its newest.
    var episode by remember { mutableStateOf<Song?>(null) }
    var questions by remember { mutableStateOf<List<Question>?>(null) }
    var source by remember { mutableStateOf("") }
    LaunchedEffect(of) {
        questions = withContext(Dispatchers.IO) {
            val heard = listOfNotNull(BetaStore.quizReady, currentSong).firstOrNull {
                BetaStore.isSpoken(it) && (of == null || it.artist.equals(of.title, true))
            }
            val show = of ?: heard?.let { PodcastNav.showFor(it) } ?: return@withContext emptyList<Question>()
            val episodes = Podcasts.feed(show)?.episodes.orEmpty()
            val at = episodes.indexOfFirst { it.audio == heard?.videoId }.coerceAtLeast(0)
            val chosen = episodes.getOrNull(at)
            episode = heard ?: chosen?.let { Song(it.audio, it.title, show.title, show.art) }
            if (show.genre == "Audiobook") {
                source = "Made from the book's own text."
                BookPdf.chapterText(show, at)?.let { Quiz.from(it) }?.takeIf { it.isNotEmpty() }
                    ?: Quiz.from(Podcasts.feed(show)?.about.orEmpty()).also { source = "Made from the book's description." }
            } else {
                source = "Made from the episode's notes."
                Quiz.from(chosen?.about.orEmpty())
            }
        }
    }
    Title("Quiz", episode?.title ?: of?.title ?: "Your last listen")
    val key = episode?.videoId ?: of?.title.orEmpty()
    val list = questions
    if (list == null) { Note("Making your quiz…"); return }
    if (list.isEmpty()) { Note("There isn't enough written text to make a quiz from this one."); return }
    val picked = remember(key) { mutableStateMapOf<Int, String>() }
    Note(source)
    list.forEachIndexed { i, q ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${i + 1}. ${q.text}", color = MaterialTheme.colorScheme.onSurface)
            val chosen = picked[i]
            Choices(q.options, chosen ?: "", { if (chosen != null && it == q.answer) "✓ $it" else if (chosen == it) "✗ $it" else it }) {
                if (chosen == null) picked[i] = it
            }
        }
    }
    if (picked.size == list.size) {
        Text("You got ${list.indices.count { picked[it] == list[it].answer }} of ${list.size}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Pill("Done") { BetaStore.quizReady = null; BetaNav.page = null }
    }
}

// ── Skipped songs ──

@Composable
private fun ColumnScope.SkippedPage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Title("Clean up skipped songs", "Downloads you skipped early two times or more. Removing them frees space.")
    val saved by Downloads.saved.collectAsState()
    val skips = remember { TasteMemory.skipCounts() }
    val list = remember(saved) { Downloads.savedSongs().filter { (skips[it.videoId] ?: 0) >= 2 }.sortedByDescending { skips[it.videoId] } }
    if (list.isEmpty()) { Note("Nothing to clean: none of your downloads has been skipped that often."); return }
    var sure by remember { mutableStateOf(false) }
    Pill(if (sure) "Tap again to remove ${list.size}" else "Remove all ${list.size}", modifier = Modifier.fillMaxWidth()) {
        if (sure) scope.launch { list.forEach { Downloads.delete(context, it.videoId) }; sure = false } else sure = true
    }
    list.forEach { song ->
        SongLine(song, "${song.artist} · skipped ${skips[song.videoId]} times", "Remove", { scope.launch { Downloads.delete(context, song.videoId) } }) { play(listOf(song)) }
    }
}

// ── Send a song list ──

private fun send(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(intent, "Send with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
private fun ColumnScope.SendListPage() {
    val context = LocalContext.current
    Title("Send a song list", "Pick a list, then send it with Quick Share, Bluetooth or any app.")
    var from by remember { mutableStateOf("Most played") }
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    val likedName = "Liked"
    Choices(listOf("Most played", likedName, "Downloads"), from, { it }) { from = it }
    LaunchedEffect(from) {
        songs = when (from) {
            "Downloads" -> Downloads.savedSongs()
            likedName -> com.music.bitchord.data.OfflinePlaylists.playlists.value.firstOrNull { it.isLiked }?.songs.orEmpty()
            else -> favourites()
        }.filterNot(BetaStore::isSpoken).take(100)
    }
    if (songs.isEmpty()) { Note("This list is empty."); return }
    Pill("Send ${songs.size} songs", modifier = Modifier.fillMaxWidth()) {
        send(context, songs.mapIndexed { i, s ->
            "${i + 1}. ${s.title} - ${s.artist}" + if (s.videoId.length == 11) "\nhttps://music.youtube.com/watch?v=${s.videoId}" else ""
        }.joinToString("\n", prefix = "My Audiomix song list\n\n"))
    }
    songs.take(30).forEach { SongLine(it) {} }
}

// ── Black screen ──

/** A black screen, held awake and dimmed, while the music plays on. Two taps bring the app back. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DarkScreen() {
    Dialog(
        onDismissRequest = { BetaNav.dark = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        DisposableEffect(Unit) {
            val window = (view.parent as? DialogWindowProvider)?.window
            window?.apply {
                addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                attributes = attributes.also { it.screenBrightness = 0.01f }
                setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
                androidx.core.view.WindowCompat.getInsetsController(this, view).hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
            onDispose {}
        }
        var hint by remember { mutableStateOf(true) }
        LaunchedEffect(hint) { if (hint) { delay(3_000); hint = false } }
        Box(
            Modifier.fillMaxSize().background(Color.Black).combinedClickable(onDoubleClick = { BetaNav.dark = false }, onClick = { hint = true }),
            contentAlignment = Alignment.Center,
        ) {
            if (hint) Text("Tap twice to come back", color = Color.Gray)
        }
    }
}
