package com.callmetrinity.fuoco.account

import com.callmetrinity.fuoco.db.FuocoDatabase
import java.util.Base64
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Compte facultatif : il ne sert qu'à synchroniser playlists et écoutes.
 *
 * Seul un refus explicite du serveur ferme la session. Une panne de réseau la laisse intacte.
 */
class Account(
    database: FuocoDatabase,
    private val api: Api,
    private val store: SessionStore,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val queries = database.syncQueries
    private val mutex = Mutex()
    private val _session = MutableStateFlow<Session?>(null)

    /** `null` sans connexion. */
    val session: StateFlow<Session?> = _session.asStateFlow()

    private val loading = scope.launch(io) { _session.value = store.load() }

    /**
     * Connecte. Renvoie `false`, sans rien changer, si les playlists et écoutes de ce téléphone
     * viennent d'un autre compte : rappeler avec [replaceData] une fois l'effacement accepté.
     */
    suspend fun signIn(email: String, password: String, replaceData: Boolean = false): Boolean {
        val tokens = api.login(email, password)
        val userId = userIdOf(tokens.token) ?: throw ApiException(502, "Réponse du serveur inattendue.")
        loading.join()
        return mutex.withLock {
            withContext(io) {
                val owner = queries.syncState(OWNER).executeAsOneOrNull()?.value_
                if (owner != null && owner != userId) {
                    if (!replaceData) return@withContext false
                    queries.wipeAccountData()
                }
                queries.setSyncState(OWNER, userId)
                keep(Session(email, tokens.token, tokens.refreshToken))
                true
            }
        }
    }

    suspend fun signUp(email: String, password: String, displayName: String?) =
        api.register(email, password, displayName)

    /** Les données restent sur le téléphone. */
    suspend fun signOut() {
        loading.join()
        mutex.withLock { withContext(io) { keep(null) } }
    }

    /** Un jeton valide, renouvelé au besoin. `null` sans session, ou si le serveur vient de la refuser. */
    suspend fun accessToken(): String? {
        loading.join()
        return mutex.withLock {
            val current = _session.value ?: return@withLock null
            if (expiryOf(current.accessToken) > now() + EXPIRY_MARGIN_MS) return@withLock current.accessToken
            try {
                val tokens = api.refresh(current.refreshToken)
                withContext(io) {
                    keep(current.copy(accessToken = tokens.token, refreshToken = tokens.refreshToken))
                }
                tokens.token
            } catch (e: ApiException) {
                if (e.status !in 400..499 || e.status == 429) throw e
                withContext(io) { keep(null) }
                null
            }
        }
    }

    private fun keep(session: Session?) {
        store.save(session)
        _session.value = session
    }

    private companion object {
        const val OWNER = "user_id"
        const val EXPIRY_MARGIN_MS = 30_000L
    }
}

/** Contenu du jeton, lu sans vérifier sa signature : c'est le serveur qui fait foi. */
private fun claimsOf(token: String): JsonObject? = try {
    val payload = token.split('.')[1]
    Json.parseToJsonElement(Base64.getUrlDecoder().decode(payload).decodeToString()) as? JsonObject
} catch (_: IllegalArgumentException) {
    null
} catch (_: IndexOutOfBoundsException) {
    null
}

/** 0 si la date est illisible : le jeton sera alors renouvelé. */
internal fun expiryOf(token: String): Long =
    (claimsOf(token)?.get("exp") as? JsonPrimitive)?.longOrNull?.times(1000) ?: 0

internal fun userIdOf(token: String): String? {
    val claims = claimsOf(token) ?: return null
    return listOf("sub", "username", "id").firstNotNullOfOrNull { name ->
        (claims[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
    }
}
