package com.callmetrinity.fuoco.soundmap

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val RATE = 44_100

class SoundProfileTest {
    /** Dix secondes de batterie et d'une note tenue. */
    private fun song(tempo: Double, hertz: Double, volume: Double = 1.0, seed: Int = 1, rate: Int = RATE): List<Excerpt> {
        val random = Random(seed)
        val samples = FloatArray(rate * 10) { i ->
            val t = i.toDouble() / rate
            val beat = t % (60 / tempo)
            val drum = (0.6 * sin(2 * PI * 60 * beat) + 0.2 * (random.nextDouble() * 2 - 1)) * exp(-14 * beat)
            (volume * (drum + 0.15 * sin(2 * PI * hertz * t))).toFloat()
        }
        return listOf(Excerpt(samples, rate))
    }

    private fun profile(excerpts: List<Excerpt>) = describe(excerpts)!!
    private val rhythmStart = PROFILE_SIZE - Trait.Dynamics.size - Trait.Rhythm.size

    /** Tempo ramené entre 80 et 160 : le double et la moitié se confondent. */
    private fun tempoOf(excerpts: List<Excerpt>): Double {
        val profile = profile(excerpts)
        val turn = atan2(profile[rhythmStart + 5], profile[rhythmStart + 4]) / (2 * PI)
        return fold(2.0.pow(turn))
    }

    private fun fold(tempo: Double): Double = 2.0.pow((log2(tempo / 80)).mod(1.0)) * 80

    @Test
    fun `le volume ne change pas le profil`() {
        val loud = profile(song(120.0, 440.0))
        val quiet = profile(song(120.0, 440.0, volume = 0.05))
        assertEquals(PROFILE_SIZE, loud.size)
        for (i in loud.indices) assertTrue("$i : ${loud[i]} et ${quiet[i]}", abs(loud[i] - quiet[i]) < 0.05f)
    }

    @Test
    fun `la frequence d'echantillonnage change peu le profil`() {
        val cd = profile(song(120.0, 440.0))
        val dvd = profile(song(120.0, 440.0, rate = 48_000))
        val other = profile(song(75.0, 3_000.0))
        fun gap(a: FloatArray, b: FloatArray) = a.indices.sumOf { abs(a[it] - b[it]).toDouble() }
        assertTrue("${gap(cd, dvd)} et ${gap(cd, other)}", gap(cd, dvd) * 2 < gap(cd, other))
    }

    @Test
    fun `le tempo est retrouve, au double ou a la moitie pres`() {
        for (tempo in listOf(65.0, 75.0, 90.0, 120.0, 140.0, 170.0)) {
            val found = tempoOf(song(tempo, 440.0))
            // Les instants mesurés sont espacés de 23 ms : quelques battements d'écart sont inévitables.
            val gap = abs(log2(found / fold(tempo))).let { minOf(it, 1 - it) }
            assertTrue("$tempo : $found", gap < log2(1.05))
        }
    }

    @Test
    fun `sans son, pas de profil`() {
        assertNull(describe(emptyList()))
        assertNull(describe(listOf(Excerpt(FloatArray(RATE * 10), RATE))))
        assertNull(describe(listOf(Excerpt(FloatArray(500) { 0.5f }, RATE))))
    }

    @Test
    fun `les morceaux semblables se retrouvent voisins`() {
        // Trois familles : lent et sombre, rapide et brillant, sans rythme.
        val songs = buildList {
            repeat(4) { add(song(80.0 + it, 200.0 + 8 * it, seed = it)) }
            repeat(4) { add(song(150.0 + it, 3_000.0 + 90 * it, seed = 10 + it)) }
            repeat(4) { k ->
                add(listOf(Excerpt(FloatArray(RATE * 10) { i -> (0.3 * sin(2 * PI * (400 + 9 * k) * i / RATE)).toFloat() }, RATE)))
            }
        }
        val similarity = Similarity(songs.map { SoundPrint(profile(it), floatArrayOf(1f)) }, List(songs.size) { null })
        for (i in songs.indices) {
            val family = similarity.nearest(i).take(3).map { it / 4 }
            assertEquals("morceau $i", List(3) { i / 4 }, family)
        }
    }

    @Test
    fun `un artiste tres present ne devient pas la norme`() {
        val others = List(6) { floatArrayOf(it.toFloat(), 10f - it) }
        val rapper = floatArrayOf(40f, -30f)
        val once = standardize(others + listOf(rapper), shares(List(6) { "artiste $it" } + "rappeur"))
        val often = standardize(others + List(90) { rapper }, shares(List(6) { "artiste $it" } + List(90) { "rappeur" }))
        for (i in others.indices) for (c in 0..1) assertEquals(once[i][c], often[i][c], 1e-3f)
    }

    @Test
    fun `les invites ne changent pas l'artiste principal`() {
        assertEquals("Mick Gordon", leadArtist("Mick Gordon & Chad Mossholder"))
        assertEquals("Elle", leadArtist("Elle feat. Lui"))
        assertEquals("Axxess", leadArtist("Axxess"))
        assertNull(leadArtist("<unknown>"))
        assertNull(leadArtist(" "))
    }
}
