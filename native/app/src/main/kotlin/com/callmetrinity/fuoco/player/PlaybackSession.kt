package com.callmetrinity.fuoco.player

import com.callmetrinity.fuoco.data.Settings
import com.callmetrinity.fuoco.library.Track
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** D'où vient la file, pour y retourner depuis le lecteur. */
@Serializable
sealed interface QueueSource {
    @Serializable
    @SerialName("playlist")
    data class Playlist(val id: String, val name: String) : QueueSource

    @Serializable
    @SerialName("album")
    data class Album(val artist: String, val title: String) : QueueSource

    @Serializable
    @SerialName("artist")
    data class Artist(val name: String) : QueueSource

    @Serializable
    @SerialName("favorites")
    data object Favorites : QueueSource

    @Serializable
    @SerialName("recent")
    data object Recent : QueueSource

    @Serializable
    @SerialName("sound-map")
    data object SoundMap : QueueSource
}

/** Dernière file écoutée, à proposer à l'arrêt au lancement suivant. */
data class RestoredQueue(val tracks: List<Track>, val index: Int, val positionMs: Long)

@Serializable
private data class SavedQueue(
    val trackIds: List<String>,
    val index: Int,
    val positionMs: Double = 0.0,
    val updatedAt: Long,
)

@Serializable
private data class SavedPosition(val index: Int, val positionMs: Long, val updatedAt: Long)

/**
 * Sauvegarde de la file et de la position, au format de l'app React Native.
 *
 * La position change sans arrêt et la file rarement : elles ont chacune leur clé, pour ne pas
 * réécrire des centaines d'identifiants toutes les cinq secondes.
 */
class PlaybackSession(private val settings: Settings) {
    fun saveQueue(trackIds: List<String>, index: Int, positionMs: Long, now: Long) {
        settings[Settings.SESSION] =
            json.encodeToString(SavedQueue(trackIds, index, positionMs.toDouble(), now))
    }

    fun savePosition(index: Int, positionMs: Long, now: Long) {
        settings[Settings.POSITION] = json.encodeToString(SavedPosition(index, positionMs, now))
    }

    fun clear() {
        settings[Settings.SESSION] = null
        settings[Settings.POSITION] = null
        settings[Settings.SOURCE] = null
    }

    var source: QueueSource?
        get() = decode<QueueSource>(Settings.SOURCE)
        set(value) {
            settings[Settings.SOURCE] = value?.let { json.encodeToString(it) }
        }

    /** Les fichiers disparus sont omis. Si c'est le morceau interrompu, on reprend au suivant, à zéro. */
    fun restore(byId: Map<String, Track>): RestoredQueue? {
        val saved = decode<SavedQueue>(Settings.SESSION) ?: return null
        val position = decode<SavedPosition>(Settings.POSITION)?.takeIf { it.updatedAt >= saved.updatedAt }
        val savedIndex = position?.index ?: saved.index
        val savedPosition = position?.positionMs ?: saved.positionMs.toLong()

        val tracks = saved.trackIds.mapNotNull(byId::get)
        if (tracks.isEmpty()) return null
        val index = saved.trackIds.take(savedIndex.coerceAtLeast(0)).count(byId::containsKey)
            .coerceAtMost(tracks.lastIndex)
        val isSameTrack = tracks[index].id == saved.trackIds.getOrNull(savedIndex)
        return RestoredQueue(tracks, index, if (isSameTrack) savedPosition.coerceAtLeast(0) else 0)
    }

    private inline fun <reified T> decode(key: String): T? {
        val value = settings[key] ?: return null
        return try {
            json.decodeFromString<T>(value)
        } catch (_: SerializationException) {
            null
        }
    }

    private companion object {
        val json = Json {
            classDiscriminator = "kind"
            ignoreUnknownKeys = true
        }
    }
}
