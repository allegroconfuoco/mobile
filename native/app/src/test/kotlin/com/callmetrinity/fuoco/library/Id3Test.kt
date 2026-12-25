package com.callmetrinity.fuoco.library

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class Id3Test {
    @Test
    fun `lit les champs v2_3 dans chaque encodage`() {
        val tags = parse(
            3,
            frame("TIT2", byteArrayOf(0) + "Été".toByteArray(Charsets.ISO_8859_1)),
            frame("TPE1", byteArrayOf(1, 0xFF.toByte(), 0xFE.toByte()) + "Björk".toByteArray(Charsets.UTF_16LE)),
            frame("TALB", byteArrayOf(1, 0xFE.toByte(), 0xFF.toByte()) + "Début 🎵".toByteArray(Charsets.UTF_16BE)),
            frame("TPE2", byteArrayOf(3) + "Divers".toByteArray()),
            frame("TRCK", byteArrayOf(0) + "3/12".toByteArray()),
            frame("TPOS", byteArrayOf(0) + "2".toByteArray()),
        )
        assertEquals(ParsedTags("Été", "Björk", "Début 🎵", "Divers", 3, 2), tags)
    }

    @Test
    fun `lit les frames courtes v2_2`() {
        val body = "TT2".toByteArray() + byteArrayOf(0, 0, 5, 0) + "Titr".toByteArray()
        assertEquals("Titr", Id3.parseV2(header(2, body.size), body).title)
    }

    @Test
    fun `v2_4 utilise des tailles synchsafe et saute l'indicateur de longueur`() {
        val text = byteArrayOf(3) + "a".repeat(200).toByteArray()
        val data = byteArrayOf(0, 0, 1, 73) + text
        val body = "TIT2".toByteArray() + syncsafe(data.size) + byteArrayOf(0, 1) + data
        assertEquals("a".repeat(200), Id3.parseV2(header(4, body.size), body).title)
    }

    @Test
    fun `garde la premiere valeur d'un champ multiple`() {
        assertEquals("A", parse(3, frame("TPE1", byteArrayOf(0) + "A\u0000B".toByteArray())).artist)
    }

    @Test
    fun `la pochette avant l'emporte sur les autres images`() {
        val picture = parse(3, apic(type = 0, 1, 2), apic(type = 3, 7, 8, 9), apic(type = 4, 5)).picture!!
        assertEquals("image/png", picture.mime)
        assertArrayEquals(byteArrayOf(7, 8, 9), picture.data)
    }

    @Test
    fun `un tag abime ne leve pas d'erreur`() {
        val truncated = "TIT2".toByteArray() + byteArrayOf(0, 0, 127, 127, 0, 0, 0) + "X".toByteArray()
        assertEquals(ParsedTags(), Id3.parseV2(header(3, truncated.size), truncated))
        assertEquals(ParsedTags(), Id3.parseV2(header(3, 0), ByteArray(0)))
        assertEquals(ParsedTags(), Id3.parseV2(header(3, 2, flags = 0x40), ByteArray(2)))
        assertNull(parse(3, frame("APIC", byteArrayOf(0, 1, 2, 3, 4, 5))).picture)
        assertFalse(Id3.hasV2(ByteArray(0)))
    }

    @Test
    fun `des octets au hasard ne levent jamais d'erreur`() {
        val random = kotlin.random.Random(42)
        repeat(20_000) {
            val body = random.nextBytes(random.nextInt(80))
            val ids = listOf("TIT2", "APIC", "TRCK", "PIC", "TT2")
            val start = ids.random(random).toByteArray() + byteArrayOf(0, 0, 0, random.nextInt(40).toByte(), 0, 0)
            val data = start + body
            Id3.parseV2(header(random.nextInt(2, 5), data.size, flags = random.nextInt(256)), data)
        }
    }

    @Test
    fun `v1 complete v2`() {
        val block = ByteArray(128)
        "TAG".toByteArray().copyInto(block)
        "Vieux titre".toByteArray().copyInto(block, 3)
        "Artiste   ".toByteArray().copyInto(block, 33)
        val v1 = Id3.parseV1(block)!!
        assertEquals("Artiste", v1.artist)
        assertNull(v1.album)
        assertEquals("Neuf", ParsedTags(title = "Neuf").orElse(v1).title)
        assertNull(Id3.parseV1(ByteArray(128)))
        assertNull(Id3.parseV1(ByteArray(10)))
    }

    private fun parse(version: Int, vararg frames: ByteArray): ParsedTags {
        val body = frames.fold(ByteArray(0)) { all, frame -> all + frame } + ByteArray(20)
        return Id3.parseV2(header(version, body.size), body)
    }

    private fun header(version: Int, size: Int, flags: Int = 0) =
        "ID3".toByteArray() + byteArrayOf(version.toByte(), 0, flags.toByte()) + syncsafe(size)

    private fun frame(id: String, data: ByteArray) =
        id.toByteArray() + byteArrayOf(0, 0, (data.size shr 8).toByte(), data.size.toByte(), 0, 0) + data

    private fun apic(type: Int, vararg image: Byte) =
        frame("APIC", byteArrayOf(0) + "image/png".toByteArray() + byteArrayOf(0, type.toByte(), 0) + image)

    private fun syncsafe(size: Int) = byteArrayOf(
        (size shr 21 and 0x7F).toByte(), (size shr 14 and 0x7F).toByte(),
        (size shr 7 and 0x7F).toByte(), (size and 0x7F).toByte(),
    )
}
