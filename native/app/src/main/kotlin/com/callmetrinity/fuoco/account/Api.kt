package com.callmetrinity.fuoco.account

import com.callmetrinity.fuoco.data.RemoteTrack
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** [message] est affichable tel quel. [status] vaut 0 si le serveur n'a pas pu être joint. */
class ApiException(val status: Int, override val message: String) : Exception(message) {
    val isOffline: Boolean get() = status == 0
}

@Serializable
data class Tokens(val token: String, @SerialName("refresh_token") val refreshToken: String)

@Serializable
data class AppVersion(val minVersion: String, val latestVersion: String, val downloadUrl: String)

// Format propre aux deux adresses de synchronisation (backend/src/Service/*SyncService.php).

@Serializable
data class PlaylistChanges(
    /** `serverTime` du passage précédent, nul la première fois. */
    val since: String?,
    val tracks: List<RemoteTrack>,
    val playlists: List<RemotePlaylist>,
    val playlistTracks: List<RemotePlaylistTrack>,
)

@Serializable
data class PlaylistDelta(
    val serverTime: String,
    val tracks: List<RemoteTrack> = emptyList(),
    val playlists: List<RemotePlaylist> = emptyList(),
    val playlistTracks: List<RemotePlaylistTrack> = emptyList(),
)

@Serializable
data class RemotePlaylist(
    val id: String,
    val name: String?,
    val description: String? = null,
    val deleted: Boolean,
    val updatedAt: String? = null,
)

@Serializable
data class RemotePlaylistTrack(
    val id: String,
    val playlistId: String,
    val trackId: String,
    val position: Long,
    val deleted: Boolean,
    val updatedAt: String? = null,
)

@Serializable
data class PlayChanges(val since: String?, val tracks: List<RemoteTrack>, val events: List<RemotePlay>)

@Serializable
data class PlayDelta(
    val serverTime: String,
    val tracks: List<RemoteTrack> = emptyList(),
    val events: List<RemotePlay> = emptyList(),
)

@Serializable
data class RemotePlay(
    val id: String,
    val trackId: String,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val startedAt: Long,
    val playedMs: Long,
    val durationMs: Long? = null,
    val skipped: Boolean = false,
    val completed: Boolean = false,
    val context: String? = null,
    val deleted: Boolean = false,
    val updatedAt: String? = null,
)

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
private val json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

/** Le backend Fuoco. Six appels JSON : le client HTTP d'Android suffit. */
class Api(private val baseUrl: String, private val io: CoroutineDispatcher = Dispatchers.IO) {
    /** L'inscription ne connecte pas : enchaîner avec [login]. */
    suspend fun register(email: String, password: String, displayName: String?) {
        send("/api/register", encode(buildMap {
            put("email", email)
            put("password", password)
            if (!displayName.isNullOrBlank()) put("displayName", displayName.trim())
        }))
    }

    suspend fun login(email: String, password: String): Tokens = try {
        decode(send("/api/login", encode(mapOf("email" to email, "password" to password))))
    } catch (e: ApiException) {
        throw if (e.status == 401) ApiException(401, "Email ou mot de passe incorrect.") else e
    }

    suspend fun refresh(refreshToken: String): Tokens =
        decode(send("/api/token/refresh", encode(mapOf("refresh_token" to refreshToken))))

    suspend fun syncPlaylists(token: String, changes: PlaylistChanges): PlaylistDelta =
        decode(send("/api/sync/playlists", encode(changes), token))

    suspend fun syncPlays(token: String, changes: PlayChanges): PlayDelta =
        decode(send("/api/sync/plays", encode(changes), token))

    suspend fun appVersion(): AppVersion = decode(send("/api/app/version", body = null))

    private inline fun <reified T> encode(value: T): String = json.encodeToString(value)

    private inline fun <reified T> decode(body: String): T = try {
        json.decodeFromString(body)
    } catch (_: SerializationException) {
        throw ApiException(502, "Réponse du serveur inattendue.")
    }

    /** POST si [body] est fourni, GET sinon. */
    private suspend fun send(path: String, body: String?, token: String? = null): String = withContext(io) {
        val status: Int
        val answer: String
        try {
            val connection = URL(baseUrl + path).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 10_000
                connection.readTimeout = 30_000
                connection.setRequestProperty("Accept", "application/json")
                if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(body.toByteArray()) }
                }
                status = connection.responseCode
                val stream = if (status < 400) connection.inputStream else connection.errorStream
                answer = stream?.use { it.readBytes().decodeToString() }.orEmpty()
            } finally {
                connection.disconnect()
            }
        } catch (_: IOException) {
            throw ApiException(0, "Impossible de joindre le serveur. Vérifie ta connexion.")
        }
        if (status !in 200..299) throw ApiException(status, errorMessage(status, answer))
        answer
    }
}

/** Le détail donné par API Platform ou le module d'authentification, sinon un message général. */
private fun errorMessage(status: Int, body: String): String {
    if (status == 429) return "Trop de tentatives. Réessaie dans une minute."
    val general = "Le serveur a répondu par une erreur ($status)."
    if (status >= 500) return general
    val error = try {
        json.parseToJsonElement(body) as? JsonObject
    } catch (_: SerializationException) {
        null
    }
    val violation = (error?.get("violations") as? JsonArray)?.firstOrNull() as? JsonObject
    return listOf(violation?.get("message"), error?.get("detail"), error?.get("message"))
        .firstNotNullOfOrNull { it.text() } ?: general
}

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
