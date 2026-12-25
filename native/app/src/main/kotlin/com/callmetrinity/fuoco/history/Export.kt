package com.callmetrinity.fuoco.history

import com.callmetrinity.fuoco.db.ExportPlays
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

enum class ExportFormat(val label: String, val extension: String, val mimeType: String) {
    Csv("CSV", "csv", "text/csv"),
    Json("JSON", "json", "application/json"),
}

private val prettyJson = Json { prettyPrint = true }

/** Même structure que les exports de l'app React Native. */
fun exportJson(plays: List<ExportPlays>, now: Long): String {
    val document: JsonObject = buildJsonObject {
        put("exportedAt", Instant.ofEpochMilli(now).toString())
        put("app", "fuoco")
        put("kind", "play-history")
        put("count", plays.size)
        putJsonArray("events") {
            for (play in plays) addJsonObject {
                put("id", play.id)
                put("sharedTrackId", play.shared_track_id)
                put("title", play.title)
                put("artist", play.artist)
                put("album", play.album)
                put("startedAt", play.started_at)
                put("playedMs", play.played_ms)
                if (play.duration_ms != null) put("durationMs", play.duration_ms) else put("durationMs", JsonNull)
                put("skipped", play.skipped != 0L)
                put("completed", play.completed != 0L)
                put("context", play.context)
                put("deleted", play.deleted_at != null)
                put("startedAtIso", Instant.ofEpochMilli(play.started_at).toString())
            }
        }
    }
    return prettyJson.encodeToString(JsonObject.serializer(), document)
}

fun exportCsv(plays: List<ExportPlays>): String = buildString {
    append("id,sharedTrackId,title,artist,album,startedAtIso,startedAtMs,playedMs,durationMs,skipped,completed,context,deleted")
    for (play in plays) {
        val fields = listOf(
            play.id, play.shared_track_id, play.title, play.artist, play.album,
            Instant.ofEpochMilli(play.started_at), play.started_at, play.played_ms, play.duration_ms,
            play.skipped != 0L, play.completed != 0L, play.context, play.deleted_at != null,
        )
        append('\n')
        fields.joinTo(this, ",") { csvField(it?.toString().orEmpty()) }
    }
}

private fun csvField(value: String): String =
    if (value.any { it in ",\"\n\r" }) "\"${value.replace("\"", "\"\"")}\"" else value
