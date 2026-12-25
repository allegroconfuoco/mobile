package com.callmetrinity.fuoco.player

import com.callmetrinity.fuoco.data.uuid7
import com.callmetrinity.fuoco.history.Play
import com.callmetrinity.fuoco.library.Track

/**
 * Transforme les événements du lecteur en écoutes.
 *
 * Une écoute dure tant que le même morceau est en cours. On cumule le temps réellement joué, donc
 * avancer dans le morceau ne compte pas. Une pause enregistre l'état sans terminer l'écoute.
 */
class PlayRecorder(
    private val now: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = ::uuid7,
    private val save: (Play) -> Unit,
) {
    private class Session(val id: String, val track: Track, val startedAt: Long, val context: String?) {
        var playedMs = 0L
    }

    /** D'où vient la file (`library`, `album`, `playlist:<id>`...), noté sur les écoutes suivantes. */
    var context: String? = null

    private var session: Session? = null

    fun onTrackChanged(track: Track?) {
        saveSession()
        session = track?.let { Session(newId(), it, now(), context) }
    }

    fun onPlayed(milliseconds: Long) {
        session?.let { it.playedMs += milliseconds }
    }

    fun onPause() = saveSession()

    fun onQueueEnded() {
        saveSession()
        session = null
    }

    private fun saveSession() {
        val current = session ?: return
        if (current.playedMs < MIN_PLAYED_MS) return
        val duration = current.track.durationMs
        save(
            Play(
                id = current.id,
                trackId = current.track.id,
                title = current.track.title,
                artist = current.track.artist,
                album = current.track.album,
                startedAt = current.startedAt,
                playedMs = current.playedMs,
                durationMs = duration,
                skipped = current.playedMs < SKIP_THRESHOLD_MS,
                completed = duration != null && current.playedMs >= duration * COMPLETION_RATIO,
                context = current.context,
            ),
        )
    }

    private companion object {
        /** En dessous, c'est un mauvais tap ou un passage rapide. */
        const val MIN_PLAYED_MS = 5_000L
        const val SKIP_THRESHOLD_MS = 30_000L

        /** Tolère les fins coupées. */
        const val COMPLETION_RATIO = 0.9
    }
}
