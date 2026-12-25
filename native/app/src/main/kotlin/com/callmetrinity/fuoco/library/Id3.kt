package com.callmetrinity.fuoco.library

class Picture(val mime: String, val data: ByteArray)

data class ParsedTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val trackNo: Int? = null,
    val discNo: Int? = null,
    val picture: Picture? = null,
) {
    /** Complète les champs manquants avec ceux de [fallback]. */
    fun orElse(fallback: ParsedTags) = ParsedTags(
        title = title ?: fallback.title,
        artist = artist ?: fallback.artist,
        album = album ?: fallback.album,
        albumArtist = albumArtist ?: fallback.albumArtist,
        trackNo = trackNo ?: fallback.trackNo,
        discNo = discNo ?: fallback.discNo,
        picture = picture ?: fallback.picture,
    )
}

/**
 * Lecture des tags ID3v1, v2.2, v2.3 et v2.4.
 *
 * Écrit à la main plutôt que confié au MediaStore : celui-ci remplace un album absent par le nom
 * du dossier et décode mal certains fichiers. Un tag abîmé donne des champs vides, jamais une erreur.
 */
object Id3 {
    const val HEADER_SIZE = 10
    const val V1_SIZE = 128

    fun hasV2(header: ByteArray): Boolean =
        header.size >= HEADER_SIZE && header[0] == 'I'.code.toByte() &&
            header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte()

    fun v2BodySize(header: ByteArray): Int = syncsafe(header, 6)

    fun parseV2(header: ByteArray, body: ByteArray): ParsedTags {
        val version = header[3].toInt()
        val flags = header[5].toInt()
        val buffer = if (flags and 0x80 != 0) removeUnsynchronisation(body) else body
        val idLength = if (version == 2) 3 else 4
        val frameHeader = if (version == 2) 6 else 10

        var offset = 0
        if (flags and 0x40 != 0 && buffer.size >= 4) {
            // La taille de l'en-tête étendu s'inclut elle-même en v2.4, pas en v2.3.
            offset = when (version) {
                4 -> syncsafe(buffer, 0)
                3 -> (4 + uint32(buffer, 0)).coerceAtMost(buffer.size.toLong()).toInt()
                else -> 0
            }
        }

        var tags = ParsedTags()
        var hasFrontCover = false
        while (offset + frameHeader <= buffer.size) {
            if (buffer[offset].toInt() == 0) break
            val id = String(buffer, offset, idLength, Charsets.ISO_8859_1)
            if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) break

            val size = when (version) {
                2 -> uint24(buffer, offset + 3).toLong()
                4 -> syncsafe(buffer, offset + 4).toLong()
                else -> uint32(buffer, offset + 4)
            }
            val start = offset + frameHeader
            if (size <= 0 || start + size > buffer.size) break
            val end = start + size.toInt()
            val data = frameData(buffer, start, end, version, if (version == 2) 0 else buffer[offset + 9].toInt())

            when (id) {
                "TIT2", "TT2" -> tags = tags.copy(title = tags.title ?: text(data))
                "TPE1", "TP1" -> tags = tags.copy(artist = tags.artist ?: text(data))
                "TALB", "TAL" -> tags = tags.copy(album = tags.album ?: text(data))
                "TPE2", "TP2" -> tags = tags.copy(albumArtist = tags.albumArtist ?: text(data))
                "TRCK", "TRK" -> tags = tags.copy(trackNo = tags.trackNo ?: position(text(data)))
                "TPOS", "TPA" -> tags = tags.copy(discNo = tags.discNo ?: position(text(data)))
                "APIC", "PIC" -> if (!hasFrontCover) {
                    picture(data, legacy = id == "PIC")?.let { (picture, isFront) ->
                        tags = tags.copy(picture = picture)
                        hasFrontCover = isFront
                    }
                }
            }
            offset = end
        }
        return tags
    }

    fun parseV1(block: ByteArray): ParsedTags? {
        val start = block.size - V1_SIZE
        if (start < 0 || String(block, start, 3, Charsets.ISO_8859_1) != "TAG") return null
        fun field(from: Int) = clean(String(block, start + from, 30, Charsets.ISO_8859_1))
        return ParsedTags(title = field(3), artist = field(33), album = field(63))
    }

    private fun frameData(buffer: ByteArray, start: Int, end: Int, version: Int, flags: Int): ByteArray {
        if (version != 4) return buffer.copyOfRange(start, end)
        // v2.4 : 4 octets de taille en tête si le bit 0 est posé.
        val from = if (flags and 0x01 != 0) (start + 4).coerceAtMost(end) else start
        val data = buffer.copyOfRange(from, end)
        return if (flags and 0x02 != 0) removeUnsynchronisation(data) else data
    }

    private fun text(data: ByteArray): String? {
        if (data.isEmpty()) return null
        val charset = when (data[0].toInt()) {
            1 -> if (hasBigEndianMark(data)) Charsets.UTF_16BE else Charsets.UTF_16LE
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        return clean(String(data, 1, data.size - 1, charset))
    }

    private fun hasBigEndianMark(data: ByteArray) =
        data.size >= 3 && data[1] == 0xFE.toByte() && data[2] == 0xFF.toByte()

    /** Garde la première valeur d'un champ multiple (séparé par des NUL). */
    private fun clean(value: String): String? =
        value.replace("\uFEFF", "").substringBefore('\u0000').trim().ifEmpty { null }

    /** « 3 » ou « 3/12 » donne 3. */
    private fun position(value: String?): Int? =
        value?.let { Regex("\\d+").find(it) }?.value?.toIntOrNull()?.takeIf { it > 0 }

    private fun picture(data: ByteArray, legacy: Boolean): Pair<Picture, Boolean>? {
        if (data.size < 5) return null
        val wide = data[0].toInt() == 1 || data[0].toInt() == 2
        val mime: String
        var offset: Int
        if (legacy) {
            mime = if (String(data, 1, 3, Charsets.ISO_8859_1).uppercase() == "PNG") "image/png" else "image/jpeg"
            offset = 4
        } else {
            val mimeEnd = terminator(data, 1, wide = false)
            val declared = String(data, 1, mimeEnd - 1, Charsets.ISO_8859_1).trim()
            if (declared == "-->") return null // Lien externe, pas une image.
            mime = declared.ifEmpty { "image/jpeg" }
            offset = mimeEnd + 1
        }
        if (offset >= data.size) return null
        val isFront = data[offset].toInt() == 3
        offset = terminator(data, offset + 1, wide) + if (wide) 2 else 1
        if (offset >= data.size) return null
        return Picture(mime, data.copyOfRange(offset, data.size)) to isFront
    }

    private fun terminator(data: ByteArray, start: Int, wide: Boolean): Int {
        val zero: Byte = 0
        if (!wide) return (start until data.size).firstOrNull { data[it] == zero } ?: data.size
        return (start until data.size - 1 step 2)
            .firstOrNull { data[it] == zero && data[it + 1] == zero } ?: data.size
    }

    /** `FF 00` redevient `FF`. */
    private fun removeUnsynchronisation(data: ByteArray): ByteArray {
        val out = ByteArray(data.size)
        var length = 0
        var i = 0
        while (i < data.size) {
            out[length++] = data[i]
            if (data[i] == 0xFF.toByte() && i + 1 < data.size && data[i + 1] == 0.toByte()) i++
            i++
        }
        return out.copyOf(length)
    }

    private fun byteAt(data: ByteArray, i: Int) = data[i].toInt() and 0xFF

    private fun syncsafe(data: ByteArray, i: Int): Int =
        (byteAt(data, i) and 0x7F shl 21) or (byteAt(data, i + 1) and 0x7F shl 14) or
            (byteAt(data, i + 2) and 0x7F shl 7) or (byteAt(data, i + 3) and 0x7F)

    private fun uint24(data: ByteArray, i: Int): Int =
        (byteAt(data, i) shl 16) or (byteAt(data, i + 1) shl 8) or byteAt(data, i + 2)

    private fun uint32(data: ByteArray, i: Int): Long =
        (byteAt(data, i).toLong() shl 24) or uint24(data, i + 1).toLong()
}
