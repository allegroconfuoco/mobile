package com.callmetrinity.fuoco.data

import com.callmetrinity.fuoco.db.FuocoDatabase
import com.callmetrinity.fuoco.memoryDatabase
import com.callmetrinity.fuoco.ui.summary
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private class Phone(files: List<Pair<String, String>>) {
        val database: FuocoDatabase = memoryDatabase()
        val registry = TrackRegistry(database)
        val backup = Backup(database, registry)

        init {
            files.forEach { (id, title) -> addFile(id, title) }
        }

        fun addFile(id: String, title: String) {
            database.libraryQueries.insertTrack(id, "$id.mp3", title, "/Music", 1)
            database.libraryQueries.updateTags(title, "Artiste", null, null, null, null, null, 1, id)
        }

        fun playlist(id: String, vararg trackIds: String) {
            database.playlistsQueries.insertPlaylist(id, "Playlist $id", 10, 20)
            trackIds.forEachIndexed { i, trackId ->
                database.playlistsQueries.insertPlaylistTrack("$id-$i", id, registry.sharedIdFor(trackId), i.toLong(), 5)
            }
        }

        fun play(id: String, trackId: String) = database.playsQueries.upsertPlay(
            id, registry.sharedIdFor(trackId), trackId, "Été", "Artiste", null, 1_000, 60_000, 200_000, 0, 1, "library", "ete artiste",
        )

        fun favorites() = database.libraryQueries.favoriteIds().executeAsList()
        fun content(id: String) = database.playlistsQueries.playlistEntries(id).executeAsList().map { it.local_id }
    }

    private val origin = Phone(listOf("1" to "Été", "2" to "Hiver", "3" to "Printemps")).apply {
        database.libraryQueries.insertFavorite("2", 100)
        database.libraryQueries.insertFavorite("1", 200)
        database.libraryQueries.excludeTrack("3")
        database.libraryQueries.setFolderPref("/Music/Notes", 0)
        playlist("p", "3", "1")
        play("e", "1")
    }

    @Test
    fun `restaure tout sur un telephone ou les fichiers ont change d'identifiant`() = runBlocking {
        // Le « 1 » de ce téléphone est un autre morceau : il ne doit pas devenir favori.
        val phone = Phone(listOf("1" to "Inconnu", "71" to "ete", "72" to "Hiver", "73" to "Printemps"))
        val restored = phone.backup.restore(origin.backup.create())
        assertEquals(Restored(playlists = 1, favorites = 2, plays = 1, missing = 0), restored)
        assertEquals(listOf("71", "72"), phone.favorites())
        assertEquals(listOf("73", "71"), phone.content("p"))
        assertEquals(listOf("73"), phone.database.libraryQueries.excludedIds().executeAsList())
        assertEquals(0L, phone.database.libraryQueries.folderPrefs().executeAsList().single { it.folder == "/Music/Notes" }.included)
        assertEquals("71", phone.database.playsQueries.topTracks(0, 5).executeAsList().single().local_id)
    }

    @Test
    fun `restaurer deux fois n'ajoute rien et n'efface rien`() = runBlocking {
        val text = origin.backup.create()
        origin.playlist("q", "2")
        assertEquals(Restored(0, 0, 0, 0), origin.backup.restore(text))
        assertEquals(listOf("1", "2"), origin.favorites())
        assertEquals(listOf("3", "1"), origin.content("p"))
        assertEquals(listOf("2"), origin.content("q"))
        assertEquals("Rien à ajouter, tout est déjà là", summary(Restored(0, 0, 0, 0)))
    }

    @Test
    fun `une playlist supprimee ou un titre retire reviennent`() = runBlocking {
        val text = origin.backup.create()
        val queries = origin.database.playlistsQueries
        queries.removePlaylistTrack(50, "p", queries.sharedIdForLocal("1").executeAsOne())
        assertEquals(1, origin.backup.restore(text).playlists)
        assertEquals(listOf("3", "1"), origin.content("p"))
        queries.deletePlaylist(60, "p")
        queries.deletePlaylistTracks(60, "p")
        assertEquals(1, origin.backup.restore(text).playlists)
        assertEquals(listOf("3", "1"), origin.content("p"))
    }

    @Test
    fun `un fichier copie apres la restauration retrouve son favori et sa place`() = runBlocking {
        val phone = Phone(listOf("71" to "Été"))
        val restored = phone.backup.restore(origin.backup.create())
        assertEquals(2, restored.missing)
        assertEquals("Restauré : 1 playlist, 2 favoris, 1 écoute. 2 fichiers absents", summary(restored))
        assertEquals(listOf(null, "71"), phone.content("p"))

        // Une sauvegarde refaite entre-temps garde le favori en attente.
        val relay = Phone(listOf("90" to "Hiver")).apply { backup.restore(phone.backup.create()) }
        assertTrue("90" in relay.favorites())

        phone.addFile("72", "Hiver")
        phone.addFile("73", "Printemps")
        phone.registry.relink()
        assertEquals(listOf("71", "72"), phone.favorites())
        assertEquals(listOf("73", "71"), phone.content("p"))
    }

    @Test
    fun `un morceau deja ecoute garde un seul identifiant`() = runBlocking {
        val phone = Phone(listOf("71" to "Été", "73" to "Printemps"))
        phone.play("f", "71")
        phone.backup.restore(origin.backup.create())
        assertEquals(listOf("73", "71"), phone.content("p"))
        val totals = phone.database.playsQueries.totals(0).executeAsOne()
        assertEquals(2L, totals.plays)
        assertEquals(1L, totals.unique_tracks)
    }

    @Test
    fun `refuse un fichier etranger ou trop recent sans rien toucher`() {
        val text = runBlocking { origin.backup.create() }
        val phone = Phone(emptyList())
        val foreign = listOf("", "bonjour", "{}", """{"app":"fuoco","kind":"play-history","events":[]}""")
        for (content in foreign + text.replace("\"version\":1", "\"version\":2")) {
            assertThrows(UnreadableBackupException::class.java) { runBlocking { phone.backup.restore(content) } }
        }
        assertTrue(phone.database.playlistsQueries.livePlaylists().executeAsList().isEmpty())
    }
}
