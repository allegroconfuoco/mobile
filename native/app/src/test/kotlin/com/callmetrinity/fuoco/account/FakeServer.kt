package com.callmetrinity.fuoco.account

import com.callmetrinity.fuoco.data.RemoteTrack
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.time.Instant
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

fun jwt(userId: String, expiresAt: Long): String {
    val payload = """{"id":"$userId","exp":${expiresAt / 1000}}"""
    return "e30." + Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray()) + ".sig"
}

/** Le protocole du backend, en mémoire et sur une vraie connexion HTTP. */
class FakeServer : AutoCloseable {
    private class Stored<T>(val value: T, val revision: Int)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = true }
    private val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private var revision = 0
    private val tracks = HashMap<String, RemoteTrack>()
    private val playlists = LinkedHashMap<String, Stored<RemotePlaylist>>()
    private val rows = LinkedHashMap<String, Stored<RemotePlaylistTrack>>()
    private val plays = LinkedHashMap<String, Stored<RemotePlay>>()

    val url = "http://127.0.0.1:${http.address.port}"
    val requests = mutableListOf<String>()

    /** Si non nul, toutes les réponses portent ce code et ce corps. */
    var failure: Pair<Int, String>? = null
    var tokenLifetimeMs = 3_600_000L

    /** Appelé après lecture de la requête et avant la réponse. */
    var beforeAnswer: () -> Unit = {}

    init {
        http.createContext("/") { exchange -> exchange.use(::answer) }
        http.start()
    }

    override fun close() = http.stop(0)

    private fun answer(exchange: HttpExchange) {
        val path = exchange.requestURI.path
        val body = exchange.requestBody.readBytes().decodeToString()
        requests += path
        val (status, text) = failure ?: when (path) {
            "/api/login", "/api/token/refresh" -> 200 to tokens(body)
            "/api/register" -> 201 to "{}"
            "/api/app/version" -> 200 to """{"minVersion":"3.0.0","latestVersion":"4.1.0","downloadUrl":"https://exemple.fr/fuoco.apk"}"""
            "/api/sync/playlists", "/api/sync/plays" ->
                if (exchange.requestHeaders.getFirst("Authorization")?.startsWith("Bearer ") != true) {
                    401 to "{}"
                } else {
                    200 to if (path.endsWith("plays")) syncPlays(body) else syncPlaylists(body)
                }
            else -> 404 to "{}"
        }
        beforeAnswer()
        val bytes = text.toByteArray()
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.write(bytes)
    }

    private fun tokens(body: String): String {
        val user = (json.parseToJsonElement(body) as JsonObject)["email"]?.jsonPrimitive?.content ?: "moi"
        return """{"token":"${jwt(user, System.currentTimeMillis() + tokenLifetimeMs)}","refresh_token":"r${requests.size}"}"""
    }

    private fun date() = Instant.ofEpochSecond(1_800_000_000L + revision).toString()

    private fun syncPlaylists(body: String): String {
        val changes = json.decodeFromString<PlaylistChanges>(withNulls(body))
        val since = changes.since?.toInt() ?: 0
        revision++
        changes.tracks.forEach { tracks[it.id] = it }
        changes.playlists.forEach { playlists[it.id] = Stored(it.copy(updatedAt = date()), revision) }
        // Comme le vrai : une ligne dont le morceau est inconnu est ignorée.
        changes.playlistTracks.filter { it.trackId in tracks }.forEach { rows[it.id] = Stored(it.copy(updatedAt = date()), revision) }
        val changed = rows.values.filter { it.revision >= since }.map { it.value }
        return json.encodeToString(
            PlaylistDelta("$revision", changed.map { tracks.getValue(it.trackId) }.distinct(), playlists.values.filter { it.revision >= since }.map { it.value }, changed),
        )
    }

    private fun syncPlays(body: String): String {
        val changes = json.decodeFromString<PlayChanges>(withNulls(body))
        val since = changes.since?.toInt() ?: 0
        revision++
        changes.tracks.forEach { tracks[it.id] = it }
        changes.events.filter { it.trackId in tracks }.forEach { plays[it.id] = Stored(it.copy(updatedAt = date()), revision) }
        val changed = plays.values.filter { it.revision >= since }.map { it.value }
        return json.encodeToString(PlayDelta("$revision", changed.map { tracks.getValue(it.trackId) }.distinct(), changed))
    }

    /** L'app omet les champs nuls. */
    private fun withNulls(body: String): String = if ("\"since\"" in body) body else body.replaceFirst("{", "{\"since\":null,")
}

class MemorySessionStore(var session: Session? = null) : SessionStore {
    override fun load() = session
    override fun save(session: Session?) {
        this.session = session
    }
}
