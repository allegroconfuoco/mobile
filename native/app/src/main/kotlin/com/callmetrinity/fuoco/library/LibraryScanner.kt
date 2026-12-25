package com.callmetrinity.fuoco.library

import com.callmetrinity.fuoco.data.TrackRegistry
import com.callmetrinity.fuoco.db.FuocoDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Met la bibliothèque à jour avec les fichiers du téléphone.
 *
 * Premier passage : la liste des fichiers, rapide, affichable tout de suite avec leur nom. Second
 * passage : les tags et pochettes des seuls fichiers nouveaux ou modifiés. Un scan interrompu
 * reprend là où il s'était arrêté.
 */
class LibraryScanner(
    private val database: FuocoDatabase,
    private val files: AudioFiles,
    private val covers: CoverStore,
    private val registry: TrackRegistry,
    private val io: CoroutineDispatcher,
) {
    private val queries = database.libraryQueries
    private val readers = io.limitedParallelism(4)

    suspend fun scan() = withContext(io) {
        val pending = updateFiles(files.list())
        for (batch in pending.chunked(BATCH)) {
            ensureActive()
            updateTags(batch)
        }
        registry.relink()
        covers.keepOnly(queries.allTracks().executeAsList().mapNotNullTo(HashSet()) { it.artwork_uri })
    }

    /** Renvoie les fichiers dont les tags sont à lire. */
    private fun updateFiles(found: List<AudioFile>): List<AudioFile> = database.transactionWithResult {
        val known = queries.allTracks().executeAsList().associateBy { it.id }
        val lostCovers = known.values.mapNotNullTo(HashSet()) { it.artwork_uri }
            .filterTo(HashSet()) { !covers.exists(it) }
        val now = System.currentTimeMillis()

        val toRead = found.filter { file ->
            val previous = known[file.id]
            val unchanged = previous != null &&
                previous.filename == file.filename &&
                previous.folder == file.folder &&
                previous.modification_time == file.modifiedAt
            if (unchanged) return@filter previous.artwork_uri in lostCovers

            if (previous == null) {
                queries.insertTrack(file.id, file.filename, file.titleFromName, file.folder, now)
            }
            queries.updateFile(
                filename = file.filename,
                folder = file.folder,
                uri = file.path?.let { "file://$it" },
                duration_ms = file.durationMs,
                id = file.id,
            )
            queries.insertFolderPref(file.folder, if (isAutoExcluded(file.folder)) 0 else 1)
            true
        }

        val present = found.mapTo(HashSet()) { it.id }
        (known.keys - present).chunked(MAX_SQL_VARIABLES).forEach(queries::deleteTracks)
        toRead
    }

    private suspend fun updateTags(batch: List<AudioFile>) {
        val results = coroutineScope {
            batch.map { file -> async(readers) { file to readTags(file) } }.awaitAll()
        }
        database.transaction {
            for ((file, result) in results) {
                val (tags, artwork) = result
                val title = tags.title ?: file.titleFromName
                queries.updateTags(
                    title = title,
                    artist = tags.artist,
                    album = tags.album,
                    album_artist = tags.albumArtist,
                    track_no = tags.trackNo?.toLong(),
                    disc_no = tags.discNo?.toLong(),
                    artwork_uri = artwork,
                    modification_time = file.modifiedAt,
                    id = file.id,
                )
                database.playlistsQueries.updateRegistryLabel(
                    title, tags.artist, matchKey(tags.artist, title), file.id,
                )
            }
        }
    }

    /** Un fichier illisible garde son nom comme titre : il ne doit pas bloquer les autres. */
    private fun readTags(file: AudioFile): Pair<ParsedTags, String?> = try {
        val tags = files.readTags(file.id)
        // Sans l'image : seule son adresse est gardée en mémoire.
        tags.copy(picture = null) to tags.picture?.let(covers::save)
    } catch (_: Exception) {
        ParsedTags() to null
    }

    private companion object {
        const val BATCH = 24
    }
}

/** Limite de SQLite sur le nombre de `?` d'une requête, avec de la marge. */
internal const val MAX_SQL_VARIABLES = 500
