package com.callmetrinity.fuoco.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun countLabel(count: Int, noun: String): String = "$count $noun${if (count > 1) "s" else ""}"

/** Durée d'un morceau : `3:05`. */
fun formatClock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/** Temps d'écoute cumulé : `45 s`, `12 min`, `3 h 05 min`. */
fun formatDuration(ms: Long): String {
    if (ms < 60_000) return "${((ms + 500) / 1000).coerceAtLeast(1)} s"
    val minutes = (ms + 30_000) / 60_000
    if (minutes < 60) return "$minutes min"
    val rest = minutes % 60
    return if (rest > 0) "${minutes / 60} h ${rest.toString().padStart(2, '0')} min" else "${minutes / 60} h"
}

fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes o"
    bytes < 1024 * 1024 -> "${(bytes + 512) / 1024} Ko"
    else -> String.format(Locale.FRANCE, "%.1f Mo", bytes / (1024.0 * 1024.0))
}

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE)
private val dayFormat = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE)

fun formatTime(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    timeFormat.format(Instant.ofEpochMilli(ms).atZone(zone))

fun localDay(ms: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

fun dayLabel(day: LocalDate, today: LocalDate = LocalDate.now()): String = when (day) {
    today -> "Aujourd’hui"
    today.minusDays(1) -> "Hier"
    else -> dayFormat.format(day).replaceFirstChar { it.titlecase(Locale.FRANCE) }
}
