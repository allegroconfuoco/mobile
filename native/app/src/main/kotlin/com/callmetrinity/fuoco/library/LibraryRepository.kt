package com.callmetrinity.fuoco.library

import androidx.compose.runtime.Immutable
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.callmetrinity.fuoco.data.Settings
import com.callmetrinity.fuoco.db.FuocoDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class Folder(val path: String, val name: String, val count: Int, val included: Boolean)

/** Photo cohérente de la bibliothèque. Les regroupements ne sont calculés que si on les affiche. */
@Immutable
class Library(
    /** Tous les morceaux, dossiers exclus compris : une playlist peut en contenir. */
    val all: List<Track> = emptyList(),
    folderPrefs: Map<String, Boolean> = emptyMap(),
    excludedIds: Set<String> = emptySet(),
    val isLoaded: Boolean = true,
) {
    val byId: Map<String, Track> = all.associateBy { it.id }

    val visible: List<Track> = all.filter { folderPrefs[it.folder] != false && it.id !in excludedIds }

    val excluded: List<Track> by lazy { all.filter { it.id in excludedIds } }

    val folders: List<Folder> by lazy {
        all.groupingBy { it.folder }.eachCount()
            .map { (path, count) -> Folder(path, displayFolder(path), count, folderPrefs[path] != false) }
            .sortedWith { a, b -> compareFolded(a.name, b.name) }
    }

    val artistIndex: ArtistIndex by lazy { ArtistIndex(visible) }
    val artists: List<Artist> by lazy { buildArtists(visible, artistIndex) }
    val albums: List<Album> by lazy { buildAlbums(visible) }

    /** Dans l'ordre demandé, sans les morceaux dont le fichier a disparu. */
    fun resolve(ids: List<String>): List<Track> = ids.mapNotNull(byId::get)
}

class LibraryRepository(
    private val database: FuocoDatabase,
    private val settings: Settings,
    private val scanner: LibraryScanner,
    private val covers: CoverStore,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val queries = database.libraryQueries

    val library: StateFlow<Library> = combine(
        queries.allTracks(::toTrack).asFlow().mapToList(io).atMostEvery(300),
        queries.folderPrefs { folder, included -> folder to (included != 0L) }.asFlow().mapToList(io),
        queries.excludedIds().asFlow().mapToList(io),
    ) { tracks, prefs, excluded -> Library(tracks, prefs.toMap(), excluded.toSet()) }
        .onEach { library ->
            // Prépare les autres onglets sans retarder l'affichage des morceaux.
            scope.launch(Dispatchers.Default) {
                library.artists
                library.albums
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, Library(isLoaded = false))

    private val _sort = MutableStateFlow(TrackSort.Title)
    val sort: StateFlow<TrackSort> = _sort.asStateFlow()

    /** `null` tant que la base n'est pas lue, à distinguer d'une bibliothèque vide. */
    val sortedTracks: StateFlow<List<Track>?> = combine(library, _sort) { library, sort ->
        if (library.isLoaded) sortTracks(library.visible, sort) else null
    }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, null)

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _scanFailed = MutableStateFlow(false)
    val scanFailed: StateFlow<Boolean> = _scanFailed.asStateFlow()

    private var scanJob: Job? = null
    private var lastScanAt = 0L

    init {
        scope.launch(io) { _sort.value = TrackSort.fromSetting(settings[Settings.TRACK_SORT]) }
    }

    fun setSort(sort: TrackSort) {
        _sort.value = sort
        scope.launch(io) { settings[Settings.TRACK_SORT] = sort.setting }
    }

    /** Au retour dans l'app : des fichiers ont pu être ajoutés, mais pas la peine de scanner sans arrêt. */
    fun scanIfStale(now: Long = System.currentTimeMillis()) {
        if (now - lastScanAt >= MIN_SCAN_INTERVAL_MS) scan()
    }

    fun scan(): Job {
        lastScanAt = System.currentTimeMillis()
        val previous = scanJob
        return scope.launch {
            previous?.cancelAndJoin()
            _isScanning.value = true
            try {
                scanner.scan()
                _scanFailed.value = false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _scanFailed.value = true
            } finally {
                _isScanning.value = false
            }
        }.also { scanJob = it }
    }

    suspend fun coverCacheSize(): Long = withContext(io) { covers.size() }

    /** Efface les pochettes et relit tous les tags. Favoris, playlists et écoutes n'y sont pour rien. */
    suspend fun rebuildCache() {
        scanJob?.cancelAndJoin()
        withContext(io) {
            covers.clear()
            queries.invalidateTags()
        }
        scan().join()
    }

    suspend fun setFolderIncluded(path: String, included: Boolean) = withContext(io) {
        queries.setFolderPref(path, if (included) 1 else 0)
    }

    suspend fun exclude(ids: List<String>) = withContext(io) {
        database.transaction { ids.forEach(queries::excludeTrack) }
    }

    suspend fun include(ids: List<String>) = withContext(io) {
        database.transaction { ids.chunked(MAX_SQL_VARIABLES).forEach(queries::includeTracks) }
    }

    /** Après suppression des fichiers. Les playlists gardent l'entrée, devenue indisponible. */
    suspend fun forget(ids: List<String>) = withContext(io) {
        database.transaction {
            ids.chunked(MAX_SQL_VARIABLES).forEach {
                queries.deleteTracks(it)
                queries.includeTracks(it)
            }
        }
    }

    private companion object {
        const val MIN_SCAN_INTERVAL_MS = 30_000L
    }
}

/** La première valeur passe tout de suite, les suivantes sont espacées (la dernière n'est jamais perdue). */
private fun <T> Flow<T>.atMostEvery(milliseconds: Long): Flow<T> = flow {
    conflate().collect {
        emit(it)
        delay(milliseconds)
    }
}

private fun toTrack(
    id: String,
    filename: String,
    title: String,
    folder: String,
    durationMs: Long?,
    modifiedAt: Long?,
    artist: String?,
    album: String?,
    albumArtist: String?,
    trackNo: Long?,
    discNo: Long?,
    artworkUri: String?,
    addedAt: Long?,
) = Track(
    id = id,
    title = title,
    filename = filename,
    folder = folder,
    durationMs = durationMs,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    trackNo = trackNo?.toInt(),
    discNo = discNo?.toInt(),
    artworkUri = artworkUri,
    addedAt = addedAt,
)
