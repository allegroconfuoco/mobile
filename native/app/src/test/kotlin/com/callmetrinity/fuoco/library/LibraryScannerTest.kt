package com.callmetrinity.fuoco.library

import com.callmetrinity.fuoco.data.TrackRegistry
import com.callmetrinity.fuoco.memoryDatabase
import com.callmetrinity.fuoco.playlists.PlaylistsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryScannerTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val database = memoryDatabase()
    private val queries = database.libraryQueries
    private val phone = FakePhone()
    private val registry = TrackRegistry(database)
    private val covers by lazy { CoverStore(temporary.root.resolve("covers")) }
    private val scanner by lazy { LibraryScanner(database, phone, covers, registry, Dispatchers.IO) }

    private class FakePhone : AudioFiles {
        val files = mutableListOf<AudioFile>()
        val tags = mutableMapOf<String, ParsedTags>()
        val reads = mutableListOf<String>()

        fun put(id: String, name: String = "$id.mp3", modifiedAt: Long = 1, tags: ParsedTags = ParsedTags()) {
            files.removeAll { it.id == id }
            files += AudioFile(id, name, "/storage/emulated/0/Music/$name", 1000, modifiedAt)
            this.tags[id] = tags
        }

        override fun list() = files.toList()
        override fun readTags(id: String): ParsedTags {
            synchronized(reads) { reads += id }
            return tags[id] ?: error("illisible")
        }
    }

    private fun scan() = runBlocking { scanner.scan() }
    private fun rows() = queries.allTracks().executeAsList().associateBy { it.id }
    private fun cover(vararg bytes: Byte) = Picture("image/jpeg", bytes)

    @Test
    fun `lit les tags une seule fois tant que le fichier ne change pas`() {
        phone.put("a", tags = ParsedTags(title = "Titre", artist = "Artiste"))
        phone.put("b")
        scan()
        scan()
        assertEquals(listOf("a", "b"), phone.reads.sorted())
        assertEquals("Titre", rows()["a"]?.title)
        assertEquals("b", rows()["b"]?.title)
    }

    @Test
    fun `un fichier retagge est relu et garde sa date d'ajout`() {
        phone.put("a", tags = ParsedTags(title = "Avant"))
        scan()
        val addedAt = rows()["a"]?.first_seen_at
        phone.put("a", modifiedAt = 2, tags = ParsedTags(title = "Après"))
        scan()
        assertEquals("Après", rows()["a"]?.title)
        assertEquals(addedAt, rows()["a"]?.first_seen_at)
    }

    @Test
    fun `un fichier disparu quitte la bibliotheque`() {
        phone.put("a")
        phone.put("b")
        scan()
        phone.files.removeAll { it.id == "a" }
        scan()
        assertEquals(setOf("b"), rows().keys)
    }

    @Test
    fun `un fichier illisible n'empeche pas les autres`() {
        phone.put("a")
        phone.tags.remove("a")
        phone.put("b", tags = ParsedTags(title = "B"))
        scan()
        assertEquals("a", rows()["a"]?.title)
        assertEquals("B", rows()["b"]?.title)
    }

    @Test
    fun `un scan interrompu reprend les tags manquants`() {
        phone.put("a", tags = ParsedTags(title = "Titre"))
        val interrupted = object : AudioFiles by phone {
            override fun readTags(id: String) = throw OutOfMemoryError("arrêt simulé")
        }
        runCatching {
            runBlocking { LibraryScanner(database, interrupted, covers, registry, Dispatchers.IO).scan() }
        }
        assertEquals("a", rows()["a"]?.title)
        scan()
        assertEquals("Titre", rows()["a"]?.title)
    }

    @Test
    fun `les pochettes identiques sont partagees et les inutiles supprimees`() {
        phone.put("a", tags = ParsedTags(picture = cover(1, 2)))
        phone.put("b", tags = ParsedTags(picture = cover(1, 2)))
        scan()
        val first = rows()["a"]?.artwork_uri
        assertEquals(first, rows()["b"]?.artwork_uri)
        assertEquals(2, covers.size())

        for (id in listOf("a", "b")) phone.put(id, modifiedAt = 2, tags = ParsedTags(picture = cover(3)))
        scan()
        assertNotEquals(first, rows()["a"]?.artwork_uri)
        assertEquals(1, covers.size())
    }

    @Test
    fun `une pochette effacee par Android est extraite a nouveau`() {
        phone.put("a", tags = ParsedTags(picture = cover(1)))
        scan()
        covers.clear()
        scan()
        assertTrue(covers.exists(rows()["a"]!!.artwork_uri!!))
    }

    @Test
    fun `le choix d'inclusion d'un dossier survit au scan`() {
        phone.files += AudioFile("r", "r.mp3", "/storage/emulated/0/Ringtones/r.mp3", null, 1)
        phone.put("a")
        scan()
        fun prefs() = queries.folderPrefs().executeAsList().associate { it.folder to it.included }
        assertEquals(0L, prefs()["/storage/emulated/0/Ringtones"])
        assertEquals(1L, prefs()["/storage/emulated/0/Music"])
        queries.setFolderPref("/storage/emulated/0/Ringtones", 1)
        phone.files += AudioFile("r2", "r2.mp3", "/storage/emulated/0/Ringtones/r2.mp3", null, 1)
        scan()
        assertEquals(1L, prefs()["/storage/emulated/0/Ringtones"])
    }

    @Test
    fun `une playlist retrouve ses fichiers quand leurs identifiants changent`() = runBlocking {
        val playlists = PlaylistsRepository(database, registry, this, Dispatchers.IO)
        phone.put("ancien", tags = ParsedTags(title = "Jóga", artist = "Björk"))
        scanner.scan()
        val id = playlists.create("Route", listOf("ancien"))
        phone.files.clear()
        scanner.scan()
        phone.put("nouveau", tags = ParsedTags(title = "Joga", artist = "BJÖRK"))
        scanner.scan()
        assertEquals("nouveau", playlists.entries(id).first().single().localId)
        coroutineContext[kotlinx.coroutines.Job]?.children?.forEach { it.cancel(CancellationException()) }
        Unit
    }

    @Test
    fun `sans tag le registre n'invente pas de rapprochement`() {
        queries.insertTrack("a", "a.mp3", "a", "", 1)
        database.playlistsQueries.insertRegistry("s", null, "autre", null, "autre")
        registry.relink()
        assertNull(database.playlistsQueries.sharedIdForLocal("a").executeAsOneOrNull())
    }
}
