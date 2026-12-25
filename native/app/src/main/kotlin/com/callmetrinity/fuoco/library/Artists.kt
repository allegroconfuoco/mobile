package com.callmetrinity.fuoco.library

import java.util.concurrent.ConcurrentHashMap

private val openingFeaturing = Regex("[(\\[]\\s*(?:feat|ft|featuring)\\.?\\s*", RegexOption.IGNORE_CASE)
private val closingBracket = Regex("[)\\]]")

/** `x`, `vs` et `with` exigent des espaces autour, pour ne pas couper « Malcolm X ». */
private val separators = Regex(
    "\\s*,\\s*|\\s*;\\s*|\\s*&\\s*|\\s*/\\s*|\\s+(?:feat|ft|featuring)\\.?\\s+|\\s+x\\s+|\\s+vs\\.?\\s+|\\s+with\\s+",
    RegexOption.IGNORE_CASE,
)

private val splitCache = ConcurrentHashMap<String, List<String>>()

/** « A feat. B », « A, B », « A & B » donnent [A, B], sans doublon. */
fun splitArtists(name: String): List<String> = splitCache.getOrPut(name) {
    name.replace(openingFeaturing, ", ")
        .replace(closingBracket, " ")
        .split(separators)
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinctBy(::foldKey)
}

/**
 * Rattache les collaborations aux artistes de la bibliothèque.
 *
 * « Fred again.. & Baby Keem » n'est pas un artiste de plus : la piste va chez chacun des deux
 * s'il existe déjà seul. Si aucun n'existe seul, c'est sans doute un nom de groupe (« Earth,
 * Wind & Fire ») et il reste entier.
 */
class ArtistIndex(tracks: List<Track>) {
    /** Nom plié vers la première graphie rencontrée. */
    private val solo: Map<String, String> = buildMap {
        for (track in tracks) {
            val name = splitArtists(track.displayArtist).singleOrNull() ?: continue
            putIfAbsent(foldKey(name), name)
        }
    }

    fun pagesFor(track: Track): List<String> {
        val raw = track.displayArtist
        val parts = splitArtists(raw)
        if (parts.size <= 1) return listOf(solo[foldKey(raw)] ?: raw)
        return parts.mapNotNull { solo[foldKey(it)] }.distinct().ifEmpty { listOf(raw) }
    }
}

fun buildArtists(tracks: List<Track>, index: ArtistIndex): List<Artist> {
    class Group(val name: String) {
        var count = 0
        val albums = HashSet<String>()
        var artwork: String? = null
    }

    val groups = LinkedHashMap<String, Group>()
    for (track in tracks) {
        for (name in index.pagesFor(track)) {
            val group = groups.getOrPut(foldKey(name)) { Group(name) }
            group.count++
            group.albums += albumKeyOf(track)
            if (group.artwork == null) group.artwork = track.artworkUri
        }
    }
    return groups.values
        .map { Artist(it.name, it.count, it.albums.size, it.artwork) }
        .sortedWith { a, b -> compareFolded(a.name, b.name) }
}

fun tracksForArtist(tracks: List<Track>, index: ArtistIndex, name: String): List<Track> {
    val needle = foldKey(name)
    return tracks.filter { track -> index.pagesFor(track).any { foldKey(it) == needle } }
}
