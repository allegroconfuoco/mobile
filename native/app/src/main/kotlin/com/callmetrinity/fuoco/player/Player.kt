package com.callmetrinity.fuoco.player

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player as Media3Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import com.callmetrinity.fuoco.data.Settings
import com.callmetrinity.fuoco.history.PlaysRepository
import com.callmetrinity.fuoco.library.Track
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Repeat(val setting: String, val mode: Int) {
    Off("off", Media3Player.REPEAT_MODE_OFF),
    Queue("queue", Media3Player.REPEAT_MODE_ALL),
    Track("track", Media3Player.REPEAT_MODE_ONE);

    fun next(): Repeat = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromSetting(value: String?) = entries.firstOrNull { it.setting == value } ?: Off
    }
}

@Immutable
data class PlayerState(
    val queue: List<Track> = emptyList(),
    val index: Int = 0,
    val isPlaying: Boolean = false,
    val repeat: Repeat = Repeat.Off,
    val shuffle: Boolean = false,
    val source: QueueSource? = null,
    val sleepTimer: SleepTimer? = null,
) {
    val current: Track? get() = queue.getOrNull(index)

    /** Morceau voisin selon la répétition, ou `null` au bout de la file. */
    fun neighbor(step: Int): Int? {
        val target = index + step
        return when {
            target in queue.indices -> target
            repeat != Repeat.Queue || queue.size < 2 -> null
            else -> target.mod(queue.size)
        }
    }
}

sealed interface SleepTimer {
    /** [endsAt] suit [SystemClock.elapsedRealtime], insensible aux changements d'heure. */
    data class At(val endsAt: Long) : SleepTimer
    data object EndOfTrack : SleepTimer
}

/**
 * Le lecteur de l'app : la file, la lecture et ce qui en est retenu (reprise, écoutes).
 *
 * L'interface et [PlaybackService] vivent dans le même processus et partagent directement le même
 * ExoPlayer : une commande agit tout de suite, et la file affichée est celle qui joue.
 *
 * Au lancement, la dernière file est montrée à l'arrêt. Elle n'est chargée qu'à la première
 * commande, pour ne pas faire apparaître de notification à chaque ouverture.
 *
 * Toutes les méthodes s'appellent depuis le thread principal.
 */
@OptIn(UnstableApi::class)
class Player(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settings: Settings,
    private val session: PlaybackSession,
    plays: PlaysRepository,
    gainOf: (trackId: String) -> Float,
    io: CoroutineDispatcher = Dispatchers.IO,
) {
    /** Une seule écriture à la fois, dans l'ordre des événements. */
    private val writer = io.limitedParallelism(1)

    private val recorder = PlayRecorder { play -> scope.launch(writer) { plays.record(play) } }

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val _errors = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Un morceau illisible vient d'être passé. */
    val errors: SharedFlow<Unit> = _errors.asSharedFlow()

    private val meter = SoundMeter()
    internal val leveler = Leveler(gainOf)

    /** Force des [SoundMeter.BANDS] bandes de ce qu'on entend en ce moment. Sans objet en pause. */
    fun readLevels(levels: FloatArray) = meter.read(levels)

    private var restored: RestoredQueue? = null

    /** Ordre d'avant le mélange, pour y revenir. */
    private var originalOrder: List<String>? = null

    private var ticker: Job? = null
    private var lastTickAt = 0L
    private var lastPositionSaveAt = 0L
    private var consecutiveErrors = 0

    private val exoDelegate = lazy(LazyThreadSafetyMode.NONE) { createPlayer() }
    internal val exo: ExoPlayer by exoDelegate

    val positionMs: Long
        get() = restored?.positionMs ?: if (exoDelegate.isInitialized()) exo.currentPosition else 0

    val durationMs: Long
        get() {
            val known = _state.value.current?.durationMs ?: 0
            if (restored != null || !exoDelegate.isInitialized()) return known
            return exo.duration.takeIf { it != C.TIME_UNSET } ?: known
        }

    /** Relit les préférences et la dernière file. Sans effet si une lecture est déjà en cours. */
    suspend fun restore(library: Map<String, Track>) {
        val saved = withContext(writer) {
            val preferences = PlayerState(
                repeat = Repeat.fromSetting(settings[Settings.REPEAT]),
                shuffle = settings[Settings.SHUFFLE] == "1",
                source = session.source,
            )
            preferences to session.restore(library)
        }
        if (_state.value.queue.isNotEmpty()) return
        val (preferences, queue) = saved
        restored = queue
        _state.value = preferences.copy(queue = queue?.tracks.orEmpty(), index = queue?.index ?: 0)
    }

    /** Crée le lecteur en avance, pour que le premier tap n'ait pas à l'attendre. */
    fun warmUp() {
        exo
    }

    fun play(tracks: List<Track>, index: Int, context: String?, source: QueueSource? = null) {
        if (tracks.isEmpty()) return
        val start = index.coerceIn(tracks.indices)
        val queue = if (_state.value.shuffle) {
            originalOrder = tracks.map { it.id }
            shuffledOrder(tracks.size, start).map(tracks::get)
        } else {
            tracks
        }
        restored = null
        recorder.context = context
        setSource(source)
        load(queue, start, 0)
        exo.play()
    }

    /** Lecture aléatoire de toute la liste, en commençant par un morceau au hasard. */
    fun shuffle(tracks: List<Track>, context: String?, source: QueueSource? = null) {
        if (tracks.isEmpty()) return
        setShuffleSetting(true)
        val order = tracks.map { it.id }
        play(tracks.shuffled(), 0, context, source)
        originalOrder = order
    }

    fun togglePlay() {
        if (_state.value.queue.isEmpty()) return
        materialize()
        when {
            exo.isPlaying -> exo.pause()
            else -> resume()
        }
    }

    fun next() {
        val index = _state.value.neighbor(1) ?: return
        skipTo(index)
    }

    /** Après trois secondes, revient au début du morceau. */
    fun previous() {
        if (positionMs > RESTART_THRESHOLD_MS || _state.value.neighbor(-1) == null) seekTo(0) else skipToPrevious()
    }

    /** Morceau précédent, où qu'en soit la lecture. */
    fun skipToPrevious() {
        _state.value.neighbor(-1)?.let(::skipTo)
    }

    fun skipTo(index: Int) {
        if (index !in _state.value.queue.indices) return
        materialize()
        exo.seekToDefaultPosition(index)
        resume()
    }

    fun seekTo(positionMs: Long) {
        restored?.let {
            restored = it.copy(positionMs = positionMs.coerceAtLeast(0))
            return
        }
        if (_state.value.queue.isNotEmpty()) exo.seekTo(positionMs.coerceAtLeast(0))
    }

    fun playNext(tracks: List<Track>) {
        materialize()
        val position = if (exo.mediaItemCount == 0) 0 else exo.currentMediaItemIndex + 1
        insert(tracks, position)
    }

    fun addToQueue(tracks: List<Track>) {
        materialize()
        insert(tracks, exo.mediaItemCount)
    }

    fun move(from: Int, to: Int) {
        materialize()
        exo.moveMediaItem(from, to)
    }

    fun remove(index: Int) {
        materialize()
        exo.removeMediaItem(index)
    }

    /** Ne garde que le morceau en cours. */
    fun clearQueue() {
        materialize()
        val index = exo.currentMediaItemIndex
        exo.removeMediaItems(index + 1, exo.mediaItemCount)
        exo.removeMediaItems(0, index)
    }

    /** Retire de la file des fichiers supprimés du téléphone. */
    fun forget(trackIds: Set<String>) {
        if (_state.value.queue.none { it.id in trackIds }) return
        materialize()
        for (index in exo.mediaItemCount - 1 downTo 0) {
            if (exo.getMediaItemAt(index).mediaId in trackIds) exo.removeMediaItem(index)
        }
    }

    fun setRepeat(repeat: Repeat) {
        _state.update { it.copy(repeat = repeat) }
        if (exoDelegate.isInitialized()) exo.repeatMode = repeat.mode
        scope.launch(writer) { settings[Settings.REPEAT] = repeat.setting }
    }

    /**
     * Réordonne réellement la file plutôt que d'utiliser le mode aléatoire d'ExoPlayer : l'écran
     * File montre ainsi ce qui va être joué.
     */
    fun setShuffle(enabled: Boolean) {
        if (enabled == _state.value.shuffle) return
        setShuffleSetting(enabled)
        val queue = _state.value.queue
        if (queue.isEmpty()) return
        val index = _state.value.index
        val ids = queue.map { it.id }
        val order = if (enabled) {
            originalOrder = ids
            shuffledOrder(queue.size, index)
        } else {
            restoredOrder(ids, originalOrder ?: ids)
        }
        reorder(order.map(queue::get), index, order.indexOf(index))
    }

    fun startSleepTimer(minutes: Int) {
        exo.pauseAtEndOfMediaItems = false
        setSleepTimer(SleepTimer.At(SystemClock.elapsedRealtime() + minutes * 60_000L))
    }

    fun sleepAtEndOfTrack() {
        exo.pauseAtEndOfMediaItems = true
        setSleepTimer(SleepTimer.EndOfTrack)
    }

    fun cancelSleepTimer() {
        if (exoDelegate.isInitialized()) exo.pauseAtEndOfMediaItems = false
        setSleepTimer(null)
    }

    private fun setSleepTimer(timer: SleepTimer?) = _state.update { it.copy(sleepTimer = timer) }

    private fun setShuffleSetting(enabled: Boolean) {
        _state.update { it.copy(shuffle = enabled) }
        scope.launch(writer) { settings[Settings.SHUFFLE] = if (enabled) "1" else "0" }
    }

    private fun setSource(source: QueueSource?) {
        _state.update { it.copy(source = source) }
        scope.launch(writer) { session.source = source }
    }

    private fun materialize() {
        val queue = restored ?: return
        restored = null
        recorder.context = "resume"
        load(queue.tracks, queue.index, queue.positionMs)
    }

    private fun load(tracks: List<Track>, index: Int, positionMs: Long) {
        exo.setMediaItems(tracks.map(::toMediaItem), index, positionMs)
        exo.prepare()
    }

    private fun insert(tracks: List<Track>, position: Int) {
        exo.addMediaItems(position, tracks.map(::toMediaItem))
        // File vide jusque-là : rien n'était préparé.
        if (exo.playbackState == Media3Player.STATE_IDLE) exo.prepare()
    }

    /** Relance même après une erreur ou la fin de la file. */
    private fun resume() {
        when (exo.playbackState) {
            Media3Player.STATE_IDLE -> exo.prepare()
            Media3Player.STATE_ENDED -> exo.seekToDefaultPosition()
        }
        exo.play()
    }

    /** Remplace ce qui entoure le morceau en cours, sans l'interrompre. */
    private fun reorder(tracks: List<Track>, oldIndex: Int, newIndex: Int) {
        restored?.let {
            restored = it.copy(tracks = tracks, index = newIndex)
            _state.update { state -> state.copy(queue = tracks, index = newIndex) }
            return
        }
        val items = tracks.map(::toMediaItem)
        exo.replaceMediaItems(oldIndex + 1, exo.mediaItemCount, items.drop(newIndex + 1))
        exo.replaceMediaItems(0, oldIndex, items.take(newIndex))
    }

    private fun createPlayer(): ExoPlayer {
        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink? =
                super.buildAudioSink(context, enableFloatOutput, enableAudioOutputPlaybackParams)
                    ?.let { MeteredAudioSink(LeveledAudioSink(it, leveler), meter) }
        }
        return ExoPlayer.Builder(context, renderers)
            .setAudioAttributes(attributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setMaxSeekToPreviousPositionMs(RESTART_THRESHOLD_MS)
            .build()
            .apply {
                repeatMode = _state.value.repeat.mode
                addListener(PlayerListener())
            }
    }

    private inner class PlayerListener : Media3Player.Listener {
        override fun onEvents(player: Media3Player, events: Media3Player.Events) {
            if (restored != null) return
            if (events.contains(Media3Player.EVENT_TIMELINE_CHANGED)) {
                val queue = List(player.mediaItemCount) { player.getMediaItemAt(it).track }
                _state.update { it.copy(queue = queue, index = player.currentMediaItemIndex) }
                saveQueue()
            } else if (events.contains(Media3Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                _state.update { it.copy(index = player.currentMediaItemIndex) }
                savePosition()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            countPlayedTime()
            recorder.onTrackChanged(mediaItem?.track)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Le service porte la notification et garde l'app en vie. Il s'arrête tout seul.
            if (playWhenReady) context.startService(Intent(context, PlaybackService::class.java))
            if (reason == Media3Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                cancelSleepTimer()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                consecutiveErrors = 0
                startTicker()
            } else {
                countPlayedTime()
                ticker?.cancel()
                recorder.onPause()
                savePosition()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Media3Player.STATE_ENDED) recorder.onQueueEnded()
        }

        /** Fichier illisible : on passe au suivant, sans insister si toute la file l'est. */
        override fun onPlayerError(error: PlaybackException) {
            _errors.tryEmit(Unit)
            consecutiveErrors++
            if (consecutiveErrors >= MAX_CONSECUTIVE_ERRORS || !exo.hasNextMediaItem()) return
            exo.seekToNextMediaItem()
            exo.prepare()
            exo.play()
        }
    }

    private fun startTicker() {
        lastTickAt = SystemClock.elapsedRealtime()
        ticker?.cancel()
        ticker = scope.launch(Dispatchers.Main.immediate) {
            while (true) {
                delay(TICK_MS)
                countPlayedTime()
                if (lastTickAt - lastPositionSaveAt >= POSITION_SAVE_INTERVAL_MS) savePosition()
                val timer = _state.value.sleepTimer
                if (timer is SleepTimer.At && lastTickAt >= timer.endsAt) {
                    setSleepTimer(null)
                    exo.pause()
                }
            }
        }
    }

    private fun countPlayedTime() {
        if (ticker?.isActive != true) return
        val now = SystemClock.elapsedRealtime()
        recorder.onPlayed(now - lastTickAt)
        lastTickAt = now
    }

    private fun saveQueue() {
        val ids = _state.value.queue.map { it.id }
        val index = exo.currentMediaItemIndex
        val position = exo.currentPosition
        val now = System.currentTimeMillis()
        scope.launch(writer) {
            if (ids.isEmpty()) session.clear() else session.saveQueue(ids, index, position, now)
        }
    }

    private fun savePosition() {
        if (exo.mediaItemCount == 0) return
        lastPositionSaveAt = SystemClock.elapsedRealtime()
        val index = exo.currentMediaItemIndex
        val position = exo.currentPosition
        val now = System.currentTimeMillis()
        scope.launch(writer) { session.savePosition(index, position, now) }
    }

    private companion object {
        const val RESTART_THRESHOLD_MS = 3_000L
        const val TICK_MS = 1_000L
        const val POSITION_SAVE_INTERVAL_MS = 5_000L
        const val MAX_CONSECUTIVE_ERRORS = 5
    }
}

private val MediaItem.track: Track get() = localConfiguration?.tag as Track

private fun toMediaItem(track: Track): MediaItem = MediaItem.Builder()
    .setMediaId(track.id)
    .setUri(track.id)
    .setTag(track)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.displayArtist)
            .setAlbumTitle(track.album)
            .setArtworkUri(track.artworkUri?.toUri())
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build(),
    )
    .build()
