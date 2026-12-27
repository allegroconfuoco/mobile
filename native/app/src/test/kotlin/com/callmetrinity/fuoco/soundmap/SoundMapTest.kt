package com.callmetrinity.fuoco.soundmap

import com.callmetrinity.fuoco.track
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SoundMapTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val random = Random(3)

    /** Un morceau d'une famille : mêmes mesures et même empreinte, à un peu de bruit près. */
    private fun print(family: Int) = SoundPrint(
        FloatArray(PROFILE_SIZE) { sin(1f + family * 7 + it) * 5 + random.nextFloat() },
        FloatArray(Yamnet.EMBEDDING_SIZE) { maxOf(0f, sin(family * 3f + it)) + 0.3f * random.nextFloat() },
    )

    private fun map(prints: List<SoundPrint>, artist: (Int) -> String? = { "Artiste $it" }): SoundMap {
        val tracks = prints.indices.map { track("titre $it", artist(it)) }
        return buildSoundMap(tracks, prints, Similarity(prints, tracks.map { leadArtist(it.artist) }))
    }

    @Test
    fun `une famille se retrouve voisine et regroupee`() {
        val map = map(List(90) { print(it % 3) })
        for ((i, point) in map.points.withIndex()) {
            assertTrue(point.neighbors.take(10).all { it % 3 == i % 3 })
            assertEquals(MAP_NEIGHBORS, point.neighbors.size)
        }
        fun distance(a: MapPoint, b: MapPoint) = hypot(a.x - b.x, a.y - b.y)
        val inside = map.points.indices.map { i -> map.points.indices.filter { it % 3 == i % 3 }.map { distance(map.points[i], map.points[it]) }.average() }.average()
        val across = map.points.indices.map { i -> map.points.indices.filter { it % 3 != i % 3 }.map { distance(map.points[i], map.points[it]) }.average() }.average()
        assertTrue("$inside et $across", inside * 1.5 < across)
    }

    @Test
    fun `la carte tient dans son cadre, sans braises superposees, et ne change pas d'une fois sur l'autre`() {
        val prints = List(200) { print(it % 7) }
        val map = map(prints)
        val again = map(prints)
        for ((i, point) in map.points.withIndex()) {
            assertTrue(point.x in 0f..1f && point.y in 0f..1f)
            assertEquals(point.x, again.points[i].x, 0f)
            assertEquals(point.y, again.points[i].y, 0f)
        }
        val gap = 1 / sqrt(200f)
        val stuck = map.points.indices.count { i ->
            map.points.indices.any { it != i && hypot(map.points[i].x - map.points[it].x, map.points[i].y - map.points[it].y) < gap * 0.3f }
        }
        assertTrue("$stuck braises trop proches", stuck < 10)
    }

    @Test
    fun `une bibliotheque minuscule a aussi sa carte`() {
        for (size in 0..3) {
            val map = map(List(size) { print(it) })
            assertEquals(size, map.points.size)
            assertTrue(map.points.all { it.x.isFinite() && it.y.isFinite() && it.neighbors.size == size - 1 })
        }
        // Le même fichier en trois exemplaires.
        val same = print(0)
        assertTrue(map(List(3) { same }).points.all { it.x.isFinite() && it.y.isFinite() })
    }

    @Test
    fun `un artiste regroupe donne un repere, un artiste eparpille non`() {
        val map = map(List(60) { print(it % 3) }) { if (it % 3 == 0) "Îlot feat. Invité $it" else if (it % 3 == 1 && it < 9) "Rare" else "Partout $it" }
        assertEquals(listOf("Îlot"), map.landmarks.map { it.name })
    }

    @Test
    fun `les resultats se relisent, sans les echecs`() {
        val file = File(folder.root, "carte.bin")
        val store = SoundStore(file)
        assertTrue(store.load().isEmpty())
        val print = print(1)
        store.save(mapOf("content://a" to SoundEntry(1_000, print), "content://b" to SoundEntry(2_000, null)))
        val read = store.load()
        assertEquals(setOf("content://a"), read.keys)
        assertEquals(1_000L, read.getValue("content://a").durationMs)
        assertArrayEquals(print.profile, read.getValue("content://a").print!!.profile, 0f)
        assertArrayEquals(print.embedding, read.getValue("content://a").print!!.embedding, 0f)

        file.writeBytes(file.readBytes().copyOf(500))
        assertTrue(store.load().isEmpty())
    }

    @Test
    fun `changer de frequence garde les notes et retire ce qui ne passe plus`() {
        fun tone(hertz: Double) = Excerpt(FloatArray(44_100) { sin(2 * PI * hertz * it / 44_100).toFloat() }, 44_100)
        fun level(samples: FloatArray) = samples.drop(100).dropLast(100).maxOf { abs(it) }
        val low = resample(tone(1_000.0), 16_000)
        assertEquals(16_000, low.size)
        for (i in 100 until 15_900) assertEquals(sin(2 * PI * 1_000 * i / 16_000), low[i].toDouble(), 0.02)
        assertTrue(level(resample(tone(12_000.0), 16_000)) < 0.02f)
    }
}
