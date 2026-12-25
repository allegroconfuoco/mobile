package com.callmetrinity.fuoco.library

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.callmetrinity.fuoco.db.FuocoDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

class FavoritesRepository(
    private val database: FuocoDatabase,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val queries = database.libraryQueries

    /** Du plus récemment ajouté au plus ancien. */
    val ids: StateFlow<Set<String>> = queries.favoriteIds().asFlow().mapToList(io)
        .map { it.toSet() }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    suspend fun add(trackIds: List<String>) = withContext(io) {
        val now = System.currentTimeMillis()
        // À l'envers : à date égale, le premier du lot doit rester le premier affiché.
        database.transaction { trackIds.asReversed().forEach { queries.insertFavorite(it, now) } }
    }

    suspend fun remove(trackIds: List<String>) = withContext(io) {
        database.transaction { trackIds.chunked(MAX_SQL_VARIABLES).forEach(queries::deleteFavorites) }
    }
}
