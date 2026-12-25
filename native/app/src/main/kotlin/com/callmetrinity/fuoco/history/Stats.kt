package com.callmetrinity.fuoco.history

import androidx.compose.runtime.Immutable
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

enum class Period(val label: String) {
    FourWeeks("4 semaines"),
    SixMonths("6 mois"),
    All("Toujours");

    /** Premier jour compris dans la période. */
    fun firstDay(today: LocalDate): LocalDate? = when (this) {
        FourWeeks -> today.minusDays(27)
        SixMonths -> today.minusMonths(6)
        All -> null
    }
}

data class PlayTime(val startedAt: Long, val playedMs: Long)

@Immutable
data class TrendBar(val label: String, val playedMs: Long)

private val shortMonths =
    listOf("janv.", "févr.", "mars", "avr.", "mai", "juin", "juil.", "août", "sept.", "oct.", "nov.", "déc.")

private fun dayLabel(day: LocalDate) = "${day.dayOfMonth}/${day.monthValue}"

/** Temps d'écoute par jour (4 semaines), par semaine (6 mois) ou par mois (toujours), trous compris. */
fun buildTrend(plays: List<PlayTime>, period: Period, today: LocalDate, zone: ZoneId): List<TrendBar> {
    val byDay = HashMap<LocalDate, Long>()
    for (play in plays) {
        byDay.merge(Instant.ofEpochMilli(play.startedAt).atZone(zone).toLocalDate(), play.playedMs, Long::plus)
    }
    return when (period) {
        Period.FourWeeks -> (27L downTo 0).map { ago ->
            val day = today.minusDays(ago)
            TrendBar(dayLabel(day), byDay[day] ?: 0)
        }
        Period.SixMonths -> (25L downTo 0).map { ago ->
            val first = today.minusDays(ago * 7 + 6)
            TrendBar(dayLabel(first), (0L..6).sumOf { byDay[first.plusDays(it)] ?: 0 })
        }
        Period.All -> {
            val byMonth = byDay.entries.groupBy({ YearMonth.from(it.key) }, { it.value }).mapValues { it.value.sum() }
            val first = byMonth.keys.minOrNull() ?: return emptyList()
            generateSequence(first) { it.plusMonths(1) }.takeWhile { it <= YearMonth.from(today) }
                .map { TrendBar("${shortMonths[it.monthValue - 1]} ${it.year % 100}", byMonth[it] ?: 0) }
                .toList()
        }
    }
}

/** Temps d'écoute par jour de la semaine (lundi en tête) et tranche de trois heures. */
fun buildHabits(plays: List<PlayTime>, zone: ZoneId): List<List<Long>> {
    val grid = List(7) { LongArray(8) }
    for (play in plays) {
        val time = Instant.ofEpochMilli(play.startedAt).atZone(zone)
        grid[time.dayOfWeek.value - 1][time.hour / 3] += play.playedMs
    }
    return grid.map(LongArray::toList)
}
