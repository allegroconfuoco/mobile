package com.callmetrinity.fuoco.player

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val RATE = 44_100

class SoundMeterTest {
    private var nanos = 0L
    private val meter = SoundMeter { nanos }.apply { configure(RATE, 2, C.ENCODING_PCM_16BIT) }

    /** Une seconde de son stéréo. */
    private fun tone(hertz: Double, volume: Double = 0.5): ByteBuffer {
        val buffer = ByteBuffer.allocate(RATE * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until RATE) {
            val sample = (sin(2 * PI * hertz * i / RATE) * volume * 32_767).toInt().toShort()
            buffer.putShort(sample).putShort(sample)
        }
        buffer.flip()
        return buffer
    }

    private fun levels() = FloatArray(SoundMeter.BANDS) { -1f }.also(meter::read).toList()

    private fun levelsAt(seconds: Double): List<Float> {
        meter.onHeard((seconds * 1_000_000).toLong())
        return levels()
    }

    private val silence = List(SoundMeter.BANDS) { 0f }

    @Test
    fun `les graves et les aigus sont separes, a l'instant ou on les entend`() {
        meter.add(tone(60.0), 0)
        meter.add(tone(10_000.0), 1_000_000)
        meter.add(tone(60.0, volume = 0.0), 2_000_000)

        val low = levelsAt(0.8)
        assertTrue("$low", low.first() > 0.8f && low.last() < 0.05f)
        val high = levelsAt(1.8)
        assertTrue("$high", high.first() < 0.05f && high.last() > 0.8f)
        val silent = levelsAt(2.8)
        assertTrue("$silent", silent.all { it < 0.05f })
    }

    @Test
    fun `chaque note allume sa bande, des graves aux aigus`() {
        val loudest = listOf(50.0, 130.0, 340.0, 880.0, 2_300.0, 5_900.0, 11_000.0).mapIndexed { i, hertz ->
            meter.add(tone(hertz), i * 1_000_000L)
            val levels = levelsAt(i + 0.8)
            levels.indexOf(levels.max())
        }
        assertEquals(listOf(0, 2, 4, 6, 8, 10, 11), loudest)
    }

    @Test
    fun `un morceau calme atteint les memes niveaux qu'un morceau fort`() {
        meter.add(tone(60.0, volume = 0.05), 0)
        assertTrue(levelsAt(0.9).first() > 0.8f)
    }

    @Test
    fun `la position avance entre deux nouvelles du lecteur`() {
        meter.add(tone(60.0, volume = 0.0), 0)
        meter.add(tone(60.0), 1_000_000)
        meter.onHeard(900_000)
        assertTrue(levels().first() < 0.05f)
        nanos += 600_000_000
        assertTrue(levels().first() > 0.8f)
    }

    @Test
    fun `rien n'est lu en avance, ni apres un saut, ni dans un format compresse`() {
        assertEquals(silence, levels())
        meter.add(tone(60.0), 5_000_000)
        assertEquals(silence, levelsAt(1.0))
        meter.clear()
        assertEquals(silence, levelsAt(6.0))
        meter.configure(RATE, 2, C.ENCODING_AC3)
        meter.add(tone(60.0), 6_000_000)
        assertEquals(silence, levelsAt(7.0))
    }

    @Test
    fun `toutes les frequences d'echantillonnage passent`() {
        for (rate in listOf(8_000, 22_050, 48_000, 192_000)) {
            meter.clear()
            meter.configure(rate, 2, C.ENCODING_PCM_16BIT)
            meter.add(tone(1_000.0), 0)
            meter.onHeard(Long.MAX_VALUE / 2)
            assertTrue("$rate", levels().any { it > 0.8f } && levels().all { it in 0f..1f })
        }
    }

    @Test
    fun `mesurer ne consomme pas le son`() {
        val buffer = tone(60.0)
        meter.add(buffer, 0)
        assertEquals(RATE * 4, buffer.remaining())
    }

    @Test
    fun `les autres formats sans compression donnent le meme niveau`() {
        val formats = listOf(C.ENCODING_PCM_24BIT to 3, C.ENCODING_PCM_32BIT to 4, C.ENCODING_PCM_FLOAT to 4)
        for ((encoding, bytes) in formats) {
            meter.clear()
            meter.configure(RATE, 1, encoding)
            val buffer = ByteBuffer.allocate(RATE * bytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until RATE) {
                val value = sin(2 * PI * 60 * i / RATE) * 0.5
                when (encoding) {
                    C.ENCODING_PCM_24BIT -> {
                        val sample = (value * 8_388_607).toInt()
                        buffer.put(sample.toByte()).put((sample shr 8).toByte()).put((sample shr 16).toByte())
                    }
                    C.ENCODING_PCM_32BIT -> buffer.putInt((value * Int.MAX_VALUE).toInt())
                    else -> buffer.putFloat(value.toFloat())
                }
            }
            buffer.flip()
            meter.add(buffer, 0)
            val levels = levelsAt(0.9)
            assertTrue("$encoding : $levels", levels.first() > 0.8f && levels.last() < 0.05f)
        }
    }
}
