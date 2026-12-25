package com.callmetrinity.fuoco.data

import com.callmetrinity.fuoco.db.FuocoDatabase

/** Préférences rangées dans `app_settings`, avec les clés de l'app React Native. */
class Settings(database: FuocoDatabase) {
    private val queries = database.libraryQueries

    operator fun get(key: String): String? = queries.setting(key).executeAsOneOrNull()?.value_

    operator fun set(key: String, value: String?) {
        if (value == null) queries.deleteSetting(key) else queries.setSetting(key, value)
    }

    companion object {
        const val TRACK_SORT = "library.sort"
        const val REPEAT = "playback.repeat"
        const val SHUFFLE = "playback.shuffle"
        const val SOURCE = "playback.source"
        const val SESSION = "playback.session"
        const val POSITION = "playback.position"
    }
}
