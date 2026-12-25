package com.callmetrinity.fuoco.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.db.AfterVersion
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.callmetrinity.fuoco.db.FuocoDatabase
import java.io.File

/** La base vient d'une version de Fuoco trop ancienne pour être reprise sans perte. */
class UnsupportedDatabaseException(version: Long) :
    IllegalStateException("Base Fuoco en version $version : installer d'abord la 3.0.0.")

/**
 * Ouvre la base de l'app, celle de la version React Native comprise.
 *
 * expo-sqlite rangeait `fuoco.db` dans `files/SQLite` et non dans le dossier `databases`
 * d'Android. On garde cet emplacement : une mise à jour par-dessus la 3.x ouvre donc le même
 * fichier, sans copie à réussir.
 */
object DatabaseFactory {
    fun file(context: Context): File = File(context.filesDir, "SQLite/fuoco.db")

    fun driver(context: Context, file: File = file(context)): AndroidSqliteDriver {
        file.parentFile?.mkdirs()
        return AndroidSqliteDriver(
            schema = LegacyCompatibleSchema,
            context = context,
            name = file.absolutePath,
            callback = object : AndroidSqliteDriver.Callback(LegacyCompatibleSchema) {
                override fun onConfigure(db: SupportSQLiteDatabase) {
                    db.enableWriteAheadLogging()
                }
            },
        )
    }
}

/**
 * Schéma SQLDelight raccordé à la numérotation de l'app React Native, arrêtée à la version 17.
 */
internal object LegacyCompatibleSchema : SqlSchema<QueryResult.Value<Unit>> {
    override val version: Long = 17

    /** Première version dont les playlists portent des identifiants partagés et les favoris existent. */
    private const val OLDEST_SUPPORTED = 8L

    override fun create(driver: SqlDriver): QueryResult.Value<Unit> =
        FuocoDatabase.Schema.create(driver)

    override fun migrate(
        driver: SqlDriver,
        oldVersion: Long,
        newVersion: Long,
        vararg callbacks: AfterVersion,
    ): QueryResult.Value<Unit> {
        if (oldVersion < OLDEST_SUPPORTED) throw UnsupportedDatabaseException(oldVersion)

        // Colonnes ajoutées à des tables existantes, avant `create` qui les indexe.
        if (oldVersion == 14L) {
            driver.execute(null, "ALTER TABLE play_events ADD COLUMN search_key TEXT", 0)
        }
        if (oldVersion < 16) {
            driver.execute(null, "ALTER TABLE tracks ADD COLUMN first_seen_at INTEGER", 0)
            driver.execute(
                null,
                "UPDATE tracks SET first_seen_at = COALESCE(creation_time, modification_time)",
                0,
            )
        }

        // Tables et index manquants : toutes les instructions sont en IF NOT EXISTS.
        FuocoDatabase.Schema.create(driver)

        // Reliquats de l'enrichissement MusicBrainz, abandonné en v17.
        for (table in listOf("track_enrichment", "track_tag_backup", "release_tracklist")) {
            driver.execute(null, "DROP TABLE IF EXISTS $table", 0)
        }
        return QueryResult.Unit
    }
}
