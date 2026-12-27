package com.callmetrinity.fuoco.loudness

import android.content.Context
import com.callmetrinity.fuoco.audio.AudioFile
import com.callmetrinity.fuoco.audio.PcmReader
import com.callmetrinity.fuoco.library.Library
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.player.PlayerState
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Mesure une fois le volume de chaque morceau, pour les jouer tous aussi fort. Ce qui va être joué
 * passe devant ; le reste suit tant que l'app est ouverte.
 */
class LoudnessRepository(
    private val context: Context,
    private val library: StateFlow<Library>,
    private val scope: CoroutineScope,
) {
    private val store = LoudnessStore(File(context.filesDir, "loudness.bin"))

    // N'appartiennent qu'au thread principal.
    private var entries = emptyMap<String, LoudnessEntry>()
    private val taken = HashSet<String>()
    private var unsaved = 0

    // Lus par le fil de lecture.
    @Volatile private var gains = emptyMap<String, Float>()
    @Volatile private var usualGain = FIRST_GAIN

    /** Correction d'un morceau. Pas encore mesuré, il reçoit celle qui convient à la plupart des autres. */
    fun gain(trackId: String): Float = gains[trackId] ?: usualGain

    fun start(player: StateFlow<PlayerState>) {
        // Ce qui joue et ce qui suit, dans l'ordre.
        val upcoming = { player.value.run { queue.drop(index) } }
        scope.launch {
            entries = withContext(Dispatchers.IO) { store.load() }
            publish()
            combine(library.filter { it.isLoaded }, player.map { it.queue }.distinctUntilChanged(), ::Pair)
                .conflate()
                .collect { measureAll(upcoming) }
        }
    }

    private suspend fun measureAll(upcoming: () -> List<Track>) {
        coroutineScope {
            repeat(WORKERS) {
                launch {
                    while (true) {
                        val track = next(upcoming()) ?: break
                        val loudness = withContext(Dispatchers.IO) { measure(track) } ?: continue
                        entries = entries + (track.id to LoudnessEntry(track.durationMs ?: 0, loudness))
                        publish()
                        if (++unsaved >= BATCH) save()
                    }
                }
            }
        }
        if (unsaved > 0) save()
    }

    /** Un fichier illisible n'est essayé qu'une fois par lancement. */
    private fun next(upcoming: List<Track>): Track? =
        (upcoming.asSequence() + library.value.visible).firstOrNull { it.isMissing() && it.id !in taken }?.also { taken += it.id }

    // Android peut redonner l'identifiant d'un fichier supprimé à un autre : la durée les distingue.
    private fun Track.isMissing() = entries[id]?.durationMs != (durationMs ?: 0)

    private fun publish() {
        val next = entries.mapValues { it.value.loudness.gain }
        gains = next
        if (next.isNotEmpty()) usualGain = next.values.sorted()[next.size / 2]
    }

    private suspend fun save() {
        unsaved = 0
        val saved = entries
        try {
            withContext(writer) { store.save(saved) }
        } catch (_: IOException) {
            // Stockage plein : la mesure sera refaite au prochain lancement.
        }
    }

    private fun measure(track: Track): Loudness? = try {
        AudioFile(context, track.id).use { file ->
            val quick = if (file.durationUs > 2 * EXCERPTS * EXCERPT_US) measure(file, EXCERPTS) else null
            // Monter un morceau calme demande de connaître son passage le plus fort, où qu'il soit.
            if (quick != null && quick.lufs >= Loudness.TARGET_LUFS) quick else measure(file, 1)
        }
    } catch (_: Exception) {
        null
    }

    /** Sur [excerpts] passages répartis dans le morceau, ou en entier s'il n'y en a qu'un. */
    private fun measure(file: AudioFile, excerpts: Int): Loudness? {
        var meter: LoudnessMeter? = null
        val reader = PcmReader()
        for (i in 0 until excerpts) {
            meter?.cut()
            var frames = 0L
            val start = if (excerpts == 1) 0 else file.durationUs * (2 * i + 1) / (2 * excerpts) - EXCERPT_US / 2
            file.decode(start) { pcm ->
                val current = meter ?: LoudnessMeter(pcm.rate, pcm.channels).also { meter = it }
                reader.read(pcm)
                current.add(reader.values, pcm.frames)
                frames += pcm.frames
                excerpts == 1 || frames * 1_000_000 < EXCERPT_US * pcm.rate
            }
        }
        return meter?.result()
    }

    private companion object {
        const val WORKERS = 2
        const val BATCH = 12

        /**
         * Une minute répartie dans le morceau. Sur 50 morceaux d'Antonin, l'écart avec une mesure complète est
         * de 0,1 dB en général et de 0,5 au pire, pour quatre fois moins de travail.
         */
        const val EXCERPTS = 12
        const val EXCERPT_US = 5_000_000L

        /** -5 dB : ce qu'il faut à un morceau récent, avant toute mesure. */
        const val FIRST_GAIN = 0.56f
        val writer = Dispatchers.IO.limitedParallelism(1)
    }
}
