package com.callmetrinity.fuoco.data

import com.callmetrinity.fuoco.db.FuocoDatabase
import com.callmetrinity.fuoco.library.matchKey
import com.callmetrinity.fuoco.library.normalizeForSearch
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Le fichier choisi n'est pas une sauvegarde, ou vient d'une version plus récente de l'app. */
class UnreadableBackupException(override val message: String) : Exception(message)

/** [missing] : morceaux sans fichier sur ce téléphone, rattachés d'eux-mêmes si le fichier arrive. */
data class Restored(val playlists: Int, val favorites: Int, val plays: Int, val missing: Int)

@Serializable
private data class BackupFile(
    val app: String,
    val kind: String,
    val version: Int,
    val createdAt: Long,
    val tracks: List<BackupTrack>,
    val favorites: List<BackupFavorite>,
    val playlists: List<BackupPlaylist>,
    val hidden: List<String>,
    val folders: Map<String, Boolean>,
    val plays: List<BackupPlay>,
)

/** [localId] ne vaut que sur le téléphone d'origine : ailleurs, artiste et titre font foi. */
@Serializable
private data class BackupTrack(
    val id: String,
    val localId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val mbid: String? = null,
)

@Serializable
private data class BackupFavorite(val trackId: String, val addedAt: Long)

@Serializable
private data class BackupPlaylist(
    val id: String,
    val name: String,
    val description: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val tracks: List<BackupPlaylistTrack>,
)

@Serializable
private data class BackupPlaylistTrack(val id: String, val trackId: String, val addedAt: Long)

@Serializable
private data class BackupPlay(
    val id: String,
    val trackId: String,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val startedAt: Long,
    val playedMs: Long,
    val durationMs: Long? = null,
    val skipped: Boolean,
    val completed: Boolean,
    val context: String? = null,
)

private val json = Json { ignoreUnknownKeys = true }

/**
 * Favoris, playlists, écoutes et choix de dossiers dans un seul fichier.
 *
 * Restaurer ajoute ce qui manque et n'efface rien : le même fichier peut être restauré deux fois.
 */
class Backup(
    private val database: FuocoDatabase,
    private val registry: TrackRegistry,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val queries = database.backupQueries

    suspend fun create(now: Long = System.currentTimeMillis()): String = withContext(io) {
        val file = database.transactionWithResult {
            val favorites = queries.allFavorites().executeAsList().mapNotNull { row ->
                sharedIdOf(row.track_id, row.shared_id)?.let { BackupFavorite(it, row.added_at) }
            }
            val hidden = database.libraryQueries.excludedIds().executeAsList().mapNotNull { sharedIdOf(it, null) }
            val rows = queries.allPlaylistTracks().executeAsList().groupBy { it.playlist_id }
            BackupFile(
                app = "fuoco",
                kind = KIND,
                version = VERSION,
                createdAt = now,
                favorites = favorites,
                hidden = hidden,
                playlists = queries.allPlaylists().executeAsList().map { playlist ->
                    BackupPlaylist(
                        playlist.id, playlist.name, playlist.description, playlist.created_at, playlist.updated_at,
                        rows[playlist.id].orEmpty().map { BackupPlaylistTrack(it.id, it.shared_track_id, it.added_at) },
                    )
                },
                folders = database.libraryQueries.folderPrefs { folder, included -> folder to (included != 0L) }
                    .executeAsList().toMap(),
                plays = queries.allPlays { id, trackId, title, artist, album, startedAt, playedMs, durationMs, skipped, completed, context ->
                    BackupPlay(id, trackId, title, artist, album, startedAt, playedMs, durationMs, skipped != 0L, completed != 0L, context)
                }.executeAsList(),
                // En dernier : les favoris viennent peut-être d'y inscrire des morceaux.
                tracks = queries.allRegistry(::BackupTrack).executeAsList(),
            )
        }
        json.encodeToString(file)
    }

    suspend fun restore(text: String): Restored = withContext(io) {
        val file = parse(text)
        database.transactionWithResult {
            val ids = register(file.tracks)
            val playlists = file.playlists.count { restorePlaylist(it, ids) }
            var favorites = 0
            for (favorite in file.favorites) {
                val sharedId = ids[favorite.trackId] ?: continue
                val trackId = localIdOf(sharedId) ?: "missing:$sharedId"
                queries.insertFavorite(trackId, sharedId, favorite.addedAt)
                favorites += changes()
            }
            for (id in file.hidden) ids[id]?.let(::localIdOf)?.let(database.libraryQueries::excludeTrack)
            for ((folder, included) in file.folders) {
                database.libraryQueries.setFolderPref(folder, if (included) 1 else 0)
            }
            var plays = 0
            for (play in file.plays) {
                database.syncQueries.insertPlay(
                    play.id, ids[play.trackId] ?: play.trackId, play.title, play.artist, play.album,
                    play.startedAt, play.playedMs, play.durationMs,
                    if (play.skipped) 1 else 0, if (play.completed) 1 else 0, play.context, null, dirty = 1,
                    normalizeForSearch("${play.title.orEmpty()} ${play.artist.orEmpty()} ${play.album.orEmpty()}"),
                )
                plays += changes()
            }
            val wanted = file.favorites.map { it.trackId } + file.playlists.flatMap { it.tracks }.map { it.trackId }
            Restored(playlists, favorites, plays, wanted.distinct().count { id -> ids[id]?.let(::localIdOf) == null })
        }
    }

    private fun parse(text: String): BackupFile {
        val file = try {
            json.decodeFromString<BackupFile>(text)
        } catch (_: SerializationException) {
            null
        }
        if (file == null || file.app != "fuoco" || file.kind != KIND) {
            throw UnreadableBackupException("Ce fichier n’est pas une sauvegarde Fuoco.")
        }
        if (file.version > VERSION) {
            throw UnreadableBackupException("Cette sauvegarde vient d’une version plus récente de Fuoco.")
        }
        return file
    }

    /**
     * Inscrit les morceaux de la sauvegarde et donne, pour chacun, son identifiant sur ce
     * téléphone : un fichier déjà connu sous un autre identifiant garde le sien.
     */
    private fun register(tracks: List<BackupTrack>): Map<String, String> {
        val registryQueries = database.playlistsQueries
        val files = queries.trackLabels { id, title, artist -> id to matchKey(artist, title) }.executeAsList()
        val byKey = files.groupBy({ it.second }, { it.first })
        return tracks.associate { track ->
            val key = matchKey(track.artist, track.title)
            val known = registryQueries.registryEntry(track.id).executeAsOneOrNull()
            val candidates = if (key.isEmpty()) emptyList() else byKey[key].orEmpty()
            val localId = known?.local_id?.takeIf { it in candidates }
                ?: track.localId?.takeIf { it in candidates }
                ?: candidates.firstOrNull()
            val owner = localId?.let { registryQueries.sharedIdForLocal(it).executeAsOneOrNull() }
            track.id to when {
                owner != null -> owner
                else -> {
                    registryQueries.insertRemoteRegistry(track.id, track.title, track.artist, track.mbid, key)
                    if (localId != null) registryQueries.linkRegistry(localId, track.id)
                    track.id
                }
            }
        }
    }

    /** Renvoie `true` si la playlist manquait ou a gagné des titres. */
    private fun restorePlaylist(playlist: BackupPlaylist, ids: Map<String, String>): Boolean {
        val now = System.currentTimeMillis()
        val isKnown = queries.isPlaylistAlive(playlist.id).executeAsOneOrNull()
        when (isKnown) {
            null -> queries.insertPlaylist(playlist.id, playlist.name, playlist.description, playlist.createdAt, playlist.updatedAt)
            false -> queries.revivePlaylist(playlist.name, now, playlist.id)
            true -> Unit
        }
        val present = database.playlistsQueries.playlistEntries(playlist.id).executeAsList()
            .mapTo(HashSet()) { it.shared_track_id }
        var position = (database.playlistsQueries.lastPosition(playlist.id).executeAsOne().MAX ?: -1) + 1
        var added = false
        for (row in playlist.tracks) {
            val sharedId = ids[row.trackId] ?: continue
            if (!present.add(sharedId)) continue
            // La ligne d'origine a pu être retirée depuis : elle reprend sa place.
            queries.reviveRow(position, now, row.id, playlist.id, sharedId)
            if (changes() == 0) queries.insertRow(row.id, playlist.id, sharedId, position, row.addedAt, now)
            if (changes() == 0) queries.insertRow(uuid7(), playlist.id, sharedId, position, row.addedAt, now)
            position++
            added = true
        }
        if (isKnown == true && added) database.playlistsQueries.touchPlaylist(now, playlist.id)
        return isKnown != true || added
    }

    /** Un favori dont le fichier a disparu sans jamais avoir été inscrit n'a plus de nom : il est omis. */
    private fun sharedIdOf(trackId: String, sharedId: String?): String? {
        if (trackId.startsWith("missing:")) return sharedId
        val known = database.playlistsQueries.sharedIdForLocal(trackId).executeAsOneOrNull()
        if (known != null) return known
        database.playlistsQueries.trackLabel(trackId).executeAsOneOrNull() ?: return null
        return registry.sharedIdFor(trackId)
    }

    private fun localIdOf(sharedId: String): String? {
        val localId = database.playlistsQueries.registryEntry(sharedId).executeAsOneOrNull()?.local_id ?: return null
        return localId.takeIf { database.playlistsQueries.trackLabel(it).executeAsOneOrNull() != null }
    }

    private fun changes(): Int = queries.changedRows().executeAsOne().toInt()

    private companion object {
        const val KIND = "backup"
        const val VERSION = 1
    }
}
