package com.callmetrinity.fuoco

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.callmetrinity.fuoco.db.FuocoDatabase
import com.callmetrinity.fuoco.library.Track

fun memoryDatabase(): FuocoDatabase {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    FuocoDatabase.Schema.create(driver)
    return FuocoDatabase(driver)
}

fun track(
    title: String,
    artist: String? = null,
    album: String? = null,
    albumArtist: String? = null,
    trackNo: Int? = null,
    discNo: Int? = null,
    addedAt: Long? = null,
    durationMs: Long? = 200_000,
    id: String = "content://media/external/audio/media/$title",
) = Track(
    id = id,
    title = title,
    filename = "$title.mp3",
    folder = "/storage/emulated/0/Music",
    durationMs = durationMs,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    trackNo = trackNo,
    discNo = discNo,
    artworkUri = null,
    addedAt = addedAt,
)
