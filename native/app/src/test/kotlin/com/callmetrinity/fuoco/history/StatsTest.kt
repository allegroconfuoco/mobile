package com.callmetrinity.fuoco.history

import com.callmetrinity.fuoco.data.TrackRegistry
import com.callmetrinity.fuoco.memoryDatabase
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val paris = ZoneId.of("Europe/Paris")
private val today = LocalDate.of(2026, 12, 25)

private fun at(text: String) = LocalDateTime.parse(text).atZone(paris).toInstant().toEpochMilli()

class StatsTest {
    private val plays = listOf(
        PlayTime(at("2026-12-25T00:10"), 60_000),
        PlayTime(at("2026-12-24T23:50"), 120_000),
        PlayTime(at("2026-12-24T08:00"), 30_000),
        PlayTime(at("2026-10-05T14:00"), 240_000),
    )

    @Test
    fun `la tendance sur 4 semaines compte par jour local et garde les jours vides`() {
        val bars = buildTrend(plays, Period.FourWeeks, today, paris)
        assertEquals(28, bars.size)
        assertEquals("28/11", bars.first().label)
        assertEquals(TrendBar("25/12", 60_000), bars.last())
        assertEquals(150_000, bars[26].playedMs)
        assertEquals(210_000, bars.sumOf { it.playedMs })
    }

    @Test
    fun `la tendance sur 6 mois finit aujourd'hui, par semaine`() {
        val bars = buildTrend(plays, Period.SixMonths, today, paris)
        assertEquals(26, bars.size)
        assertEquals(TrendBar("19/12", 210_000), bars.last())
        assertEquals(450_000, bars.sumOf { it.playedMs })
    }

    @Test
    fun `la tendance complète va du premier mois à ce mois-ci`() {
        val bars = buildTrend(plays, Period.All, today, paris)
        assertEquals(
            listOf(TrendBar("oct. 26", 240_000), TrendBar("nov. 26", 0), TrendBar("déc. 26", 210_000)),
            bars,
        )
        assertTrue(buildTrend(emptyList(), Period.All, today, paris).isEmpty())
    }

    @Test
    fun `les habitudes commencent le lundi, par tranches de trois heures`() {
        val grid = buildHabits(plays, paris)
        assertEquals(240_000, grid[0][4])
        assertEquals(30_000, grid[3][2])
        assertEquals(120_000, grid[3][7])
        assertEquals(60_000, grid[4][0])
    }

    @Test
    fun `le changement d'heure ne décale pas les jours`() {
        val bars = buildTrend(
            listOf(PlayTime(at("2026-10-25T23:30"), 1_000), PlayTime(at("2026-10-24T00:30"), 2_000)),
            Period.FourWeeks, LocalDate.of(2026, 10, 26), paris,
        )
        assertEquals(listOf<Long>(2_000, 0 + 1_000, 0), bars.takeLast(3).map { it.playedMs })
    }
}

class PlaysRepositoryTest {
    private val database = memoryDatabase()
    private val repository = PlaysRepository(database, TrackRegistry(database), Dispatchers.IO)

    private fun play(id: String, title: String, artist: String, startedAt: String, playedMs: Long, skipped: Boolean = false, album: String? = null) =
        runBlocking {
            database.libraryQueries.insertTrack(title, "$title.mp3", title, "", 1)
            repository.record(Play(id, title, title, artist, album, at(startedAt), playedMs, 300_000, skipped, !skipped, "library"))
        }

    init {
        play("1", "Jóga", "Björk", "2026-12-24T10:00", 200_000, album = "Homogenic")
        play("2", "Jóga", "Björk", "2026-12-25T10:00", 100_000, album = "Homogenic")
        play("3", "Mother", "Pink Floyd", "2026-12-25T11:00", 10_000, skipped = true, album = "The Wall")
        play("4", "Mother", "Pink Floyd", "2026-01-02T11:00", 300_000, album = "The Wall")
        play("5", "100 % vrai", "Test", "2026-01-01T11:00", 50_000)
    }

    @Test
    fun `le tableau de bord agrège la période`() {
        val month = repository.load(Period.FourWeeks, today, paris)
        assertEquals(310_000, month.playedMs)
        assertEquals(3, month.plays)
        assertEquals(2, month.uniqueTracks)
        assertEquals(1, month.skipped)
        // Mother a déjà été entendu en janvier.
        assertEquals(1, month.discovered)
        assertEquals(listOf("Jóga" to 2, "Mother" to 1), month.tracks.map { it.name to it.plays })
        assertEquals(listOf("Björk", "Pink Floyd"), month.artists.map { it.name })
        assertEquals(listOf("Homogenic", "The Wall"), month.albums.map { it.name })

        val all = repository.load(Period.All, today, paris)
        assertEquals(660_000, all.playedMs)
        assertNull(all.discovered)
        assertEquals("Mother", all.tracks.first().name)
    }

    @Test
    fun `une base vide donne un tableau de bord vide`() {
        val empty = memoryDatabase()
        val board = PlaysRepository(empty, TrackRegistry(empty), Dispatchers.IO).load(Period.All, today, paris)
        assertEquals(0, board.plays)
        assertEquals(0, board.playedMs)
        assertTrue(board.trend.isEmpty() && board.tracks.isEmpty())
    }

    @Test
    fun `l'historique se cherche sans accent et se vide`() = runBlocking {
        suspend fun ids(query: String, from: Long = 0) = repository.history(query, from, 200).first().map { it.id }
        assertEquals(listOf("3", "2", "1", "4", "5"), ids(""))
        assertEquals(listOf("2", "1"), ids(" joga"))
        assertEquals(listOf("2", "1"), ids("BJÖRK"))
        assertEquals(listOf("3", "4"), ids("wall"))
        // « % » est un caractère comme un autre.
        assertEquals(listOf("5"), ids("100 %"))
        assertEquals(listOf("3", "2"), ids("", at("2026-12-25T00:00")))

        repository.delete("2")
        assertEquals(listOf("1"), ids("joga"))
        repository.clear()
        assertTrue(ids("").isEmpty())
        assertEquals(0, repository.load(Period.All, today, paris).plays)
    }

    @Test
    fun `l'export garde tout, y compris les écoutes retirées`() = runBlocking {
        repository.delete("2")
        val document = Json.parseToJsonElement(repository.export(ExportFormat.Json)).jsonObject
        assertEquals("5", document["count"]!!.jsonPrimitive.content)
        val events = document["events"]!!.jsonArray.map { it.jsonObject }
        assertEquals("true", events.single { it["id"]!!.jsonPrimitive.content == "2" }["deleted"]!!.jsonPrimitive.content)
        assertEquals("2026-01-01T10:00:00Z", events.first()["startedAtIso"]!!.jsonPrimitive.content)

        val csv = repository.export(ExportFormat.Csv).lines()
        assertEquals(6, csv.size)
        assertEquals("id,sharedTrackId,title,artist,album,startedAtIso,startedAtMs,playedMs,durationMs,skipped,completed,context,deleted", csv[0])
        assertTrue(csv[1].startsWith("5,"))
    }

    @Test
    fun `le CSV protège virgules et guillemets`() = runBlocking {
        play("6", "Oui, \"non\"", "A", "2026-01-03T11:00", 1_000)
        assertTrue(repository.export(ExportFormat.Csv).contains("\"Oui, \"\"non\"\"\""))
    }
}
