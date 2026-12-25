package com.callmetrinity.fuoco.playlists

import androidx.compose.runtime.Immutable
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.library.normalizeForSearch
import java.util.zip.CRC32
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** La réponse importée ne contient aucune playlist lisible. */
class UnreadablePlaylistsException(override val message: String) : Exception(message)

/** Une playlist lue dans une réponse, pas encore créée. [missing] : titres absents de la bibliothèque. */
@Immutable
data class ProposedPlaylist(val name: String, val tracks: List<Track>, val missing: List<String>)

private const val CODE_LENGTH = 5
private const val CODE_ALPHABET = "0123456789abcdefghjkmnpqrstvwxyz"
private const val MAX_NAME_LENGTH = 100
private const val FALLBACK_NAME = "Playlist importée"
private val codePattern = Regex("[0-9a-z]{$CODE_LENGTH}")

/**
 * Code court d'un morceau, tiré de son artiste et de son titre : il reste le même d'un export à
 * l'autre, sans rien enregistrer. Deux morceaux peuvent partager un code, le titre les départage.
 */
internal fun trackCode(track: Track): String {
    val crc = CRC32().apply { update(normalizeForSearch(labelOf(track)).toByteArray()) }.value
    return String(CharArray(CODE_LENGTH) { CODE_ALPHABET[((crc shr (5 * it)) and 31).toInt()] })
}

private fun labelOf(track: Track) = "${track.displayArtist} - ${track.title}"

/**
 * La bibliothèque en texte, précédée de la consigne : le fichier se suffit à lui-même.
 *
 * [favorites] et [playCounts] sont nuls quand l'utilisateur préfère ne pas les partager.
 */
fun exportForAssistant(tracks: List<Track>, favorites: Set<String>?, playCounts: Map<String, Int>?): String = buildString {
    val columns = listOfNotNull(
        "code", "artiste", "titre", "album", "durée",
        "favori".takeIf { favorites != null }, "écoutes".takeIf { playCounts != null },
    )
    append(
        """
        Voici ma bibliothèque musicale, exportée de l'application Fuoco. Crée les playlists que je te demande, uniquement avec des morceaux de cette liste. Si je n'ai pas encore dit lesquelles je veux, demande-le-moi.

        Réponds avec un seul bloc de code JSON, de cette forme :

        {
          "playlists": [
            {
              "name": "Nom de la playlist",
              "tracks": [
                { "id": "code du morceau", "title": "Artiste - Titre" }
              ]
            }
          ]
        }

        Règles :
        - "id" est le code en début de ligne, recopié exactement. N'en invente jamais.
        - "title" reprend l'artiste et le titre de la même ligne : il sert à vérifier le code.
        - Un morceau n'apparaît qu'une fois par playlist, mais peut figurer dans plusieurs.
        - L'ordre des morceaux est celui de la lecture.


        """.trimIndent(),
    )
    append("Morceaux (${tracks.size}), un par ligne : ").append(columns.joinToString(" | ")).append("\n\n")
    for (track in tracks) {
        val fields = listOfNotNull(
            trackCode(track),
            track.displayArtist,
            track.title,
            track.album.orEmpty(),
            track.durationMs?.let(::clock).orEmpty(),
            favorites?.let { if (track.id in it) "oui" else "" },
            playCounts?.let { (it[track.id] ?: 0).toString() },
        )
        fields.joinTo(this, " | ", postfix = "\n") { it.replace(separators, " ").trim() }
    }
}

private val separators = Regex("[|\\s]+")

private fun clock(ms: Long): String = "${ms / 60_000}:${(ms / 1000 % 60).toString().padStart(2, '0')}"

/** Lit la réponse d'un assistant et retrouve ses morceaux dans [library]. Ne crée rien. */
fun readPlaylists(text: String, library: List<Track>): List<ProposedPlaylist> {
    val wanted = parse(text)
    if (wanted.isEmpty()) throw UnreadablePlaylistsException("Aucune playlist trouvée. Il faut la réponse complète, au format JSON.")
    val matcher = TrackMatcher(library)
    return wanted.map { playlist ->
        val found = LinkedHashMap<String, Track>()
        val missing = LinkedHashSet<String>()
        for (entry in playlist.tracks) {
            val track = matcher.find(entry)
            if (track != null) found.putIfAbsent(track.id, track) else missing += entry.label ?: entry.code ?: continue
        }
        ProposedPlaylist(playlist.name, found.values.toList(), missing.toList())
    }
}

private class WantedPlaylist(val name: String, val tracks: List<WantedTrack>)

private class WantedTrack(val code: String?, val label: String?)

private val codeBlock = Regex("```[^\\n]*\\n(.*?)```", RegexOption.DOT_MATCHES_ALL)

/** Une réponse mêle souvent phrases et JSON, parfois un bloc par playlist. */
private fun parse(text: String): List<WantedPlaylist> {
    val blocks = codeBlock.findAll(text).map { it.groupValues[1] }.toList()
    return blocks.flatMap(::parseJson).ifEmpty { parseJson(text) }
}

private fun parseJson(text: String): List<WantedPlaylist> {
    val start = text.indexOfFirst { it == '{' || it == '[' }
    val end = text.indexOfLast { it == '}' || it == ']' }
    if (start < 0 || end < start) return emptyList()
    val root = try {
        Json.parseToJsonElement(text.substring(start, end + 1))
    } catch (_: SerializationException) {
        return emptyList()
    }
    val playlists = when (root) {
        is JsonArray -> root
        is JsonObject -> root["playlists"] as? JsonArray ?: listOf(root)
        else -> emptyList()
    }
    return playlists.mapNotNull(::toPlaylist)
}

private fun toPlaylist(element: JsonElement): WantedPlaylist? {
    val playlist = element as? JsonObject ?: return null
    val tracks = playlist["tracks"] as? JsonArray ?: return null
    return WantedPlaylist(
        playlist.text("name")?.take(MAX_NAME_LENGTH) ?: FALLBACK_NAME,
        tracks.mapNotNull(::toTrack),
    )
}

private fun toTrack(element: JsonElement): WantedTrack? = when (element) {
    is JsonObject -> {
        val label = listOfNotNull(element.text("artist"), element.text("title")).joinToString(" - ").ifEmpty { null }
        val code = element.text("id")?.lowercase()
        if (code == null && label == null) null else WantedTrack(code, label)
    }
    is JsonNull -> null
    is JsonPrimitive -> element.content.trim().ifEmpty { null }?.let {
        if (codePattern.matches(it.lowercase())) WantedTrack(it.lowercase(), null) else WantedTrack(null, it)
    }
    is JsonArray -> null
}

private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim()?.ifEmpty { null }

/**
 * Retrouve un morceau par son code et son titre. Une IA peut se tromper sur l'un comme sur l'autre :
 * un code n'est suivi que si le titre annoncé lui ressemble.
 */
private class TrackMatcher(library: List<Track>) {
    private val byCode = library.groupBy(::trackCode)
    private val byLabel = library.groupBy { wordsKey(labelOf(it)) }
    private val byLooseLabel = library.groupBy { wordsKey(withoutExtras(labelOf(it))) }

    fun find(wanted: WantedTrack): Track? {
        val candidates = byCode[wanted.code].orEmpty()
        val label = wanted.label ?: return candidates.firstOrNull()

        val sameLabel = byLabel[wordsKey(label)].orEmpty()
        if (sameLabel.isNotEmpty()) return sameLabel.firstOrNull { it in candidates } ?: sameLabel.first()

        candidates.firstOrNull { resembles(it, label) }?.let { return it }

        // « Titre (Remastered) » pour « Titre » : accepté s'il n'y a pas à choisir entre deux versions.
        val loose = byLooseLabel[wordsKey(withoutExtras(label))].orEmpty()
        return loose.firstOrNull()?.takeIf { loose.distinctBy(::trackCode).size == 1 }
    }

    private fun resembles(track: Track, label: String): Boolean {
        val title = words(withoutExtras(track.title)).ifEmpty { words(track.title) }
        val announced = words(label)
        return title.isEmpty() || title.count { it in announced } * 2 >= title.size
    }
}

private val extras = Regex("\\([^)]*\\)|\\[[^]]*]|\\b(?:feat|ft|featuring)\\b.*?(?= - |$)", RegexOption.IGNORE_CASE)
private val notWord = Regex("[^\\p{L}\\p{N}]+")

private fun withoutExtras(value: String): String = value.replace(extras, " ")

private fun words(value: String): Set<String> =
    normalizeForSearch(value).split(notWord).filterTo(LinkedHashSet()) { it.isNotEmpty() }

/** Sans ponctuation ni ordre : « Titre - Artiste » vaut « Artiste - Titre ». */
private fun wordsKey(value: String): String = words(value).ifEmpty { setOf(value.trim()) }.sorted().joinToString(" ")
