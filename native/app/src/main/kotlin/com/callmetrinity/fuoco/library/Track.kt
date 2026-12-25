package com.callmetrinity.fuoco.library

import androidx.compose.runtime.Immutable

const val UNKNOWN_ARTIST = "Artiste inconnu"
const val UNKNOWN_ALBUM = "Album inconnu"

/** Un fichier audio du téléphone. */
@Immutable
data class Track(
    /** URI `content://` du MediaStore : clé des favoris et des playlists. */
    val id: String,
    /** Titre du tag, sinon nom du fichier sans extension. */
    val title: String,
    val filename: String,
    val folder: String,
    val durationMs: Long?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val trackNo: Int?,
    val discNo: Int?,
    /** Pochette extraite en cache (`file://`). */
    val artworkUri: String?,
    /** Première fois que la bibliothèque a vu ce fichier. */
    val addedAt: Long?,
) {
    val displayArtist: String get() = artist?.trim().orEmpty().ifEmpty { UNKNOWN_ARTIST }
    val displayAlbum: String get() = album?.trim().orEmpty().ifEmpty { UNKNOWN_ALBUM }
}
