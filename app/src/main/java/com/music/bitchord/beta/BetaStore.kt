package com.music.bitchord.beta

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.podcasts.PodcastNav
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** A moment kept from a podcast or a book. */
data class Quote(val song: Song, val at: Long, val note: String, val saved: Long)

/** Songs sealed away until [opens]. */
data class Capsule(val name: String, val sealed: LocalDate, val opens: LocalDate, val songs: List<Song>)

/** Audiomix Beta: everything the new features remember, kept on this phone. */
object BetaStore {
    private var prefs: SharedPreferences? = null
    private var context: Context? = null

    /** Bumped on every change, so pages that read the store redraw. */
    var version by mutableIntStateOf(0)
        private set

    /** An episode just heard to the end, waiting for its quiz. */
    var quizReady by mutableStateOf<Song?>(null)

    fun init(app: Context) {
        context = app.applicationContext
        prefs = app.getSharedPreferences("audiomix_beta", Context.MODE_PRIVATE)
        com.music.bitchord.ui.podcasts.ShowExtras.row = { ShowRow(it) }
        com.music.bitchord.ui.podcasts.ShowExtras.pdf = { PdfButton(it) }
        com.music.bitchord.ui.screens.NewsEntry.open = { NewsNav.open = true }
        com.music.bitchord.ui.screens.HomeSlots.radio = { slot, round -> HomeRadioCard(slot, round) }
        com.music.bitchord.ui.screens.HomeSlots.news = { slot, round -> HomeNewsCard(slot, round) }
        com.music.bitchord.ui.screens.RadioEntry.open = { BetaNav.radio = true }
        // The News and Live Radio cards carry real pictures.
        com.music.bitchord.ui.screens.NewsEntry.picture = {
            val world = News.regions.first()
            News.saved(app, world).ifEmpty { News.stories(app, world, false) }.firstNotNullOfOrNull { it.image }
        }
        com.music.bitchord.ui.screens.RadioEntry.picture = {
            Radio.stations(app, Radio.trending, false).filter { it.logo != null }.take(8).firstNotNullOfOrNull { station ->
                RadioArt.cover(app, station).takeIf { "-logo" in it.name }?.let { android.net.Uri.fromFile(it).toString() }
            }
        }
        com.music.bitchord.ui.LiveRadio.openLiked = {
            Radio.openOnLiked = true
            BetaNav.radio = true
        }
        Radio.load(app)
        RadioTape.init(app)
        com.music.bitchord.ui.LiveRadio.openSong = { RadioSong.heard = it }
        com.music.bitchord.ui.LiveRadio.onHeard = { RadioSong.prepare(app.applicationContext, it) }
    }

    private fun read(key: String): String {
        @Suppress("UNUSED_VARIABLE") val watched = version
        return prefs?.getString(key, "").orEmpty()
    }

    private fun write(key: String, value: String) {
        prefs?.edit()?.putString(key, value)?.apply()
        version++
    }

    fun changed() { version++ }

    fun lastPage(book: String): Int = prefs?.getInt("page_$book", 0) ?: 0
    fun lastPage(book: String, page: Int) { prefs?.edit()?.putInt("page_$book", page)?.apply() }

    var shake: Boolean
        get() = read("shake") == "1"
        set(on) = write("shake", if (on) "1" else "0")
    var flip: Boolean
        get() = read("flip") == "1"
        set(on) = write("flip", if (on) "1" else "0")

    // ── Songs as text ──

    private fun json(song: Song) = JSONObject()
        .put("id", song.videoId).put("title", song.title).put("artist", song.artist)
        .put("art", song.thumbnailUrl.orEmpty()).put("length", song.durationText.orEmpty())

    private fun song(o: JSONObject) = Song(
        o.optString("id"), o.optString("title"), o.optString("artist"),
        o.optString("art").ifEmpty { null }, o.optString("length").ifEmpty { null },
    )

    private fun array(key: String): List<JSONObject> = runCatching {
        val a = JSONArray(read(key))
        List(a.length()) { a.getJSONObject(it) }
    }.getOrDefault(emptyList())

    private fun put(key: String, list: List<JSONObject>) = write(key, JSONArray(list).toString())

    // ── Birthday ──

    var birthdayName: String
        get() = read("bday_name")
        set(v) = write("bday_name", v)

    /** Month to day, or null when no birthday has been entered. */
    var birthday: Pair<Int, Int>?
        get() = read("bday").split('-').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 }?.let { it[0] to it[1] }
        set(v) = write("bday", v?.let { "${it.first}-${it.second}" }.orEmpty())

    fun isBirthday(day: LocalDate = LocalDate.now()): Boolean {
        val (month, date) = birthday ?: return false
        // Born on 29 February: the 28th stands in for it in other years.
        if (month == 2 && date == 29 && !day.isLeapYear) return day.monthValue == 2 && day.dayOfMonth == 28
        return day.monthValue == month && day.dayOfMonth == date
    }

    /** True once on the birthday itself, the first time the app is opened that day. */
    fun greetToday(): Boolean {
        val today = LocalDate.now()
        if (!isBirthday(today) || read("bday_greeted") == today.toString()) return false
        write("bday_greeted", today.toString())
        return true
    }

    // ── Time capsules ──

    val draft: List<Song> get() = array("draft").map(::song)
    fun addToDraft(s: Song) = put("draft", (draft.filter { it.videoId != s.videoId } + s).map(::json))

    val capsules: List<Capsule>
        get() = array("capsules").map { o ->
            val songs = o.getJSONArray("songs")
            Capsule(
                o.optString("name"), LocalDate.parse(o.getString("sealed")), LocalDate.parse(o.getString("opens")),
                List(songs.length()) { song(songs.getJSONObject(it)) },
            )
        }

    fun seal(name: String, months: Long, songs: List<Song>) {
        val today = LocalDate.now()
        val made = JSONObject().put("name", name).put("sealed", today.toString())
            .put("opens", today.plusMonths(months).toString()).put("songs", JSONArray(songs.map(::json)))
        put("capsules", array("capsules") + made)
        write("draft", "")
    }

    fun forgetCapsule(index: Int) = put("capsules", array("capsules").filterIndexed { i, _ -> i != index })

    // ── Quotes ──

    val quotes: List<Quote>
        get() = array("quotes").map { Quote(song(it.getJSONObject("song")), it.optLong("at"), it.optString("note"), it.optLong("saved")) }

    private fun json(q: Quote) = JSONObject().put("song", json(q.song)).put("at", q.at).put("note", q.note).put("saved", q.saved)

    fun saveQuote(s: Song, at: Long) = put("quotes", (listOf(Quote(s, at, "", System.currentTimeMillis())) + quotes).map(::json))
    fun note(quote: Quote, text: String) = put("quotes", quotes.map { json(if (it.saved == quote.saved) it.copy(note = text) else it) })
    fun removeQuote(quote: Quote) = put("quotes", quotes.filter { it.saved != quote.saved }.map(::json))

    // ── Listening to books and episodes ──

    /** Whether this is a podcast episode or a book chapter rather than a song. */
    fun isSpoken(s: Song): Boolean = PodcastNav.owners.containsKey(s.videoId) || s.videoId.startsWith("http")

    fun isBook(s: Song): Boolean = PodcastNav.owners[s.videoId]?.genre == "Audiobook" ||
        s.videoId.contains("librivox", true) || s.videoId.contains("archive.org", true) ||
        com.music.bitchord.ui.home.Loved.shows.any { it.genre == "Audiobook" && it.title.equals(s.artist, true) }

    /** Seconds of audiobook heard on each day. */
    val readingDays: Map<LocalDate, Long>
        get() = runCatching {
            val o = JSONObject(read("reading"))
            o.keys().asSequence().associate { LocalDate.parse(it) to o.getLong(it) }
        }.getOrDefault(emptyMap())

    private var unsaved = 0L
    private var quizzed = ""

    /** Fed by the listening recorder while audio is coming out. */
    fun heard(s: Song, stepMs: Long, playedMs: Long, lengthMs: Long) {
        if (!isSpoken(s)) return
        if (lengthMs > 0 && playedMs > lengthMs * 7 / 10 && quizzed != s.videoId) {
            quizzed = s.videoId
            val genre = PodcastNav.owners[s.videoId]?.genre.orEmpty()
            val teaches = isBook(s) || genre.isBlank() || listOf("Education", "Science", "Health", "Medicine", "History", "Technology", "Business").any { genre.contains(it, true) }
            if (teaches) quizReady = s
        }
        if (isBook(s)) {
            unsaved += stepMs
            if (unsaved >= 20_000) {
                val today = LocalDate.now()
                val days = readingDays.toMutableMap()
                days[today] = (days[today] ?: 0) + unsaved / 1000
                unsaved = 0
                write("reading", JSONObject(days.mapKeys { it.key.toString() } as Map<*, *>).toString())
            }
        }
    }

    // ── Photos on songs ──

    val photos: List<Pair<Song, File>>
        get() = array("photos").map { song(it.getJSONObject("song")) to File(it.getString("file")) }.filter { it.second.exists() }

    fun photoFor(videoId: String?): Pair<Song, File>? = photos.firstOrNull { it.first.videoId == videoId }

    /** Keeps a smaller copy of the picked picture with the song. */
    fun attach(s: Song, uri: Uri): Boolean {
        val app = context ?: return false
        val picture = runCatching {
            if (Build.VERSION.SDK_INT >= 28) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.contentResolver, uri)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    var sample = 1
                    while (maxOf(info.size.width, info.size.height) / sample > 1600) sample *= 2
                    decoder.setTargetSampleSize(sample)
                }
            } else {
                app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }) }
            }
        }.getOrNull() ?: return false
        val folder = File(app.filesDir, "song_photos").apply { mkdirs() }
        val file = File(folder, "${System.currentTimeMillis()}.jpg")
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        removePhoto(s.videoId)
        put("photos", array("photos") + JSONObject().put("song", json(s)).put("file", file.path))
        return true
    }

    fun removePhoto(videoId: String) {
        val (gone, kept) = array("photos").partition { it.getJSONObject("song").optString("id") == videoId }
        gone.forEach { File(it.optString("file")).delete() }
        put("photos", kept)
    }
}
