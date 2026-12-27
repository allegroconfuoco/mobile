package com.callmetrinity.fuoco.soundmap

import android.content.Context
import com.callmetrinity.fuoco.audio.AudioFile
import com.callmetrinity.fuoco.audio.PcmReader

/** Décode quelques passages d'un fichier audio, sans lire le reste. */
class ExcerptReader(private val context: Context) {
    /** Bloquant. Lève une exception si le fichier est illisible. */
    fun read(uri: String): List<Excerpt> = AudioFile(context, uri).use { file ->
        starts(file.durationUs).map { read(file, it) }
    }

    /** Au quart, à la moitié et aux trois quarts : ni l'intro ni la fin. Un morceau court est lu d'une traite. */
    private fun starts(durationUs: Long): List<Long> =
        if (durationUs < 4 * EXCERPT_US) listOf(0) else listOf(1, 2, 3).map { durationUs * it / 4 - EXCERPT_US / 2 }

    private fun read(file: AudioFile, startUs: Long): Excerpt {
        var samples = FloatArray(0)
        var filled = 0
        var rate = 0
        val reader = PcmReader()
        file.decode(startUs) { pcm ->
            if (pcm.rate != rate) {
                rate = pcm.rate
                samples = samples.copyOf((rate * EXCERPT_US / 1_000_000).toInt())
            }
            val count = minOf(reader.read(pcm), (samples.size - filled) * pcm.channels)
            for (at in 0 until count step pcm.channels) {
                var sum = 0f
                for (channel in 0 until pcm.channels) sum += reader.values[at + channel]
                samples[filled++] = sum / pcm.channels
            }
            filled < samples.size
        }
        return Excerpt(samples.copyOf(filled), rate)
    }

    private companion object {
        const val EXCERPT_US = 10_000_000L
    }
}
