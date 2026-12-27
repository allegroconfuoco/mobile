package com.callmetrinity.fuoco.soundmap

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

/** [print] est `null` pour un fichier illisible ou silencieux. */
class SoundEntry(val durationMs: Long, val print: SoundPrint?)

/**
 * Résultats de l'analyse, dans un fichier à part de la base : ils se recalculent, et ne vont donc pas
 * dans la sauvegarde.
 */
class SoundStore(private val file: File) {
    /** Vide si le fichier manque, est abîmé ou vient d'une autre version de l'analyse. */
    fun load(): Map<String, SoundEntry> = try {
        DataInputStream(file.inputStream().buffered()).use { input ->
            if (input.readInt() != VERSION) return emptyMap()
            List(input.readInt()) {
                val id = input.readUTF()
                val duration = input.readLong()
                val profile = FloatArray(PROFILE_SIZE) { input.readFloat() }
                id to SoundEntry(duration, SoundPrint(profile, FloatArray(Yamnet.EMBEDDING_SIZE) { input.readFloat() }))
            }.toMap()
        }
    } catch (_: IOException) {
        emptyMap()
    }

    /** Les échecs ne sont pas gardés : ils seront retentés au prochain lancement. */
    fun save(entries: Map<String, SoundEntry>) {
        val heard = entries.filterValues { it.print != null }
        val next = File(file.path + ".tmp")
        DataOutputStream(next.outputStream().buffered()).use { output ->
            output.writeInt(VERSION)
            output.writeInt(heard.size)
            for ((id, entry) in heard) {
                output.writeUTF(id)
                output.writeLong(entry.durationMs)
                entry.print?.run {
                    profile.forEach(output::writeFloat)
                    embedding.forEach(output::writeFloat)
                }
            }
        }
        // Remplacé d'un coup : une interruption ne laisse pas un fichier à moitié écrit.
        if (!next.renameTo(file)) throw IOException("Écriture impossible : $file")
    }

    private companion object {
        /** À augmenter dès que [describe], [Yamnet] ou les extraits lus changent. */
        const val VERSION = 1
    }
}
