package com.callmetrinity.fuoco.player

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val RATE = 1_000

class LevelerTest {
    private val gains = mutableMapOf("fort" to 0.5f, "faible" to 2f)
    private val leveler = Leveler { gains.getValue(it) }

    private fun buffer(bytes: Int, fill: ByteBuffer.() -> Unit): ByteBuffer =
        ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN).apply(fill).apply { flip() }

    private fun shorts(vararg values: Int) = buffer(values.size * 2) { values.forEach { putShort(it.toShort()) } }
    private fun ByteBuffer.shorts() = List(remaining() / 2) { getShort().toInt() }

    @Test
    fun `chaque morceau prend sa correction des son premier son, sans toucher a l'original`() {
        leveler.configure("fort", RATE, 2, C.ENCODING_PCM_16BIT)
        val input = shorts(1_000, -2_000)
        assertEquals(listOf(500, -1_000), leveler.scale(input).shorts())
        assertEquals(4, input.remaining())
        leveler.configure("faible", RATE, 2, C.ENCODING_PCM_16BIT)
        assertEquals(listOf(2_000, -4_000), leveler.scale(shorts(1_000, -2_000)).shorts())
        // Trop fort : arrêté à la limite plutôt que de passer de l'autre côté.
        assertEquals(listOf(32_767, -32_768), leveler.scale(shorts(30_000, -30_000)).shorts())
    }

    @Test
    fun `tous les formats sont corriges pareil`() {
        leveler.configure("fort", RATE, 1, C.ENCODING_PCM_FLOAT)
        assertEquals(-0.4f, leveler.scale(buffer(4) { putFloat(-0.8f) }).getFloat(), 1e-6f)
        leveler.configure("fort", RATE, 1, C.ENCODING_PCM_32BIT)
        assertEquals(-500_000_000, leveler.scale(buffer(4) { putInt(-1_000_000_000) }).getInt())
        leveler.configure("fort", RATE, 1, C.ENCODING_PCM_24BIT)
        for (value in listOf(-2_000_000, 2_000_000, -2, 70_000)) {
            val out = leveler.scale(buffer(3) { putShort(value.toShort()).put((value shr 16).toByte()) })
            assertEquals(value / 2, (out.getShort().toInt() and 0xFFFF) or (out.get().toInt() shl 16))
        }
    }

    @Test
    fun `mesure pendant qu'il joue, un morceau rejoint sa correction en douceur`() {
        leveler.configure("fort", RATE, 1, C.ENCODING_PCM_16BIT)
        leveler.scale(shorts(10_000))
        gains["fort"] = 0.25f
        val second = leveler.scale(shorts(*IntArray(RATE) { 10_000 })).shorts()
        assertTrue(second.zipWithNext().all { (a, b) -> a - b in 0..10 })
        assertTrue("${second.first()} ${second.last()}", second.first() > 4_980 && second.last() in 2_500..3_100)
        repeat(8) { leveler.scale(shorts(*IntArray(RATE) { 10_000 })) }
        assertEquals(0.25f, leveler.gain, 0f)
    }

    @Test
    fun `un son non decode ou sans morceau connu passe tel quel`() {
        leveler.configure("fort", RATE, 2, C.ENCODING_AC3)
        assertFalse(leveler.canScale)
        leveler.configure(null, RATE, 2, C.ENCODING_PCM_16BIT)
        assertFalse(leveler.canScale)
    }
}
