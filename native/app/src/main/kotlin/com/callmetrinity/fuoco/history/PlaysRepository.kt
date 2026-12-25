package com.callmetrinity.fuoco.history

import androidx.compose.runtime.Immutable
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.callmetrinity.fuoco.data.TrackRegistry
import com.callmetrinity.fuoco.db.FuocoDatabase
import com.callmetrinity.fuoco.library.UNKNOWN_ARTIST
import com.callmetrinity.fuoco.library.normalizeForSearch
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Une écoute passée. [trackId] est nul si le fichier n'est plus sur ce téléphone. */
@Immutable
data class HistoryEntry(
    val id: String,
    val trackId: String?,
    val title: String?,
    val artist: String?,
    val startedAt: Long,
    val playedMs: Long,
    val skipped: Boolean,
    val artworkUri: String?,
)

/** Une ligne de classement. [artist] accompagne un titre ou un album. */
@Immutable
data class TopEntry(
    val name: String,
    val artist: String?,
    val plays: Int,
    val playedMs: Long,
    val trackId: String? = null,
    val artworkUri: String? = null,
)

@Immutable
data class Dashboard(
    val playedMs: Long,
    val plays: Int,
    val uniqueTracks: Int,
    val skipped: Int,
    /** Titres entendus pour la première fois pendant la période. Nul sur « Toujours ». */
    val discovered: Int?,
    val trend: List<TrendBar>,
    val habits: List<List<Long>>,
    val tracks: List<TopEntry>,
    val artists: List<TopEntry>,
    val albums: List<TopEntry>,
)

/** Une écoute à enregistrer. Le même [id] réécrit la même ligne (pause puis reprise). */
data class Play(
    val id: String,
    val trackId: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val startedAt: Long,
    val playedMs: Long,
    val durationMs: Long?,
    val skipped: Boolean,
    val completed: Boolean,
    val context: String?,
)

class PlaysRepository(
    private val database: FuocoDatabase,
    private val registry: TrackRegistry,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val queries = database.playsQueries

    /** Les plus récentes d'abord. La recherche ignore la casse et les accents. */
    fun history(query: String, from: Long, limit: Int): Flow<List<HistoryEntry>> {
        val needle = normalizeForSearch(query).replace(likeSpecial) { "\\${it.value}" }
        return queries.history(from, "%$needle%", limit.toLong(), 0) { id, trackId, title, artist, startedAt, playedMs, skipped, artwork ->
            HistoryEntry(id, trackId, title, artist, startedAt, playedMs, skipped != 0L, artwork)
        }.asFlow().mapToList(io)
    }

    /** Recalculé à chaque nouvelle écoute, tant que quelqu'un le regarde. */
    fun dashboard(period: Period): Flow<Dashboard> =
        queries.countPlays().asFlow().conflate().map { load(period, LocalDate.now(), ZoneId.systemDefault()) }.flowOn(io)

    internal fun load(period: Period, today: LocalDate, zone: ZoneId): Dashboard {
        val from = period.firstDay(today)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
        val since = from ?: 0
        val totals = queries.totals(since).executeAsOne()
        val times = queries.playTimes(since, ::PlayTime).executeAsList()
        return Dashboard(
            playedMs = totals.played_ms ?: 0,
            plays = totals.plays.toInt(),
            uniqueTracks = totals.unique_tracks.toInt(),
            skipped = (totals.skips ?: 0).toInt(),
            discovered = from?.let { queries.playSpans().executeAsList().count { span -> (span.first_play ?: 0) >= it } },
            trend = buildTrend(times, period, today, zone),
            habits = buildHabits(times, zone),
            tracks = queries.topTracks(since, TOP_LIMIT) { id, title, artist, plays, playedMs, artwork ->
                TopEntry(title ?: "Titre inconnu", artist ?: UNKNOWN_ARTIST, plays.toInt(), playedMs?.toLong() ?: 0, id, artwork)
            }.executeAsList(),
            artists = queries.topArtists(since, TOP_LIMIT) { name, plays, playedMs ->
                TopEntry(name, null, plays.toInt(), playedMs?.toLong() ?: 0)
            }.executeAsList(),
            albums = queries.topAlbums(since, TOP_LIMIT) { name, artist, plays, playedMs ->
                TopEntry(name, artist, plays.toInt(), playedMs?.toLong() ?: 0)
            }.executeAsList(),
        )
    }

    suspend fun delete(id: String) = withContext(io) { queries.deletePlay(System.currentTimeMillis(), id) }

    suspend fun clear() = withContext(io) { queries.clearPlays(System.currentTimeMillis()) }

    /** Nombre d'écoutes par fichier, titres passés exclus. */
    suspend fun counts(): Map<String, Int> = withContext(io) {
        queries.playCounts { trackId, plays -> trackId.orEmpty() to plays.toInt() }.executeAsList().toMap()
    }

    /** Tout l'historique, écoutes retirées comprises (marquées comme telles). */
    suspend fun export(format: ExportFormat): String = withContext(io) {
        val plays = queries.exportPlays().executeAsList()
        when (format) {
            ExportFormat.Json -> exportJson(plays, System.currentTimeMillis())
            ExportFormat.Csv -> exportCsv(plays)
        }
    }

    suspend fun record(play: Play) = withContext(io) {
        database.transaction {
            queries.upsertPlay(
                id = play.id,
                shared_track_id = registry.sharedIdFor(play.trackId),
                local_track_id = play.trackId,
                title = play.title,
                artist = play.artist,
                album = play.album,
                started_at = play.startedAt,
                played_ms = play.playedMs,
                duration_ms = play.durationMs,
                skipped = if (play.skipped) 1 else 0,
                completed = if (play.completed) 1 else 0,
                context = play.context,
                search_key = normalizeForSearch("${play.title} ${play.artist.orEmpty()} ${play.album.orEmpty()}"),
            )
        }
    }

    private companion object {
        const val TOP_LIMIT = 5L
        val likeSpecial = Regex("[\\\\%_]")
    }
}
