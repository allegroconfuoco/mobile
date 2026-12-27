package com.callmetrinity.fuoco.loudness

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

class LoudnessEntry(val durationMs: Long, val loudness: Loudness)

/** Volumes mesurés, dans un fichier à part de la base et de la sauvegarde : ils se recalculent. */
class LoudnessStore(private val file: File) {
    /** Vide si le fichier manque, est abîmé ou vient d'une autre version de la mesure. */
    fun load(): Map<String, LoudnessEntry> = try {
        DataInputStream(file.inputStream().buffered()).use { input ->
            if (input.readInt() != VERSION) return emptyMap()
            List(input.readInt()) {
                input.readUTF() to LoudnessEntry(input.readLong(), Loudness(input.readFloat(), input.readFloat()))
            }.toMap()
        }
    } catch (_: IOException) {
        emptyMap()
    }

    fun save(entries: Map<String, LoudnessEntry>) {
        val next = File(file.path + ".tmp")
        DataOutputStream(next.outputStream().buffered()).use { output ->
            output.writeInt(VERSION)
            output.writeInt(entries.size)
            for ((id, entry) in entries) {
                output.writeUTF(id)
                output.writeLong(entry.durationMs)
                output.writeFloat(entry.loudness.lufs)
                output.writeFloat(entry.loudness.peak)
            }
        }
        // Remplacé d'un coup : une interruption ne laisse pas un fichier à moitié écrit.
        if (!next.renameTo(file)) throw IOException("Écriture impossible : $file")
    }

    private companion object {
        const val VERSION = 1
    }
}
