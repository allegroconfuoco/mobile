package com.callmetrinity.fuoco.account

import com.callmetrinity.fuoco.data.TrackRegistry
import com.callmetrinity.fuoco.history.Play
import com.callmetrinity.fuoco.history.PlaysRepository
import com.callmetrinity.fuoco.memoryDatabase
import com.callmetrinity.fuoco.playlists.PlaylistsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SynchronizerTest {
    private val server = FakeServer()
    private val scope = CoroutineScope(Dispatchers.Default)

    /** Un téléphone : [files] associe l'identifiant local du fichier à son titre. */
    private inner class Phone(private val files: Map<String, String>, url: String = server.url) {
        val database = memoryDatabase()
        val registry = TrackRegistry(database)
        val playlists = PlaylistsRepository(database, registry, scope)
        val plays = PlaysRepository(database, registry)
        val account = Account(database, Api(url), MemorySessionStore(), scope)
        val sync = Synchronizer(database, registry, Api(url), account, scope)

        init {
            for ((id, title) in files) {
                database.libraryQueries.insertTrack(id, "$id.mp3", title, "", 1)
                database.libraryQueries.updateTags(title, "Artiste", null, null, null, null, null, 1, id)
            }
        }

        suspend fun connect() = apply {
            account.signIn("moi", "motdepasse")
            assertEquals(SyncResult.Done, sync.sync())
        }

        fun names() = database.playlistsQueries.livePlaylists().executeAsList().map { it.name }
        suspend fun content(id: String) = playlists.entries(id).first().map { it.localId }

        suspend fun listen(trackId: String, playedMs: Long = 60_000, id: String = "0190c7a0-0000-7000-8000-00000000000$trackId") =
            plays.record(Play(id, trackId, files.getValue(trackId), "Artiste", null, 1_000, playedMs, 200_000, false, true, "library"))
    }

    @After
    fun stop() {
        scope.cancel()
        server.close()
    }

    @Test
    fun `une playlist passe d'un telephone a l'autre et y retrouve ses fichiers`() = runBlocking {
        val a = Phone(mapOf("1" to "Été", "2" to "Hiver", "3" to "Absent"))
        val id = a.playlists.create("Route", listOf("2", "1", "3"))
        a.connect()
        val b = Phone(mapOf("81" to "ete", "82" to "Hiver")).connect()
        assertEquals(listOf("82", "81", null), b.content(id))

        b.playlists.rename(id, "Autoroute")
        b.playlists.remove(id, listOf(b.playlists.entries(id).first()[0].sharedId))
        b.sync.sync()
        a.sync.sync()
        assertEquals(listOf("Autoroute"), a.names())
        assertEquals(listOf("1", "3"), a.content(id))

        a.playlists.delete(id)
        a.sync.sync()
        b.sync.sync()
        assertTrue(b.names().isEmpty())
    }

    @Test
    fun `hors ligne, rien n'est perdu`() = runBlocking {
        val phone = Phone(mapOf("1" to "Été")).connect()
        phone.playlists.create("Route", listOf("1"))
        server.failure = 500 to ""
        assertEquals(SyncResult.Failed, phone.sync.sync())
        server.failure = null
        assertEquals(SyncResult.Done, phone.sync.sync())
        assertEquals(0L, phone.database.syncQueries.pendingEdits().executeAsOne())
        assertEquals(listOf("Route"), Phone(emptyMap()).connect().names())
    }

    @Test
    fun `sans serveur, la synchro se dit hors ligne`() = runBlocking {
        val phone = Phone(emptyMap())
        assertEquals(SyncResult.SignedOut, phone.sync.sync())
        phone.connect()
        server.close()
        assertEquals(SyncResult.Offline, phone.sync.sync())
        assertEquals(SyncResult.Offline, phone.sync.status.value.last)
        assertTrue(phone.sync.status.value.syncedAt != null)
    }

    @Test
    fun `une modification faite pendant l'envoi repart au passage suivant`() = runBlocking {
        val phone = Phone(mapOf("1" to "Été")).connect()
        val id = phone.playlists.create("Route")
        Thread.sleep(5)
        server.beforeAnswer = { runBlocking { phone.playlists.rename(id, "Pendant") } }
        phone.sync.sync()
        server.beforeAnswer = {}
        assertEquals(listOf("Pendant"), phone.names())
        phone.sync.sync()
        assertEquals(listOf("Pendant"), Phone(emptyMap()).connect().names())
    }

    @Test
    fun `apres une reinstallation, ecouter avant de se connecter ne casse pas les playlists`() = runBlocking {
        val before = Phone(mapOf("1" to "Été", "2" to "Hiver"))
        val id = before.playlists.create("Route", listOf("1", "2"))
        before.listen("1")
        before.connect()

        val after = Phone(mapOf("51" to "Été", "52" to "Hiver"))
        after.listen("51", id = "0190c7a0-0000-7000-8000-0000000000aa")
        val own = after.playlists.create("Neuve", listOf("51", "52"))
        after.connect()
        assertEquals(listOf("51", "52"), after.content(id))
        assertEquals(listOf("51", "52"), after.content(own))
        // Les deux écoutes comptent pour un seul et même titre.
        val totals = after.database.playsQueries.totals(0).executeAsOne()
        assertEquals(2L, totals.plays)
        assertEquals(1L, totals.unique_tracks)
        assertEquals(setOf("Route", "Neuve"), Phone(emptyMap()).connect().names().toSet())
    }

    @Test
    fun `les ecoutes et leurs suppressions circulent`() = runBlocking {
        val a = Phone(mapOf("1" to "Été")).connect()
        a.listen("1", playedMs = 30_000)
        a.sync.sync()
        a.listen("1", playedMs = 90_000)
        a.sync.sync()
        val b = Phone(mapOf("9" to "Été")).connect()
        val play = b.plays.history("ete", 0, 10).first().single()
        assertEquals("9", play.trackId)
        assertEquals(90_000L, play.playedMs)
        b.plays.delete(play.id)
        b.sync.sync()
        a.sync.sync()
        assertTrue(a.plays.history("", 0, 10).first().isEmpty())
    }

    @Test
    fun `une modification declenche la synchro toute seule`() = runBlocking {
        val phone = Phone(mapOf("1" to "Été"))
        phone.sync.start()
        phone.account.signIn("moi", "motdepasse")
        withTimeout(5_000) { phone.sync.status.first { it.last == SyncResult.Done } }
        phone.playlists.create("Route", listOf("1"))
        withTimeout(10_000) { while (phone.database.syncQueries.pendingEdits().executeAsOne() > 0) kotlinx.coroutines.delay(50) }
        // Et ne tourne pas en boucle ensuite.
        val count = server.requests.size
        Thread.sleep(3_500)
        assertEquals(count, server.requests.size)
    }
}
