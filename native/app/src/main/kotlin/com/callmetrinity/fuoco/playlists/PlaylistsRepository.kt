package com.callmetrinity.fuoco.playlists

import androidx.compose.runtime.Immutable
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.callmetrinity.fuoco.data.TrackRegistry
import com.callmetrinity.fuoco.data.uuid7
import com.callmetrinity.fuoco.db.FuocoDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

@Immutable
data class Playlist(val id: String, val name: String, val trackCount: Int)

/** Un morceau d'une playlist. [localId] est nul si son fichier n'est pas sur ce téléphone. */
@Immutable
data class PlaylistEntry(
    val sharedId: String,
    val localId: String?,
    val title: String?,
    val artist: String?,
)

class PlaylistsRepository(
    private val database: FuocoDatabase,
    private val registry: TrackRegistry,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val queries = database.playlistsQueries

    /** La dernière modifiée en tête. */
    val playlists: StateFlow<List<Playlist>?> =
        queries.livePlaylists { id, name, count -> Playlist(id, name, count.toInt()) }
            .asFlow().mapToList(io)
            .stateIn(scope, SharingStarted.Eagerly, null)

    fun entries(playlistId: String): Flow<List<PlaylistEntry>> =
        queries.playlistEntries(playlistId, ::PlaylistEntry).asFlow().mapToList(io)

    suspend fun idsContaining(trackId: String): Set<String> = withContext(io) {
        queries.playlistIdsContaining(trackId).executeAsList().toSet()
    }

    suspend fun create(name: String, trackIds: List<String> = emptyList()): String = withContext(io) {
        val id = uuid7()
        database.transaction {
            val now = System.currentTimeMillis()
            queries.insertPlaylist(id, name.trim(), now, now)
            addTracks(id, trackIds, now)
        }
        id
    }

    suspend fun rename(id: String, name: String) = withContext(io) {
        queries.renamePlaylist(name.trim(), System.currentTimeMillis(), id)
    }

    suspend fun delete(id: String) = withContext(io) {
        val now = System.currentTimeMillis()
        database.transaction {
            queries.deletePlaylist(now, id)
            queries.deletePlaylistTracks(now, id)
        }
    }

    /** Ajoute en fin de playlist. Les morceaux déjà présents gardent leur place. */
    suspend fun add(id: String, trackIds: List<String>) = withContext(io) {
        database.transaction { addTracks(id, trackIds, System.currentTimeMillis()) }
    }

    suspend fun remove(id: String, sharedIds: List<String>) = withContext(io) {
        val now = System.currentTimeMillis()
        database.transaction {
            sharedIds.forEach { queries.removePlaylistTrack(now, id, it) }
            queries.touchPlaylist(now, id)
        }
    }

    suspend fun reorder(id: String, sharedIds: List<String>) = withContext(io) {
        val now = System.currentTimeMillis()
        database.transaction {
            sharedIds.forEachIndexed { position, sharedId ->
                queries.movePlaylistTrack(position.toLong(), now, id, sharedId)
            }
            queries.touchPlaylist(now, id)
        }
    }

    private fun addTracks(id: String, trackIds: List<String>, now: Long) {
        if (trackIds.isEmpty()) return
        var position = (queries.lastPosition(id).executeAsOne().MAX ?: -1) + 1
        for (trackId in trackIds) {
            val sharedId = registry.sharedIdFor(trackId)
            val row = queries.playlistTrackRows(id, sharedId).executeAsList().firstOrNull()
            when {
                row == null -> queries.insertPlaylistTrack(uuid7(), id, sharedId, position, now)
                row.deleted_at != null -> queries.revivePlaylistTrack(position, now, row.id)
                else -> continue
            }
            position++
        }
        queries.touchPlaylist(now, id)
    }
}
