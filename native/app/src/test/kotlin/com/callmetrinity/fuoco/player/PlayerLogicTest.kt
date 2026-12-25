package com.callmetrinity.fuoco.player

import com.callmetrinity.fuoco.data.Settings
import com.callmetrinity.fuoco.data.uuid7
import com.callmetrinity.fuoco.history.Play
import com.callmetrinity.fuoco.memoryDatabase
import com.callmetrinity.fuoco.track
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLogicTest {
    // Mélange

    @Test
    fun `le melange garde le debut et n'oublie personne`() {
        repeat(200) {
            val order = shuffledOrder(10, 3)
            assertEquals(listOf(0, 1, 2, 3), order.take(4))
            assertEquals((0..9).toList(), order.sorted())
        }
        assertEquals(listOf(0), shuffledOrder(1, 0))
    }

    @Test
    fun `l'ordre d'origine revient, ajouts en fin et doublons gardes`() {
        val current = listOf("c", "a", "nouveau", "b", "a")
        val order = restoredOrder(current, listOf("a", "b", "retiré", "c", "a"))
        assertEquals(listOf("a", "b", "c", "a", "nouveau"), order.map(current::get))
        assertEquals(current.indices.toList(), order.sorted())
    }

    @Test
    fun `voisins selon la repetition`() {
        val state = PlayerState(queue = listOf(track("a"), track("b")), index = 1)
        assertNull(state.neighbor(1))
        assertEquals(0, state.neighbor(-1))
        assertEquals(0, state.copy(repeat = Repeat.Queue).neighbor(1))
        assertNull(PlayerState(queue = listOf(track("a")), repeat = Repeat.Queue).neighbor(1))
    }

    // Écoutes

    private val saved = mutableListOf<Play>()
    private var ids = 0
    private val recorder = PlayRecorder(now = { 42 }, newId = { "id${ids++}" }) { saved += it }

    @Test
    fun `pause puis reprise forment une seule ecoute`() {
        recorder.context = "album"
        recorder.onTrackChanged(track("a", durationMs = 100_000))
        recorder.onPlayed(20_000)
        recorder.onPause()
        recorder.onPlayed(75_000)
        recorder.onQueueEnded()
        recorder.onPause()
        assertEquals(listOf("id0", "id0"), saved.map { it.id })
        assertTrue(saved[0].skipped && !saved[0].completed)
        assertTrue(!saved[1].skipped && saved[1].completed)
        assertEquals("album", saved[1].context)
        assertEquals(95_000, saved[1].playedMs)
    }

    @Test
    fun `moins de cinq secondes ne comptent pas`() {
        recorder.onTrackChanged(track("a"))
        recorder.onPlayed(4_999)
        recorder.onTrackChanged(track("b"))
        recorder.onPlayed(5_000)
        recorder.onTrackChanged(null)
        assertEquals(listOf("b"), saved.map { it.title })
    }

    // Reprise

    private val settings = Settings(memoryDatabase())
    private val session = PlaybackSession(settings)
    private val library = listOf(track("a", id = "a"), track("b", id = "b"), track("c", id = "c")).associateBy { it.id }

    @Test
    fun `lit la session ecrite par l'app React Native`() {
        settings[Settings.SESSION] = """{"trackIds":["a","b","c"],"index":1,"positionMs":61234.5,"updatedAt":10}"""
        settings[Settings.SOURCE] = """{"kind":"playlist","id":"p1","name":"Route"}"""
        val restored = session.restore(library)!!
        assertEquals("b", restored.tracks[restored.index].id)
        assertEquals(61234, restored.positionMs)
        assertEquals(QueueSource.Playlist("p1", "Route"), session.source)
        settings[Settings.SOURCE] = """{"kind":"favorites"}"""
        assertEquals(QueueSource.Favorites, session.source)
    }

    @Test
    fun `la position la plus recente l'emporte`() {
        session.saveQueue(listOf("a", "b", "c"), 0, 0, now = 100)
        session.savePosition(2, 9_000, now = 200)
        assertEquals(RestoredQueue(library.values.toList(), 2, 9_000), session.restore(library))
        session.saveQueue(listOf("c", "a"), 1, 5, now = 300)
        assertEquals(1, session.restore(library)!!.index)
        assertEquals(5, session.restore(library)!!.positionMs)
    }

    @Test
    fun `les fichiers disparus sont omis et l'index recale`() {
        session.saveQueue(listOf("x", "a", "y", "b"), 1, 7_000, now = 1)
        assertEquals(RestoredQueue(listOf(library["a"]!!, library["b"]!!), 0, 7_000), session.restore(library))
        session.saveQueue(listOf("a", "y", "b"), 1, 7_000, now = 2)
        assertEquals(RestoredQueue(listOf(library["a"]!!, library["b"]!!), 1, 0), session.restore(library))
        session.saveQueue(listOf("a", "y"), 1, 7_000, now = 3)
        assertEquals(0, session.restore(library)!!.index)
        session.saveQueue(listOf("x", "y"), 0, 7_000, now = 4)
        assertNull(session.restore(library))
    }

    @Test
    fun `une session illisible est ignoree`() {
        settings[Settings.SESSION] = "{oups"
        settings[Settings.SOURCE] = """{"kind":"inconnu"}"""
        assertNull(session.restore(library))
        assertNull(session.source)
    }

    @Test
    fun `les identifiants sont des UUID v7 croissants`() {
        val first = UUID.fromString(uuid7(1_000))
        val second = UUID.fromString(uuid7(2_000))
        assertEquals(7, first.version())
        assertEquals(2, first.variant())
        assertTrue(first.toString() < second.toString())
        assertEquals(1_000L, uuid7(1_000).replace("-", "").take(12).toLong(16))
    }
}
