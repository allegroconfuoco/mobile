package com.callmetrinity.fuoco.loudness

import java.io.File
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LoudnessTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** Des sons de 1 kHz à la suite : (volume en dBFS, secondes). */
    private fun measure(vararg tones: Pair<Double, Int>, rate: Int = 48_000, channels: Int = 2): Loudness {
        val meter = LoudnessMeter(rate, channels)
        for ((level, seconds) in tones) {
            val amplitude = 10.0.pow(level / 20)
            // Par blocs d'une taille qui ne tombe pas juste, comme ceux d'un décodeur.
            for (block in (0 until seconds * rate).chunked(1_152)) {
                val values = block.flatMap { i -> List(channels) { (sin(2 * PI * 1_000 * i / rate) * amplitude).toFloat() } }
                meter.add(values.toFloatArray(), block.size)
            }
        }
        return meter.result()
    }

    /** Les cas 1 à 4 du document EBU Tech 3341, à 0,1 près comme il le demande. */
    @Test
    fun `la mesure suit la norme`() {
        for (rate in listOf(44_100, 48_000, 96_000)) assertEquals(-23f, measure(-23.0 to 20, rate = rate).lufs, 0.1f)
        assertEquals(-33f, measure(-33.0 to 20).lufs, 0.1f)
        assertEquals(-23f, measure(-36.0 to 10, -23.0 to 60, -36.0 to 10).lufs, 0.1f)
        assertEquals(-23f, measure(-72.0 to 10, -36.0 to 10, -23.0 to 60, -36.0 to 10, -72.0 to 10).lufs, 0.1f)
    }

    @Test
    fun `des passages separes donnent la meme mesure que le morceau`() {
        val meter = LoudnessMeter(48_000, 1)
        val tone = FloatArray(48_000 * 5) { (sin(2 * PI * 1_000 * it / 48_000) * 0.1).toFloat() }
        repeat(3) {
            meter.add(tone, tone.size)
            meter.cut()
        }
        assertEquals(-20f, meter.result().lufs, 0.1f)
    }

    @Test
    fun `un fichier mono compte comme deux canaux identiques`() {
        assertEquals(-20f, measure(-20.0 to 5, channels = 1).lufs, 0.1f)
    }

    @Test
    fun `un son tres court ou silencieux ne casse rien`() {
        assertEquals(1f, LoudnessMeter(44_100, 2).result().gain, 0f)
        assertEquals(1f, measure(-200.0 to 3).gain, 0f)
    }

    @Test
    fun `les morceaux arrivent au meme volume, sans saturer`() {
        fun level(loudness: Loudness) = loudness.lufs + 20 * kotlin.math.log10(loudness.gain)
        assertEquals(Loudness.TARGET_LUFS, level(Loudness(-7f, 1f)), 0.01f)
        assertEquals(Loudness.TARGET_LUFS, level(Loudness(-20f, 0.3f)), 0.01f)
        // Calme, mais avec un passage très fort : monté seulement jusqu'à la limite.
        val spiky = Loudness(-24f, 0.6f)
        assertEquals(Loudness.HIGHEST_PEAK, spiky.peak * spiky.gain, 0.001f)
        // Déjà à la limite : laissé tel quel, pas baissé.
        assertEquals(1f, Loudness(-20f, 1f).gain, 0f)
    }

    @Test
    fun `les mesures survivent a un redemarrage, pas a un fichier abime`() {
        val file = File(folder.root, "loudness.bin")
        val store = LoudnessStore(file)
        assertTrue(store.load().isEmpty())
        store.save(mapOf("a" to LoudnessEntry(1_000, Loudness(-9.5f, 0.98f)), "b" to LoudnessEntry(0, Loudness(Float.NEGATIVE_INFINITY, 0f))))
        val read = store.load()
        assertEquals(setOf("a", "b"), read.keys)
        assertEquals(1_000, read.getValue("a").durationMs)
        assertEquals(Loudness(-9.5f, 0.98f), read.getValue("a").loudness)
        assertEquals(1f, read.getValue("b").loudness.gain, 0f)

        file.writeBytes(file.readBytes().copyOf(20))
        assertTrue(store.load().isEmpty())
    }
}
