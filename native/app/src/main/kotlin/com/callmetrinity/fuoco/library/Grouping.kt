package com.callmetrinity.fuoco.library

import androidx.compose.runtime.Immutable

/** Séparateur interne des clés d'album, jamais affiché. */
private const val SEPARATOR = '\u0000'

@Immutable
data class Album(
    val key: String,
    val title: String,
    val artist: String,
    val trackCount: Int,
    val artworkUri: String?,
)

@Immutable
data class Artist(
    val name: String,
    val trackCount: Int,
    val albumCount: Int,
    val artworkUri: String?,
)

@Immutable
data class Disc(val number: Int?, val tracks: List<Track>)

enum class TrackSort(val setting: String) {
    Title("title"),
    Artist("artist"),
    Recent("recent");

    companion object {
        fun fromSetting(value: String?) = entries.firstOrNull { it.setting == value } ?: Title
    }
}

/**
 * Ne coupe que sur feat/ft/featuring : couper sur « , » ou « & » casserait des noms de groupe
 * (« Earth, Wind & Fire »).
 */
private val featuring = Regex(
    "\\s*[(\\[]\\s*(?:feat|ft|featuring)\\.?\\s+[^)\\]]*[)\\]]|\\s+(?:feat|ft|featuring)\\.?\\s+.*$",
    RegexOption.IGNORE_CASE,
)

fun stripFeaturing(name: String): String =
    name.replace(featuring, "").trim().ifEmpty { name.trim() }

/** Sans le featuring, pour qu'un titre avec invité reste dans le même album que les autres. */
fun albumArtistOf(track: Track): String {
    val raw = track.albumArtist?.trim().orEmpty().ifEmpty { track.artist?.trim().orEmpty() }
    return if (raw.isEmpty()) UNKNOWN_ARTIST else stripFeaturing(raw)
}

fun albumKey(albumArtist: String, album: String): String = "$albumArtist$SEPARATOR$album"

fun albumKeyOf(track: Track): String = albumKey(albumArtistOf(track), track.displayAlbum)

fun buildAlbums(tracks: List<Track>): List<Album> =
    tracks.groupBy(::albumKeyOf)
        .map { (key, group) ->
            Album(
                key = key,
                title = group.first().displayAlbum,
                artist = albumArtistOf(group.first()),
                trackCount = group.size,
                artworkUri = group.firstNotNullOfOrNull { it.artworkUri },
            )
        }
        .sortedWith { a, b -> compareFolded(a.artist, b.artist).ifZero { compareFolded(a.title, b.title) } }

private val byDiscThenTrack = Comparator<Track> { a, b ->
    (a.discNo ?: Int.MAX_VALUE).compareTo(b.discNo ?: Int.MAX_VALUE)
        .ifZero { (a.trackNo ?: Int.MAX_VALUE).compareTo(b.trackNo ?: Int.MAX_VALUE) }
        .ifZero { compareFolded(a.title, b.title) }
}

fun tracksForAlbum(tracks: List<Track>, key: String): List<Track> =
    tracks.filter { albumKeyOf(it) == key }.sortedWith(byDiscThenTrack)

/** Découpe un album déjà trié en disques. Un seul élément pour un album simple. */
fun groupByDisc(albumTracks: List<Track>): List<Disc> {
    val discs = mutableListOf<Disc>()
    for (track in albumTracks) {
        val last = discs.lastOrNull()
        if (last != null && last.number == track.discNo) {
            discs[discs.lastIndex] = last.copy(tracks = last.tracks + track)
        } else {
            discs += Disc(track.discNo, listOf(track))
        }
    }
    return discs
}

fun orderArtistTracks(tracks: List<Track>): List<Track> =
    tracks.sortedWith { a, b ->
        compareFolded(a.displayAlbum, b.displayAlbum).ifZero { byDiscThenTrack.compare(a, b) }
    }

fun sortTracks(tracks: List<Track>, sort: TrackSort): List<Track> = when (sort) {
    TrackSort.Title -> tracks.sortedWith { a, b -> compareFolded(a.title, b.title) }
    TrackSort.Artist -> tracks.sortedWith { a, b ->
        compareFolded(a.displayArtist, b.displayArtist).ifZero { compareFolded(a.title, b.title) }
    }
    TrackSort.Recent -> tracks.sortedWith { a, b ->
        (b.addedAt ?: 0).compareTo(a.addedAt ?: 0).ifZero { compareFolded(a.title, b.title) }
    }
}

fun filterTracks(tracks: List<Track>, query: String): List<Track> {
    val needle = normalizeForSearch(query)
    if (needle.isEmpty()) return tracks
    return tracks.filter {
        needle in foldKey(it.title) || needle in foldKey(it.displayArtist) || needle in foldKey(it.displayAlbum)
    }
}

fun filterArtists(artists: List<Artist>, query: String): List<Artist> {
    val needle = normalizeForSearch(query)
    return if (needle.isEmpty()) artists else artists.filter { needle in foldKey(it.name) }
}

fun filterAlbums(albums: List<Album>, query: String): List<Album> {
    val needle = normalizeForSearch(query)
    if (needle.isEmpty()) return albums
    return albums.filter { needle in foldKey(it.title) || needle in foldKey(it.artist) }
}

private inline fun Int.ifZero(other: () -> Int): Int = if (this != 0) this else other()
