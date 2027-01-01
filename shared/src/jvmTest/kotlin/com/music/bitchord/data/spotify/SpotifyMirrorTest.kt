package com.music.bitchord.data.spotify

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SpotifyMirrorTest {
    private fun track(title: String, artist: String) = SpotifyTrack("id$title", title, artist, null, 0, null)

    @Test
    fun likesAndUnlikesAreTold() {
        val change = SpotifyMirror.changes(setOf("a", "b", "c"), listOf("d", "a", "b"))
        assertEquals(listOf("d"), change.added)
        assertEquals(listOf("c"), change.removed)
    }

    @Test
    fun anEmptyOrCutOffAnswerUnlikesNothing() {
        val before = (1..10).map { "$it" }.toSet()
        assertEquals(emptyList(), SpotifyMirror.changes(before, emptyList()).removed)
        assertEquals(emptyList(), SpotifyMirror.changes(before, listOf("1", "2")).removed)
    }

    @Test
    fun onlyTheSameSongIsMatched() {
        val found = listOf(track("Dealer", "Ayo Maff, Fireboy DML"))
        assertEquals(found[0], SpotifyMirror.sameSong("Dealer (feat. Fireboy DML)", "Ayo Maff - Topic", found))
        assertEquals(found[0], SpotifyMirror.sameSong("Ayo Maff - Dealer (Official Video)", "Ayo Maff", found))
        assertNull(SpotifyMirror.sameSong("Dealer", "Lana Del Rey", found))
        assertNull(SpotifyMirror.sameSong("Dealer Remix Night", "Ayo Maff", found))
    }

    @Test
    fun albumsAreMatchedByNameAndArtist() {
        assertEquals(true, SpotifyMirror.sameAlbum("Born To Die", "Lana Del Rey", "Born to Die (Deluxe)", "Album \u2022 Lana Del Rey"))
        assertEquals(false, SpotifyMirror.sameAlbum("Born To Die", "Lana Del Rey", "Born To Die", "Someone Else"))
    }

    @Test
    fun homeRowsAreRead() {
        val json = """{"data":{"home":{"sectionContainer":{"sections":{"items":[{"data":{"title":{"transformedLabel":"Made for you"}},
            "sectionItems":{"items":[{"content":{"data":{"uri":"spotify:playlist:p1","name":"Mix","images":{"items":[]}}}},
            {"content":{"data":{"uri":"spotify:artist:a1","profile":{"name":"Ayo Maff"}}}}]}}]}}}}}"""
        val shelf = parseHomeShelves(Json.parseToJsonElement(json).jsonObject).single()
        assertEquals("Made for you", shelf.title)
        assertEquals(listOf("playlist", "artist"), shelf.cards.map { it.kind })
    }

    @Test
    fun followedShowsAreRead() {
        val json = """[{"item":{"_uri":"spotify:show:s1","data":{"name":"Daily"}}},{"item":{"_uri":"spotify:playlist:p","data":{"name":"x"}}}]"""
        val items = Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonArray
        assertEquals(listOf(SpotifyShow("s1", "Daily")), parseShows(items, "item"))
    }

    @Test
    fun playlistRevisionsAreRead() {
        val json = """{"contents":{"items":[{"uri":"spotify:start-group:1"},{"uri":"spotify:playlist:p1"}],
            "metaItems":[{},{"revision":"abc","length":3}]}}"""
        assertEquals(mapOf("p1" to "abc"), parseRevisions(Json.parseToJsonElement(json).jsonObject))
    }

    @Test
    fun searchAnswersAreRead() {
        val json = """{"data":{"searchV2":{"tracksV2":{"items":[{"item":{"data":{"uri":"spotify:track:abc",
            "name":"Dealer","artists":{"items":[{"profile":{"name":"Ayo Maff"}}]},
            "duration":{"totalMilliseconds":1000}}}}]}}}}"""
        val tracks = parseSearchTracks(Json.parseToJsonElement(json).jsonObject)
        assertEquals("abc", tracks.single().id)
        assertEquals("Ayo Maff", tracks.single().artist)
    }
}
