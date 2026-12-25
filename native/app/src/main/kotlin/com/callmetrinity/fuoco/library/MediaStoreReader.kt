package com.callmetrinity.fuoco.library

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest

/** Un fichier vu par le MediaStore, avant lecture de ses tags. */
data class AudioFile(
    val id: String,
    val filename: String,
    val path: String?,
    val durationMs: Long?,
    val modifiedAt: Long,
) {
    val folder: String get() = path?.let(::folderOf).orEmpty()
    val titleFromName: String
        get() = filename.lastIndexOf('.').let { if (it > 0) filename.substring(0, it) else filename }
}

/** Ce que le scan attend du téléphone. Interface pour pouvoir le tester sans fichiers. */
interface AudioFiles {
    fun list(): List<AudioFile>
    fun readTags(id: String): ParsedTags
}

class MediaStoreReader(private val context: Context) : AudioFiles {
    /**
     * L'URI est la clé des favoris et des playlists. Android 10 est à part parce que
     * expo-media-library y nommait le volume autrement.
     */
    private val collection: Uri =
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

    @Suppress("DEPRECATION") // DATA : seulement pour afficher et filtrer les dossiers.
    override fun list(): List<AudioFile> {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_MODIFIED,
        )
        val cursor = context.contentResolver.query(collection, projection, null, null, null)
            ?: error("MediaStore indisponible")
        return cursor.use {
            buildList(it.count) {
                while (it.moveToNext()) {
                    add(
                        AudioFile(
                            id = ContentUris.withAppendedId(collection, it.getLong(0)).toString(),
                            filename = it.getString(1) ?: "Fichier inconnu",
                            path = it.getString(2),
                            durationMs = it.getLong(3).takeIf { duration -> duration > 0 },
                            modifiedAt = it.getLong(4) * 1000,
                        ),
                    )
                }
            }
        }
    }

    /** Lit seulement l'en-tête ID3 (pochette comprise) et, s'il manque des champs, les 128 derniers octets. */
    override fun readTags(id: String): ParsedTags {
        val descriptor = context.contentResolver.openFileDescriptor(Uri.parse(id), "r")
            ?: return ParsedTags()
        return descriptor.use { FileInputStream(it.fileDescriptor).channel.use(::readTags) }
    }

    private fun readTags(channel: FileChannel): ParsedTags {
        val size = channel.size()
        var tags = ParsedTags()
        val header = channel.read(0, Id3.HEADER_SIZE)
        if (Id3.hasV2(header)) {
            val available = (size - Id3.HEADER_SIZE).coerceAtMost(MAX_TAG_SIZE).toInt()
            val body = channel.read(Id3.HEADER_SIZE.toLong(), Id3.v2BodySize(header).coerceAtMost(available))
            tags = Id3.parseV2(header, body)
        }
        if (size >= Id3.V1_SIZE && (tags.title == null || tags.artist == null || tags.album == null)) {
            Id3.parseV1(channel.read(size - Id3.V1_SIZE, Id3.V1_SIZE))?.let { tags = tags.orElse(it) }
        }
        return tags
    }

    private fun FileChannel.read(position: Long, length: Int): ByteArray {
        val buffer = ByteBuffer.allocate(length.coerceAtLeast(0))
        while (buffer.hasRemaining()) {
            if (read(buffer, position + buffer.position()) < 0) break
        }
        return buffer.array().copyOf(buffer.position())
    }

    private companion object {
        /** Un tag annoncé plus gros est abîmé : inutile de charger le fichier entier en mémoire. */
        const val MAX_TAG_SIZE = 32L * 1024 * 1024
    }
}

/**
 * Pochettes extraites des fichiers, dans le cache de l'app.
 *
 * Le nom est l'empreinte du contenu : les titres d'un même album partagent un seul fichier, et une
 * pochette changée porte un autre nom (donc pas d'ancienne image servie par le cache d'affichage).
 */
class CoverStore(private val directory: File) {
    fun save(picture: Picture): String? {
        if (picture.data.isEmpty()) return null
        val hash = MessageDigest.getInstance("SHA-1").digest(picture.data)
            .joinToString("") { "%02x".format(it) }
        val extension = when (picture.mime) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        val file = File(directory, "$hash.$extension")
        if (!file.exists()) {
            directory.mkdirs()
            val temporary = File.createTempFile("cover", null, directory)
            temporary.writeBytes(picture.data)
            temporary.renameTo(file)
        }
        return uriOf(file)
    }

    fun exists(uri: String): Boolean = File(uri.removePrefix(FILE_SCHEME)).exists()

    /** Supprime les pochettes qui ne servent plus à aucun morceau. */
    fun keepOnly(uris: Set<String>) {
        directory.listFiles()?.forEach { if (uriOf(it) !in uris) it.delete() }
    }

    fun size(): Long = directory.listFiles()?.sumOf { it.length() } ?: 0

    fun clear() {
        directory.deleteRecursively()
    }

    private fun uriOf(file: File) = FILE_SCHEME + file.absolutePath

    private companion object {
        const val FILE_SCHEME = "file://"
    }
}
