package com.callmetrinity.fuoco.account

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOne
import com.callmetrinity.fuoco.data.RemoteTrack
import com.callmetrinity.fuoco.data.TrackRegistry
import com.callmetrinity.fuoco.db.FuocoDatabase
import com.callmetrinity.fuoco.library.MAX_SQL_VARIABLES
import com.callmetrinity.fuoco.library.normalizeForSearch
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class SyncResult { Done, Offline, Failed, SignedOut }

/** [last] est l'issue de la dernière tentative, [syncedAt] la date de la dernière réussie. */
data class SyncStatus(val isRunning: Boolean = false, val last: SyncResult? = null, val syncedAt: Long? = null)

/**
 * Échange playlists et écoutes avec le compte.
 *
 * Chaque passage envoie les lignes modifiées ici et reçoit ce qui a changé ailleurs. Le dernier
 * arrivé au serveur l'emporte. Un échec ne perd rien : les marques `dirty` et la date du dernier
 * passage ne bougent qu'avec la réponse, dans la même transaction.
 */
class Synchronizer(
    private val database: FuocoDatabase,
    private val registry: TrackRegistry,
    private val api: Api,
    private val account: Account,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val queries = database.syncQueries
    private val mutex = Mutex()
    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    /** Synchronise à la connexion, puis peu après chaque modification de playlist. */
    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch {
            account.session.map { it?.email }.distinctUntilChanged().filter { it != null }.collect { sync() }
        }
        scope.launch {
            queries.pendingEdits().asFlow().mapToOne(io).debounce(EDIT_PAUSE_MS).filter { it > 0 }.collect { sync() }
        }
    }

    fun request() {
        scope.launch { sync() }
    }

    suspend fun sync(): SyncResult = mutex.withLock {
        if (account.session.value == null) return@withLock SyncResult.SignedOut
        _status.value = _status.value.copy(isRunning = true)
        var result = SyncResult.Failed
        try {
            result = withContext(io) { exchange() }
        } catch (e: ApiException) {
            if (e.isOffline) result = SyncResult.Offline
        } finally {
            _status.value = SyncStatus(
                isRunning = false,
                last = result,
                syncedAt = if (result == SyncResult.Done) System.currentTimeMillis() else _status.value.syncedAt,
            )
        }
        result
    }

    private suspend fun exchange(): SyncResult {
        val token = account.accessToken() ?: return SyncResult.SignedOut
        // Premier passage : recevoir avant d'envoyer, pour reprendre les identifiants du compte.
        if (state(PLAYLISTS_CURSOR) == null && state(PLAYS_CURSOR) == null) {
            val playlists = api.syncPlaylists(token, PlaylistChanges(null, emptyList(), emptyList(), emptyList()))
            val plays = api.syncPlays(token, PlayChanges(null, emptyList(), emptyList()))
            database.transaction {
                receive(playlists, merge = true)
                receive(plays, merge = true)
            }
        }
        exchangePlaylists(token)
        exchangePlays(token)
        return SyncResult.Done
    }

    private suspend fun exchangePlaylists(token: String) {
        val playlists = queries.dirtyPlaylists().executeAsList()
        val rows = queries.dirtyPlaylistTracks().executeAsList()
        val delta = api.syncPlaylists(
            token,
            PlaylistChanges(
                since = state(PLAYLISTS_CURSOR),
                tracks = describe(rows.map { it.shared_track_id }),
                playlists = playlists.map { RemotePlaylist(it.id, it.name, it.description, it.deleted_at != null) },
                playlistTracks = rows.map {
                    RemotePlaylistTrack(it.id, it.playlist_id, it.shared_track_id, it.position, it.deleted_at != null)
                },
            ),
        )
        database.transaction {
            receive(delta, merge = false)
            playlists.forEach { queries.playlistSent(it.id, it.updated_at) }
            rows.forEach { queries.playlistTrackSent(it.id, it.updated_at) }
        }
    }

    private suspend fun exchangePlays(token: String) {
        val plays = queries.dirtyPlays().executeAsList()
        val delta = api.syncPlays(
            token,
            PlayChanges(
                since = state(PLAYS_CURSOR),
                tracks = describe(plays.map { it.shared_track_id }),
                events = plays.map {
                    RemotePlay(
                        id = it.id,
                        trackId = it.shared_track_id,
                        title = it.title,
                        artist = it.artist,
                        album = it.album,
                        startedAt = it.started_at,
                        playedMs = it.played_ms,
                        durationMs = it.duration_ms,
                        skipped = it.skipped != 0L,
                        completed = it.completed != 0L,
                        context = it.context,
                        deleted = it.deleted_at != null,
                    )
                },
            ),
        )
        database.transaction {
            receive(delta, merge = false)
            plays.forEach { queries.playSent(it.id, it.played_ms, it.deleted_at) }
        }
    }

    private fun receive(delta: PlaylistDelta, merge: Boolean) {
        registry.receive(delta.tracks, merge)
        for (playlist in delta.playlists) {
            val at = millis(playlist.updatedAt)
            val deletedAt = at.takeIf { playlist.deleted }
            queries.updatePlaylist(playlist.name.orEmpty(), playlist.description, at, deletedAt, playlist.id)
            queries.insertPlaylist(playlist.id, playlist.name.orEmpty(), playlist.description, at, deletedAt)
        }
        for (row in delta.playlistTracks) {
            val at = millis(row.updatedAt)
            val deletedAt = at.takeIf { row.deleted }
            queries.updatePlaylistTrack(row.playlistId, row.trackId, row.position, at, deletedAt, row.id)
            queries.insertPlaylistTrack(row.id, row.playlistId, row.trackId, row.position, at, deletedAt)
        }
        queries.setSyncState(PLAYLISTS_CURSOR, delta.serverTime)
    }

    private fun receive(delta: PlayDelta, merge: Boolean) {
        registry.receive(delta.tracks, merge)
        for (play in delta.events) {
            val deletedAt = if (play.deleted) millis(play.updatedAt) else null
            val searchKey = normalizeForSearch("${play.title.orEmpty()} ${play.artist.orEmpty()} ${play.album.orEmpty()}")
            val skipped = if (play.skipped) 1L else 0L
            val completed = if (play.completed) 1L else 0L
            queries.updatePlay(
                play.trackId, play.title, play.artist, play.album, play.startedAt, play.playedMs, play.durationMs,
                skipped, completed, play.context, deletedAt, searchKey, play.id,
            )
            queries.insertPlay(
                play.id, play.trackId, play.title, play.artist, play.album, play.startedAt, play.playedMs,
                play.durationMs, skipped, completed, play.context, deletedAt, dirty = 0, searchKey,
            )
        }
        queries.setSyncState(PLAYS_CURSOR, delta.serverTime)
    }

    /** Le serveur refuse une ligne dont il ne connaît pas le morceau : on le décrit avec elle. */
    private fun describe(sharedIds: List<String>): List<RemoteTrack> =
        sharedIds.distinct().chunked(MAX_SQL_VARIABLES).flatMap { queries.registryEntries(it, ::RemoteTrack).executeAsList() }

    private fun state(key: String): String? = queries.syncState(key).executeAsOneOrNull()?.value_

    private companion object {
        const val PLAYLISTS_CURSOR = "cursor"
        const val PLAYS_CURSOR = "plays_cursor"
        const val EDIT_PAUSE_MS = 2_500L
    }
}

private fun millis(date: String?): Long = try {
    OffsetDateTime.parse(date.orEmpty()).toInstant().toEpochMilli()
} catch (_: DateTimeParseException) {
    System.currentTimeMillis()
}
