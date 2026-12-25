package com.callmetrinity.fuoco

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.callmetrinity.fuoco.data.DatabaseFactory
import com.callmetrinity.fuoco.data.UnsupportedDatabaseException
import com.callmetrinity.fuoco.db.FuocoDatabase
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reprise des bases écrites par l'app React Native.
 *
 * Les fichiers `react-native-v*.db` ont été produits par le vrai `src/library/db.ts` (versions
 * 2.3.0 et 3.0.0), exécuté hors appareil avec un remplaçant d'expo-sqlite.
 */
@RunWith(AndroidJUnit4::class)
class LegacyDatabaseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val directory = File(context.cacheDir, "legacy-test")
    private val file = File(directory, "fuoco.db")

    @Before
    fun prepare() {
        directory.deleteRecursively()
        directory.mkdirs()
    }

    @After
    fun clean() {
        directory.deleteRecursively()
    }

    @Test
    fun opensVersion17WithoutLosingUserData() {
        copyAsset("react-native-v17.db")
        useDatabase { assertUserData(it) }
        assertEquals(17, readVersion())
    }

    @Test
    fun migratesVersion16WithoutLosingUserData() {
        copyAsset("react-native-v16.db")
        useDatabase { assertUserData(it) }
        assertEquals(17, readVersion())
        assertTrue(columns().keys.none { it in setOf("track_enrichment", "track_tag_backup", "release_tracklist") })
    }

    @Test
    fun everyPathEndsWithTheReactNativeSchema() {
        copyAsset("react-native-v17.db")
        val expected = columns()

        file.delete()
        useDatabase { it.libraryQueries.allTracks().executeAsList() }
        assertEquals(expected, columns())

        prepare()
        copyAsset("react-native-v16.db")
        useDatabase { it.libraryQueries.allTracks().executeAsList() }
        assertEquals(expected, columns())
    }

    @Test
    fun refusesOlderDatabasesAndLeavesThemUntouched() {
        SQLiteDatabase.openOrCreateDatabase(file, null).use {
            it.execSQL("CREATE TABLE playlists (id TEXT)")
            it.execSQL("INSERT INTO playlists VALUES ('a')")
            it.version = 4
        }
        assertThrows(UnsupportedDatabaseException::class.java) {
            useDatabase { it.libraryQueries.allTracks().executeAsList() }
        }
        assertEquals(4, readVersion())
        assertEquals(mapOf("playlists" to setOf("id")), columns())
    }

    private fun assertUserData(db: FuocoDatabase) {
        assertEquals(3, db.libraryQueries.allTracks().executeAsList().size)
        assertEquals(listOf(media(2), media(1)), db.libraryQueries.favoriteIds().executeAsList())
        assertEquals("1", db.libraryQueries.setting("playback.shuffle").executeAsOne().value_)

        val playlist = db.playlistsQueries.livePlaylists().executeAsList().single()
        assertEquals("Route", playlist.name)
        assertEquals(2L, playlist.track_count)
        assertEquals(
            listOf(media(2), media(1)),
            db.playlistsQueries.playlistEntries(playlist.id).executeAsList().map { it.local_id },
        )
        assertEquals(1L, db.playsQueries.countPlays().executeAsOne())
    }

    private fun media(id: Int) = "content://media/external/audio/media/$id"

    private fun copyAsset(name: String) {
        instrumentation.context.assets.open(name).use { input ->
            file.outputStream().use(input::copyTo)
        }
    }

    private fun useDatabase(block: (FuocoDatabase) -> Unit) {
        val driver: AndroidSqliteDriver = DatabaseFactory.driver(context, file)
        driver.use { block(FuocoDatabase(it)) }
    }

    private fun readVersion(): Int = open { it.version }

    private fun columns(): Map<String, Set<String>> = open { db ->
        val tables = db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name <> 'android_metadata'",
            null,
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        tables.associateWith { table ->
            db.rawQuery("SELECT name FROM pragma_table_info('$table')", null)
                .use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
        }
    }

    private fun <T> open(block: (SQLiteDatabase) -> T): T =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use(block)
}
