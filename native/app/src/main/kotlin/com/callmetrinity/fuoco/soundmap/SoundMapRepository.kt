package com.callmetrinity.fuoco.soundmap

import android.content.Context
import androidx.compose.runtime.Immutable
import com.callmetrinity.fuoco.library.Library
import com.callmetrinity.fuoco.library.Track
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class SoundMapState(
    /** `null` tant qu'aucune carte n'est prête. */
    val map: SoundMap? = null,
    /** Morceaux écoutés sur [total], pendant une analyse. */
    val done: Int = 0,
    val total: Int = 0,
    /** Tout ce qui pouvait être écouté l'a été. */
    val isSettled: Boolean = false,
) {
    val isListening: Boolean get() = total > 0
}

/** Écoute les morceaux et tient la carte à jour. Ne fait rien tant qu'on n'ouvre pas la carte. */
class SoundMapRepository(
    private val context: Context,
    private val library: StateFlow<Library>,
    private val scope: CoroutineScope,
) {
    private val store = SoundStore(File(context.filesDir, "sound-map.bin"))
    private var entries: Map<String, SoundEntry>? = null
    private var job: Job? = null

    private val _state = MutableStateFlow(SoundMapState())
    val state: StateFlow<SoundMapState> = _state.asStateFlow()

    /** À appeler à l'ouverture de la carte et quand la bibliothèque change. Reprend là où elle en était. */
    fun refresh(): Job = job?.takeIf { it.isActive } ?: scope.launch {
        try {
            while (update()) Unit
        } finally {
            _state.update { it.copy(done = 0, total = 0, isSettled = true) }
        }
    }.also { job = it }

    /** Vrai s'il y avait du nouveau : la bibliothèque a pu changer entre-temps. */
    private suspend fun update(): Boolean {
        val tracks = library.first { it.isLoaded }.visible
        val known = entries ?: withContext(Dispatchers.IO) { store.load() }.also { entries = it }
        show(tracks, known)
        val missing = tracks.filter { it.isMissing(known) }
        if (missing.isEmpty()) return false
        _state.update { it.copy(done = 0, total = missing.size, isSettled = false) }
        listen(missing)
        return true
    }

    // Android peut redonner l'identifiant d'un fichier supprimé à un autre : la durée les distingue.
    private fun Track.isMissing(known: Map<String, SoundEntry>) = known[id]?.durationMs != (durationMs ?: 0)

    private suspend fun show(tracks: List<Track>, known: Map<String, SoundEntry>) {
        val ready = tracks.filter { !it.isMissing(known) && known.getValue(it.id).print != null }
        val shown = _state.value.map?.points?.map { it.track }
        if (ready == shown) return
        val map = withContext(Dispatchers.Default) {
            if (ready.isEmpty()) return@withContext null
            val prints = ready.map { checkNotNull(known.getValue(it.id).print) }
            buildSoundMap(ready, prints, Similarity(prints, ready.map { leadArtist(it.artist)?.lowercase() }))
        }
        _state.update { it.copy(map = map) }
    }

    private suspend fun listen(tracks: List<Track>) = coroutineScope {
        val reader = ExcerptReader(context)
        val model = withContext(Dispatchers.IO) { YamnetModel(context.assets) }
        // On laisse des cœurs libres : la musique et l'écran passent avant.
        val workers = (Runtime.getRuntime().availableProcessors() - 3).coerceIn(1, 5)
        val threads = Dispatchers.IO.limitedParallelism(workers)
        val idle = Channel<Yamnet>(workers)
        try {
            repeat(workers) { idle.send(withContext(Dispatchers.IO) { Yamnet(model) }) }
            for (batch in tracks.chunked(BATCH)) {
                val found = batch.map { track ->
                    async(threads) {
                        val yamnet = idle.receive()
                        try {
                            track.id to SoundEntry(track.durationMs ?: 0, listen(track, reader, yamnet))
                        } finally {
                            idle.send(yamnet)
                            _state.update { it.copy(done = it.done + 1) }
                        }
                    }
                }.awaitAll()
                val all = entries.orEmpty() + found
                entries = all
                withContext(Dispatchers.IO) { store.save(all) }
            }
        } finally {
            while (true) (idle.tryReceive().getOrNull() ?: break).close()
        }
    }

    private fun listen(track: Track, reader: ExcerptReader, yamnet: Yamnet): SoundPrint? = try {
        val excerpts = reader.read(track.id)
        describe(excerpts)?.let { profile -> yamnet.embed(excerpts)?.let { SoundPrint(profile, it) } }
    } catch (_: Exception) {
        // Un fichier abîmé ne doit pas empêcher de voir les autres.
        null
    }

    private companion object {
        const val BATCH = 24
    }
}
