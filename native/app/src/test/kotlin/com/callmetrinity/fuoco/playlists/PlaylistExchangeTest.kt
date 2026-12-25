package com.callmetrinity.fuoco.playlists

import com.callmetrinity.fuoco.data.TrackRegistry
import com.callmetrinity.fuoco.history.PlaysRepository
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.memoryDatabase
import com.callmetrinity.fuoco.track
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistExchangeTest {
    private val oneMoreTime = track("One More Time", "Daft Punk", "Discovery")
    private val daFunk = track("Da Funk", "Daft Punk", "Homework")
    private val riviere = track("Rivière (feat. Léa) [Remastered 2011]", "Écho")
    private val live = track("Orage (Live)", "Écho")
    private val studio = track("Orage", "Écho")
    private val untagged = track("piste|01")
    private val library = listOf(oneMoreTime, daFunk, riviere, live, studio, untagged)

    private fun read(tracks: String) = readPlaylists("""{"playlists":[{"name":"P","tracks":[$tracks]}]}""", library).single()
    private fun entry(id: String, title: String) = """{"id":"$id","title":"$title"}"""
    private fun assertFound(expected: Track, tracks: String) = assertEquals(listOf(expected), read(tracks).tracks)

    @Test
    fun `chaque ligne exportee se relit`() {
        val text = exportForAssistant(library, null, null)
        val lines = text.substringAfter("durée\n\n").trim().lines()
        assertEquals(library.size, lines.size)
        lines.zip(library).forEach { (line, track) ->
            val (code, artist, title) = line.split(" | ")
            assertFound(track, entry(code, "$artist - $title"))
        }
        assertTrue(lines.last().contains("piste 01"))
    }

    @Test
    fun `favoris et ecoutes n'apparaissent que si on les partage`() {
        val without = exportForAssistant(library, null, null)
        assertFalse("favori" in without || "écoutes" in without)
        val with = exportForAssistant(library, setOf(daFunk.id), mapOf(daFunk.id to 12))
        assertTrue(with.lines().single { "Da Funk" in it }.endsWith("| 3:20 | oui | 12"))
        assertTrue(with.lines().single { "One More Time" in it }.endsWith("| 3:20 |  | 0"))
    }

    @Test
    fun `lit une reponse bavarde, en un ou plusieurs blocs`() {
        val block = { name: String, track: Track -> "```json\n{\"name\":\"$name\",\"tracks\":[\"${trackCode(track)}\"]}\n```" }
        val text = "Voici [tes playlists] :\n${block("Course", daFunk)}\nPuis {l'autre} :\n${block("Calme", studio)}\nBonne écoute !"
        assertEquals(
            listOf(ProposedPlaylist("Course", listOf(daFunk), emptyList()), ProposedPlaylist("Calme", listOf(studio), emptyList())),
            readPlaylists(text, library),
        )
        val bare = "Voilà :\n{\"playlists\":[{\"name\":\" \",\"tracks\":[]}]}\nDis-moi si ça va."
        assertEquals(listOf(ProposedPlaylist("Playlist importée", emptyList(), emptyList())), readPlaylists(bare, library))
    }

    @Test
    fun `le titre l'emporte sur un code errone`() {
        assertFound(daFunk, entry(trackCode(oneMoreTime), "Daft Punk - Da Funk"))
        assertFound(daFunk, entry("zzzzz", "da funk – DAFT PUNK"))
        // Même artiste, autre titre : le code ne suffit pas.
        val wrong = read(entry(trackCode(daFunk), "Daft Punk - Harder Better Faster"))
        assertEquals(emptyList<Track>(), wrong.tracks)
        assertEquals(listOf("Daft Punk - Harder Better Faster"), wrong.missing)
    }

    @Test
    fun `un titre raccourci est reconnu, sauf s'il faut choisir entre deux versions`() {
        assertFound(riviere, entry(trackCode(riviere), "Echo - Riviere"))
        assertFound(riviere, entry("zzzzz", "Écho - Rivière"))
        assertFound(live, entry("zzzzz", "Écho - Orage (Live)"))
        assertEquals(listOf("Écho - Orage (Demo)"), read(entry("zzzzz", "Écho - Orage (Demo)")).missing)
    }

    @Test
    fun `garde l'ordre, retire les doublons et signale les inventions`() {
        val playlist = read(
            listOf(
                entry(trackCode(studio), "Écho - Orage"),
                entry("aaaaa", "Inconnu - Invention"),
                """{"artist":"Daft Punk","title":"Da Funk"}""",
                entry(trackCode(studio), "Écho - Orage"),
                "null", "{}",
            ).joinToString(","),
        )
        assertEquals(listOf(studio, daFunk), playlist.tracks)
        assertEquals(listOf("Inconnu - Invention"), playlist.missing)
    }

    @Test
    fun `refuse un texte sans playlist ou une reponse coupee`() {
        for (text in listOf("", "Bonjour", "[1, 2]", """{"app":"fuoco","kind":"backup"}""", """{"playlists":[{"name":"P","tracks":[{"id":"a"}""")) {
            assertThrows(text, UnreadablePlaylistsException::class.java) { readPlaylists(text, library) }
        }
    }

    @Test
    fun `compte les ecoutes sans les titres passes`() = runBlocking {
        val database = memoryDatabase()
        val registry = TrackRegistry(database)
        database.libraryQueries.insertTrack("a", "a.mp3", "a", "", 1)
        val shared = registry.sharedIdFor("a")
        for ((id, skipped) in listOf("1" to 0L, "2" to 0L, "3" to 1L)) {
            database.playsQueries.upsertPlay(id, shared, "a", "a", null, null, 1, 1, 1, skipped, 0, null, "a")
        }
        assertEquals(mapOf("a" to 2), PlaysRepository(database, registry).counts())
    }
}
