package com.callmetrinity.fuoco.playlists

import com.callmetrinity.fuoco.data.TrackRegistry
import com.callmetrinity.fuoco.library.FavoritesRepository
import com.callmetrinity.fuoco.memoryDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistsRepositoryTest {
    private val database = memoryDatabase()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val playlists = PlaylistsRepository(database, TrackRegistry(database), scope, Dispatchers.IO)

    init {
        for (id in listOf("a", "b", "c")) database.libraryQueries.insertTrack(id, "$id.mp3", id, "", 1)
    }

    @After
    fun stop() = scope.cancel()

    private suspend fun content(id: String) = playlists.entries(id).first().map { it.localId }

    @Test
    fun `ajoute en fin, sans doublon`() = runBlocking {
        val id = playlists.create(" Route ", listOf("a", "b"))
        playlists.add(id, listOf("b", "c", "a"))
        assertEquals(listOf("a", "b", "c"), content(id))
        val playlist = playlists.playlists.first { it?.singleOrNull()?.trackCount == 3 }!!.single()
        assertEquals("Route", playlist.name)
        assertEquals(setOf(id), playlists.idsContaining("b"))
    }

    @Test
    fun `retire, reordonne puis remet un titre a la fin`() = runBlocking {
        val id = playlists.create("P", listOf("a", "b", "c"))
        val shared = playlists.entries(id).first().map { it.sharedId }
        playlists.remove(id, listOf(shared[0]))
        playlists.reorder(id, listOf(shared[2], shared[1]))
        assertEquals(listOf("c", "b"), content(id))
        playlists.add(id, listOf("a"))
        assertEquals(listOf("c", "b", "a"), content(id))
    }

    @Test
    fun `une playlist supprimee disparait mais laisse une trace a synchroniser`() = runBlocking {
        val id = playlists.create("P", listOf("a"))
        playlists.delete(id)
        assertTrue(playlists.playlists.first { it != null && it.isEmpty() }!!.isEmpty())
        assertTrue(content(id).isEmpty())
        val rows = database.playlistsQueries.playlistTrackRows(
            id, database.playlistsQueries.sharedIdForLocal("a").executeAsOne(),
        ).executeAsList()
        assertTrue(rows.single().deleted_at != null)
    }

    @Test
    fun `les favoris gardent l'ordre du lot, le dernier ajoute en tete`() = runBlocking {
        val favorites = FavoritesRepository(database, scope, Dispatchers.IO)
        favorites.add(listOf("a", "b"))
        assertEquals(listOf("a", "b"), favorites.ids.first { it.size == 2 }.toList())
        Thread.sleep(2)
        favorites.add(listOf("c", "a"))
        assertEquals(listOf("c", "a", "b"), favorites.ids.first { it.size == 3 }.toList())
        favorites.remove(listOf("a", "c"))
        assertEquals(listOf("b"), favorites.ids.first { it.size == 1 }.toList())
    }
}
