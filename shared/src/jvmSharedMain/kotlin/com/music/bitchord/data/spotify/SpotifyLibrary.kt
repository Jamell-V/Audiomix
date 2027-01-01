package com.music.bitchord.data.spotify

import com.music.bitchord.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** A Spotify playlist's page id in the detail stack: this plus the playlist id (or [SpotifyLibrary.LIKED_ID]). */
const val SPOTIFY_PAGE_PREFIX = "spotify:playlist:"

data class SpotifyPlaylist(
    val id: String,
    val name: String,
    val owner: String?,
    val imageUrl: String?,
)

data class SpotifyTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Int,
    val imageUrl: String?,
    /** Where this entry sits in the playlist it was read from; removing it names this. */
    val uid: String? = null,
)

data class SpotifyAlbum(val id: String, val name: String, val artist: String, val imageUrl: String? = null)

/** One card of Spotify's Home. [kind] is "playlist", "album" or "artist". */
data class SpotifyCard(val kind: String, val id: String, val title: String, val subtitle: String, val imageUrl: String?)

data class SpotifyShelf(val title: String, val cards: List<SpotifyCard>)

/** A podcast on Spotify. */
data class SpotifyShow(val id: String, val name: String)

object SpotifyLibrary {
    /** The web player's bearer, and its client token when there is one. */
    class Tokens(val bearer: String, val clientToken: String?)

    /**
     * Where the tokens come from: the phone mints them in a WebView, the desktop in JavaFX's.
     * Null tokens mean signed out or expired.
     */
    fun interface Auth {
        suspend fun tokens(): Tokens?
    }

    /** Installed by each application at start-up; until then every call fails as signed out. */
    @Volatile
    var auth: Auth? = null

    private const val GQL = "https://api-partner.spotify.com/pathfinder/v2/query"
    private const val LIBRARY = "973e511ca44261fda7eebac8b653155e7caee3675abb4fb110cc1b8c78b091c3"
    private const val PLAYLIST = "346811f856fb0b7e4f6c59f8ebea78dd081c6e2fb01b77c954b26259d5fc6763"
    /** The pseudo-playlist id for the Liked Songs collection, which has no playlist uri. */
    const val LIKED_ID = "liked"
    /** Spotify's own Liked Songs artwork, the purple heart; the collection has no cover of its own. */
    private const val LIKED_COVER = "https://misc.scdn.co/liked-songs/liked-songs-640.png"
    private const val LIKED = "087278b20b743578a6262c2b0b4bcd20d879c503cc359a2285baf083ef944240"
    // These two as the Meld app sends them (GPL-3.0).
    private const val SAVE = "896ebcb47815681340860d121cb5d494e157e2a78d3950385cd54e0393c67148"
    private const val SEARCH = "dd4baf2c2759133c5422531bda654eadd8363589991778e0496abb8b9d9a40bc"
    private const val PROFILE = "08ffb4730af3746e04a8301396f20875dbbce10c75243803091a9274eacc8ac0"
    private const val PLAYLIST_ITEMS = "b907ad6b088d5bf7680fa81198996d58398c2d55dfcdf59fcc959e0be98a418a"
    private const val HOME = "e8cedfc1aa7cc8bad7a83a3f39456164fbca7eb92dd626640a5910991ec898c0"
    private const val PLAYLIST_SERVICE = "https://spclient.wg.spotify.com/playlist/v2"
    private const val APP_VERSION = "1.2.96.390.gd46a85db"
    /** The phone's canvas client sent this one; kept so its requests look unchanged. */
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/122.0.0.0 Safari/537.36"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    /** Every playlist in the library, however many pages it takes. */
    suspend fun playlists(): List<SpotifyPlaylist> = withContext(Dispatchers.IO) {
        val headers = authHeaders()
        val collected = mutableListOf<SpotifyPlaylist>()
        var offset = 0
        while (true) {
            val (items, total, raw) = playlistPage(headers, offset)
            collected += items
            offset += raw
            if (raw == 0 || offset >= total) break
        }
        // Liked Songs is not a playlist to Spotify's library query, so it is
        // always offered first rather than depending on it turning up there.
        listOf(SpotifyPlaylist(id = LIKED_ID, name = "Liked Songs", owner = null, imageUrl = LIKED_COVER)) + collected
    }

    /**
     * Every track of a playlist, however long. [onPage] gets the running list
     * after each page, so a thousand-song playlist fills in as it loads
     * rather than appearing all at once at the end.
     */
    suspend fun tracks(
        playlistId: String,
        onPage: (List<SpotifyTrack>) -> Unit = {},
    ): List<SpotifyTrack> = withContext(Dispatchers.IO) {
        val headers = authHeaders()
        val collected = mutableListOf<SpotifyTrack>()
        var offset = 0
        while (true) {
            val (items, total, raw) = if (playlistId == LIKED_ID) {
                likedPage(headers, offset)
            } else {
                trackPage(headers, playlistId, offset)
            }
            collected += items
            offset += raw
            onPage(collected.toList())
            if (raw == 0 || offset >= total) break
        }
        collected
    }

    /**
     * A test: asks once for the real Wrapped, from the private address Spotify's own apps
     * were seen using in 2021, and says what came back. No token is in the answer.
     */
    suspend fun wrappedProbe(): String = withContext(Dispatchers.IO) {
        val headers = authHeaders() + ("Accept" to "*/*")
        val request = Request.Builder()
            .url("https://spclient.wg.spotify.com/campaigns-service/v1/campaigns/wrapped/consumer")
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .header("spotify-app-version", APP_VERSION)
            .build()
        Http.client.newCall(request).execute().use { response ->
            val bytes = response.body?.bytes() ?: ByteArray(0)
            // The answer is binary; the readable runs in it say what it holds.
            val words = Regex("[ -~]{4,}").findAll(String(bytes, Charsets.ISO_8859_1))
                .map { it.value }.distinct().joinToString("\n").take(3000)
            "Answer: ${response.code}\nType: ${response.header("Content-Type") ?: "none"}\nSize: ${bytes.size} bytes" +
                if (words.isEmpty()) "" else "\n\n$words"
        }
    }

    private fun playlistPage(headers: Map<String, String>, offset: Int): Triple<List<SpotifyPlaylist>, Int, Int> {
        val variables = libraryVariables("Playlists", offset)
        return parsePlaylistPage(gql("libraryV3", LIBRARY, variables, headers))
    }

    private fun trackPage(
        headers: Map<String, String>,
        playlistId: String,
        offset: Int,
    ): Triple<List<SpotifyTrack>, Int, Int> {
        val variables = buildJsonObject {
            put("uri", "spotify:playlist:$playlistId")
            put("offset", offset)
            put("limit", 100)
            put("enableWatchFeedEntrypoint", false)
        }
        return parseTrackPage(gql("fetchPlaylist", PLAYLIST, variables, headers))
    }

    /**
     * The playlist's cover at its largest. The library list only carries a
     * thumbnail, which looks soft once it fills a playlist page's header, so
     * the page asks for the real image after it opens.
     */
    suspend fun cover(playlistId: String): String? = withContext(Dispatchers.IO) {
        if (playlistId == LIKED_ID) return@withContext LIKED_COVER
        val variables = buildJsonObject {
            put("uri", "spotify:playlist:$playlistId")
            put("offset", 0)
            put("limit", 1)
            put("enableWatchFeedEntrypoint", false)
        }
        val root = gql("fetchPlaylist", PLAYLIST, variables, authHeaders())
        largestSource(root.obj("data")?.obj("playlistV2")?.obj("images"))
    }

    private fun likedPage(headers: Map<String, String>, offset: Int): Triple<List<SpotifyTrack>, Int, Int> {
        val variables = buildJsonObject {
            put("offset", offset)
            put("limit", 100)
        }
        return parseLikedPage(gql("fetchLibraryTracks", LIKED, variables, headers))
    }

    /** Saves [trackId] to the account's Liked Songs, or takes it out. */
    suspend fun setLiked(trackId: String, liked: Boolean) {
        withContext(Dispatchers.IO) {
            val variables = buildJsonObject { putJsonArray("libraryItemUris") { add("spotify:track:$trackId") } }
            gql(if (liked) "addToLibrary" else "removeFromLibrary", SAVE, variables, authHeaders())
        }
    }

    /** Spotify's own track search, for finding the song that was liked here. */
    suspend fun search(query: String): List<SpotifyTrack> = withContext(Dispatchers.IO) {
        parseSearchTracks(gql("searchDesktop", SEARCH, searchVariables(query), authHeaders()))
    }

    /** The rows of Spotify's own Home, as this account sees it. */
    suspend fun home(): List<SpotifyShelf> = withContext(Dispatchers.IO) {
        val variables = buildJsonObject {
            put("homeEndUserIntegration", "INTEGRATION_WEB_PLAYER")
            put("timeZone", java.util.TimeZone.getDefault().id)
            put("sp_t", "")
            put("facet", "")
            put("sectionItemsLimit", 20)
            put("includeEpisodeContentRatingsV2", false)
        }
        parseHomeShelves(gql("home", HOME, variables, authHeaders()))
    }

    /** The podcasts followed. */
    suspend fun shows(): List<SpotifyShow> = withContext(Dispatchers.IO) {
        val headers = authHeaders()
        val collected = mutableListOf<SpotifyShow>()
        var offset = 0
        while (true) {
            val root = gql("libraryV3", LIBRARY, libraryVariables("Podcasts", offset), headers)
            val library = root.obj("data")?.obj("me")?.obj("libraryV3")
                ?: throw IllegalStateException("Spotify library response was empty")
            val raw = library.arr("items").orEmpty()
            collected += parseShows(raw, "item")
            offset += raw.size
            if (raw.isEmpty() || offset >= (library.int("totalCount") ?: 0)) break
        }
        collected
    }

    suspend fun searchShows(query: String): List<SpotifyShow> = withContext(Dispatchers.IO) {
        val root = gql("searchDesktop", SEARCH, searchVariables(query), authHeaders())
        parseShows(root.obj("data")?.obj("searchV2")?.obj("podcasts")?.arr("items").orEmpty(), null)
    }

    suspend fun setShowFollowed(showId: String, followed: Boolean) {
        withContext(Dispatchers.IO) {
            val variables = buildJsonObject { putJsonArray("libraryItemUris") { add("spotify:show:$showId") } }
            gql(if (followed) "addToLibrary" else "removeFromLibrary", SAVE, variables, authHeaders())
        }
    }

    /** Each playlist's revision, which changes with its songs or name. One request for all of them. */
    suspend fun revisions(): Map<String, String> = withContext(Dispatchers.IO) {
        val headers = authHeaders()
        val path = rootlist(username ?: username(headers).also { username = it }).removeSuffix("/changes")
        val request = Request.Builder()
            .url("$PLAYLIST_SERVICE/$path?decorate=revision,length&from=0&length=500")
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .header("spotify-app-version", APP_VERSION)
            .build()
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Spotify playlist list failed (${response.code})")
            parseRevisions(json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject)
        }
    }

    /** Who is signed in, once asked. Forgotten when the account changes. */
    @Volatile
    var username: String? = null

    // Writing, as the web player does it and the Meld app sends it (GPL-3.0).

    /** The albums saved to the library. */
    suspend fun albums(): List<SpotifyAlbum> = withContext(Dispatchers.IO) {
        val headers = authHeaders()
        val collected = mutableListOf<SpotifyAlbum>()
        var offset = 0
        while (true) {
            val variables = libraryVariables("Albums", offset)
            val (items, total, raw) = parseAlbumLibrary(gql("libraryV3", LIBRARY, variables, headers))
            collected += items
            offset += raw
            if (raw == 0 || offset >= total) break
        }
        collected
    }

    /** The newest Liked Songs and how many there are: one request, to see whether anything moved. */
    suspend fun likedHead(): String = withContext(Dispatchers.IO) {
        val (items, total, _) = likedPage(authHeaders(), 0)
        "$total:" + items.take(20).joinToString(",") { it.id }
    }

    suspend fun searchAlbums(query: String): List<SpotifyAlbum> = withContext(Dispatchers.IO) {
        parseSearchAlbums(gql("searchDesktop", SEARCH, searchVariables(query), authHeaders()))
    }

    suspend fun setAlbumSaved(albumId: String, saved: Boolean) {
        withContext(Dispatchers.IO) {
            val variables = buildJsonObject { putJsonArray("libraryItemUris") { add("spotify:album:$albumId") } }
            gql(if (saved) "addToLibrary" else "removeFromLibrary", SAVE, variables, authHeaders())
        }
    }

    suspend fun addToPlaylist(playlistId: String, trackIds: List<String>) {
        withContext(Dispatchers.IO) {
            val headers = authHeaders()
            trackIds.chunked(100).forEach { batch ->
                val variables = buildJsonObject {
                    put("playlistUri", "spotify:playlist:$playlistId")
                    putJsonArray("playlistItemUris") { batch.forEach { add("spotify:track:$it") } }
                    putJsonObject("newPosition") {
                        put("moveType", "BOTTOM_OF_PLAYLIST")
                        put("fromUid", null as String?)
                    }
                }
                gql("addToPlaylist", PLAYLIST_ITEMS, variables, headers)
            }
        }
    }

    suspend fun removeFromPlaylist(playlistId: String, trackIds: Set<String>) {
        val uids = tracks(playlistId).filter { it.id in trackIds }.mapNotNull { it.uid }
        if (uids.isEmpty()) return
        withContext(Dispatchers.IO) {
            val variables = buildJsonObject {
                put("playlistUri", "spotify:playlist:$playlistId")
                putJsonArray("uids") { uids.forEach { add(it) } }
            }
            gql("removeFromPlaylist", PLAYLIST_ITEMS, variables, authHeaders())
        }
    }

    /** Makes an empty playlist at the top of the library and returns its id. */
    suspend fun createPlaylist(name: String): String = withContext(Dispatchers.IO) {
        val headers = authHeaders()
        val username = username(headers)
        val created = write("playlist", deltas(nameOp(name)), headers)
        val uri = json.parseToJsonElement(created).jsonObject.str("uri")
            ?: throw IllegalStateException("Spotify did not make the playlist")
        // The playlist exists now, but is in no library until this second request.
        val add = buildJsonObject {
            put("kind", "ADD")
            putJsonObject("add") {
                putJsonArray("items") {
                    add(
                        buildJsonObject {
                            put("uri", uri)
                            putJsonObject("attributes") { put("timestamp", System.currentTimeMillis().toString()) }
                        },
                    )
                }
                put("addFirst", true)
            }
        }
        write(rootlist(username), deltas(add), headers)
        uri.substringAfterLast(":")
    }

    suspend fun renamePlaylist(playlistId: String, name: String) {
        withContext(Dispatchers.IO) { write("playlist/$playlistId/changes", deltas(nameOp(name)), authHeaders()) }
    }

    /** Takes the playlist out of the library, which is all Spotify's own "Delete" does. */
    suspend fun deletePlaylist(playlistId: String) {
        withContext(Dispatchers.IO) {
            val headers = authHeaders()
            val remove = buildJsonObject {
                put("kind", "REM")
                putJsonObject("rem") {
                    putJsonArray("items") {
                        add(buildJsonObject { put("uri", "spotify:playlist:$playlistId") })
                    }
                    put("itemsAsKey", true)
                }
            }
            write(rootlist(username(headers)), deltas(remove), headers)
        }
    }

    private fun rootlist(username: String) =
        "user/${java.net.URLEncoder.encode(username, "UTF-8")}/rootlist/changes"

    private fun username(headers: Map<String, String>): String {
        val profile = gql("profileAttributes", PROFILE, buildJsonObject {}, headers)
            .obj("data")?.obj("me")?.obj("profile")
        return profile?.str("username")
            ?: profile?.str("uri")?.substringAfterLast(":")
            ?: throw IllegalStateException("Spotify did not say who is signed in")
    }

    private fun nameOp(name: String) = buildJsonObject {
        put("kind", "UPDATE_LIST_ATTRIBUTES")
        putJsonObject("updateListAttributes") {
            putJsonObject("newAttributes") { putJsonObject("values") { put("name", name) } }
        }
    }

    private fun deltas(op: JsonObject) = buildJsonObject {
        putJsonArray("deltas") {
            add(
                buildJsonObject {
                    putJsonArray("ops") { add(op) }
                    putJsonObject("info") { putJsonObject("source") { put("client", "WEBPLAYER") } }
                },
            )
        }
    }

    private fun write(path: String, body: JsonObject, headers: Map<String, String>): String {
        // Making a playlist takes its ops bare; every other change wraps them in deltas.
        val sent = if (path == "playlist") {
            buildJsonObject { put("ops", body.arr("deltas")!!.first().jsonObject.arr("ops")!!) }
        } else {
            body
        }
        val request = Request.Builder()
            .url("$PLAYLIST_SERVICE/$path")
            .post(sent.toString().toRequestBody(mediaType))
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .header("spotify-app-version", APP_VERSION)
            .build()
        return Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Spotify playlist change failed (${response.code})")
            response.body?.string().orEmpty()
        }
    }

    private fun libraryVariables(filter: String, offset: Int) = buildJsonObject {
        putJsonArray("filters") { add(filter) }
        put("order", null as String?)
        put("textFilter", "")
        putJsonArray("features") {
            add("LIKED_SONGS")
            add("YOUR_EPISODES_V2")
            add("PRERELEASES")
            add("EVENTS")
        }
        put("limit", 50)
        put("offset", offset)
        put("flatten", true)
        putJsonArray("expandedFolders") {}
        put("folderUri", null as String?)
        put("includeFoldersWhenFlattening", false)
    }

    private fun searchVariables(query: String) = buildJsonObject {
        put("searchTerm", query.take(100))
        put("offset", 0)
        put("limit", 10)
        put("numberOfTopResults", 5)
        put("includeAudiobooks", false)
        put("includeArtistHasConcertsField", false)
        put("includePreReleases", false)
        put("includeLocalConcertsField", false)
        put("includeAuthors", false)
    }

    private suspend fun authHeaders(): Map<String, String> {
        val tokens = auth?.tokens()
            ?: throw IllegalStateException("Spotify sign-in expired")
        return buildMap {
            put("Authorization", "Bearer ${tokens.bearer}")
            put("Accept", "application/json")
            put("app-platform", "WebPlayer")
            put("Origin", "https://open.spotify.com")
            put("Referer", "https://open.spotify.com/")
            put("User-Agent", USER_AGENT)
            tokens.clientToken?.let { put("Client-Token", it) }
        }
    }

    private fun gql(operation: String, hash: String, variables: JsonObject, headers: Map<String, String>): JsonObject {
        val body = buildJsonObject {
            put("variables", variables)
            put("operationName", operation)
            putJsonObject("extensions") {
                putJsonObject("persistedQuery") {
                    put("version", 1)
                    put("sha256Hash", hash)
                }
            }
        }
        val request = Request.Builder()
            .url(GQL)
            .post(body.toString().toRequestBody(mediaType))
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()
        val text = Http.client.newCall(request).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Spotify $operation failed (${response.code})")
            }
            payload
        }
        val root = json.parseToJsonElement(text).jsonObject
        val error = root.arr("errors")?.firstOrNull()?.jsonObject?.str("message")
        if (!error.isNullOrBlank()) throw IllegalStateException(error)
        return root
    }
}

/** The playlists kept, the library's total, and how many entries the page held before filtering. */
internal fun parsePlaylistPage(root: JsonObject): Triple<List<SpotifyPlaylist>, Int, Int> {
    val library = root.obj("data")?.obj("me")?.obj("libraryV3")
        ?: throw IllegalStateException("Spotify library response was empty")
    val rawItems = library.arr("items").orEmpty()
    val items = rawItems.mapNotNull { element ->
        val wrapper = element.jsonObject.obj("item") ?: return@mapNotNull null
        val typeName = wrapper.str("__typename").orEmpty()
        if (!typeName.contains("Playlist", ignoreCase = true)) return@mapNotNull null
        val data = wrapper.obj("data") ?: return@mapNotNull null
        if (data.str("__typename") != "Playlist") return@mapNotNull null
        val uri = wrapper.str("_uri") ?: return@mapNotNull null
        val name = data.str("name").orEmpty()
        if (name.isBlank()) return@mapNotNull null
        SpotifyPlaylist(
            id = uri.substringAfterLast(":"),
            name = name,
            owner = data.obj("ownerV2")?.obj("data")?.str("name"),
            imageUrl = coverUrl(data.obj("images")),
        )
    }
    return Triple(items, library.int("totalCount") ?: rawItems.size, rawItems.size)
}

/** The tracks kept, the playlist's total, and how many entries the page held before filtering. */
internal fun parseTrackPage(root: JsonObject): Triple<List<SpotifyTrack>, Int, Int> {
    val content = root.obj("data")?.obj("playlistV2")?.obj("content")
        ?: throw IllegalStateException("Spotify playlist response was empty")
    val rawItems = content.arr("items").orEmpty()
    val items = rawItems.mapNotNull { element ->
        val data = element.jsonObject.obj("itemV2")?.obj("data") ?: return@mapNotNull null
        val title = data.str("name").orEmpty()
        if (title.isBlank()) return@mapNotNull null
        val uri = data.str("uri") ?: data.str("_uri") ?: return@mapNotNull null
        val artist = data.obj("artists")?.arr("items").orEmpty().mapNotNull { artist ->
            artist.jsonObject.obj("profile")?.str("name")?.takeIf { it.isNotBlank() }
        }.joinToString(", ")
        val album = data.obj("albumOfTrack")
        SpotifyTrack(
            id = uri.substringAfterLast(":"),
            title = title,
            artist = artist,
            album = album?.str("name"),
            durationMs = data.obj("duration")?.int("totalMilliseconds") ?: 0,
            imageUrl = album?.obj("coverArt")?.arr("sources")?.lastUrl(),
            uid = element.jsonObject.str("uid"),
        )
    }
    return Triple(items, content.int("totalCount") ?: rawItems.size, rawItems.size)
}

/** The Liked Songs page: `me.library.tracks`, each entry wrapping the track under `track`. */
internal fun parseLikedPage(root: JsonObject): Triple<List<SpotifyTrack>, Int, Int> {
    val tracks = root.obj("data")?.obj("me")?.obj("library")?.obj("tracks")
        ?: throw IllegalStateException("Spotify liked songs response was empty")
    val rawItems = tracks.arr("items").orEmpty()
    val items = rawItems.mapNotNull { element ->
        val wrapper = element.jsonObject.obj("track") ?: return@mapNotNull null
        val data = wrapper.obj("data") ?: return@mapNotNull null
        val title = data.str("name").orEmpty()
        if (title.isBlank()) return@mapNotNull null
        val uri = wrapper.str("_uri") ?: data.str("uri") ?: return@mapNotNull null
        val album = data.obj("albumOfTrack")
        SpotifyTrack(
            id = uri.substringAfterLast(":"),
            title = title,
            artist = data.obj("artists")?.arr("items").orEmpty().mapNotNull { artist ->
                artist.jsonObject.obj("profile")?.str("name")?.takeIf { it.isNotBlank() }
            }.joinToString(", "),
            album = album?.str("name"),
            durationMs = (data.obj("trackDuration") ?: data.obj("duration"))?.int("totalMilliseconds") ?: 0,
            imageUrl = album?.obj("coverArt")?.arr("sources")?.lastUrl(),
        )
    }
    return Triple(items, tracks.int("totalCount") ?: rawItems.size, rawItems.size)
}

/** The tracks of a search answer: `searchV2.tracksV2`, each under `item.data`. */
internal fun parseSearchTracks(root: JsonObject): List<SpotifyTrack> =
    root.obj("data")?.obj("searchV2")?.obj("tracksV2")?.arr("items").orEmpty().mapNotNull { element ->
        val wrapper = element.jsonObject.obj("item") ?: return@mapNotNull null
        val data = wrapper.obj("data") ?: return@mapNotNull null
        val title = data.str("name").orEmpty()
        if (title.isBlank()) return@mapNotNull null
        val uri = data.str("uri") ?: wrapper.str("_uri") ?: return@mapNotNull null
        if (!uri.startsWith("spotify:track:")) return@mapNotNull null
        SpotifyTrack(
            id = uri.substringAfterLast(":"),
            title = title,
            artist = data.obj("artists")?.arr("items").orEmpty().mapNotNull { artist ->
                artist.jsonObject.obj("profile")?.str("name")?.takeIf { it.isNotBlank() }
            }.joinToString(", "),
            album = data.obj("albumOfTrack")?.str("name"),
            durationMs = data.obj("duration")?.int("totalMilliseconds") ?: 0,
            imageUrl = null,
        )
    }

private fun albumOf(data: JsonObject, uri: String?): SpotifyAlbum? {
    if (uri == null || !uri.startsWith("spotify:album:")) return null
    val name = data.str("name")?.takeIf { it.isNotBlank() } ?: return null
    val artist = data.obj("artists")?.arr("items").orEmpty().mapNotNull { artist ->
        artist.jsonObject.obj("profile")?.str("name")?.takeIf { it.isNotBlank() }
    }.joinToString(", ")
    return SpotifyAlbum(uri.substringAfterLast(":"), name, artist, data.obj("coverArt")?.arr("sources")?.lastUrl())
}

/** The saved albums of one library page, its total, and how many entries it held. */
internal fun parseAlbumLibrary(root: JsonObject): Triple<List<SpotifyAlbum>, Int, Int> {
    val library = root.obj("data")?.obj("me")?.obj("libraryV3")
        ?: throw IllegalStateException("Spotify library response was empty")
    val rawItems = library.arr("items").orEmpty()
    val items = rawItems.mapNotNull { element ->
        val wrapper = element.jsonObject.obj("item") ?: return@mapNotNull null
        val data = wrapper.obj("data") ?: return@mapNotNull null
        albumOf(data, wrapper.str("_uri") ?: data.str("uri"))
    }
    return Triple(items, library.int("totalCount") ?: rawItems.size, rawItems.size)
}

internal fun parseSearchAlbums(root: JsonObject): List<SpotifyAlbum> =
    root.obj("data")?.obj("searchV2")?.obj("albumsV2")?.arr("items").orEmpty().mapNotNull { element ->
        val data = element.jsonObject.obj("data") ?: return@mapNotNull null
        albumOf(data, data.str("uri"))
    }

internal fun parseHomeShelves(root: JsonObject): List<SpotifyShelf> =
    root.obj("data")?.obj("home")?.obj("sectionContainer")?.obj("sections")?.arr("items").orEmpty().mapNotNull { element ->
        val section = element.jsonObject
        val cards = section.obj("sectionItems")?.arr("items").orEmpty().mapNotNull { item ->
            item.jsonObject.obj("content")?.let(::homeCard)
        }.distinctBy { it.kind + it.id }
        val heading = section.obj("data")?.obj("title")
        val title = heading?.str("transformedLabel") ?: heading?.str("translatedBaseText") ?: heading?.str("text")
        // The row at the very top has no heading of its own.
        if (cards.isEmpty()) null else SpotifyShelf(title?.takeIf { it.isNotBlank() } ?: "Jump back in", cards)
    }

private fun homeCard(content: JsonObject): SpotifyCard? {
    val data = content.obj("data") ?: return null
    val uri = data.str("uri") ?: return null
    val id = uri.substringAfterLast(":")
    return when {
        uri.startsWith("spotify:playlist:") -> {
            val image = data.obj("images")?.arr("items")?.firstOrNull()?.jsonObject?.arr("sources")?.firstOrNull()?.jsonObject?.str("url")
            SpotifyCard("playlist", id, data.str("name") ?: return null, data.obj("ownerV2")?.obj("data")?.str("name").orEmpty(), image)
        }
        uri.startsWith("spotify:album:") -> albumOf(data, uri)?.let {
            SpotifyCard("album", id, it.name, it.artist, data.obj("coverArt")?.arr("sources")?.lastUrl())
        }
        uri.startsWith("spotify:artist:") -> {
            val name = data.obj("profile")?.str("name") ?: return null
            val image = data.obj("visuals")?.obj("avatarImage")?.arr("sources")?.firstOrNull()?.jsonObject?.str("url")
            SpotifyCard("artist", id, name, "Artist", image)
        }
        else -> null
    }
}

/** Shows out of library entries (wrapped under [wrapper]) or search results (not wrapped). */
internal fun parseShows(items: List<kotlinx.serialization.json.JsonElement>, wrapper: String?): List<SpotifyShow> =
    items.mapNotNull { element ->
        val holder = if (wrapper == null) element.jsonObject else element.jsonObject.obj(wrapper) ?: return@mapNotNull null
        val data = holder.obj("data") ?: return@mapNotNull null
        val uri = holder.str("_uri") ?: data.str("uri") ?: return@mapNotNull null
        val name = data.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        if (uri.startsWith("spotify:show:")) SpotifyShow(uri.substringAfterLast(":"), name) else null
    }

/** The list of playlists as the playlist service writes it: entries, and beside each what is known of it. */
internal fun parseRevisions(root: JsonObject): Map<String, String> {
    val contents = root.obj("contents") ?: return emptyMap()
    val items = contents.arr("items").orEmpty()
    val about = contents.arr("metaItems").orEmpty()
    return items.indices.mapNotNull { i ->
        val uri = items[i].jsonObject.str("uri")?.takeIf { it.startsWith("spotify:playlist:") } ?: return@mapNotNull null
        val revision = about.getOrNull(i)?.jsonObject?.str("revision") ?: return@mapNotNull null
        uri.substringAfterLast(":") to revision
    }.toMap()
}

/**
 * The widest source of an image's first entry. Spotify lists a playlist's
 * sizes in no fixed order — a 60px thumbnail can come last — so the list is
 * read by width rather than by position.
 */
private fun largestSource(images: JsonObject?): String? =
    images?.arr("items")?.firstOrNull()?.jsonObject?.arr("sources")
        ?.mapNotNull { source ->
            val url = source.jsonObject.str("url") ?: return@mapNotNull null
            url to (source.jsonObject.int("width") ?: 0)
        }
        ?.maxByOrNull { it.second }
        ?.first

private fun coverUrl(images: JsonObject?): String? = largestSource(images)

private fun JsonArray.lastUrl(): String? =
    mapNotNull { it.jsonObject.str("url") }.lastOrNull()

private fun JsonObject.obj(key: String): JsonObject? =
    this[key]?.takeIf { it !is JsonNull }?.let { runCatching { it.jsonObject }.getOrNull() }

private fun JsonObject.arr(key: String): JsonArray? =
    this[key]?.takeIf { it !is JsonNull }?.let { runCatching { it.jsonArray }.getOrNull() }

private fun JsonObject.str(key: String): String? =
    this[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.contentOrNull

private fun JsonObject.int(key: String): Int? =
    this[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull
