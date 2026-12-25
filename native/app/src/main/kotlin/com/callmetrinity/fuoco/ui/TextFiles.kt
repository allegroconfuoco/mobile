package com.callmetrinity.fuoco.ui

import android.content.ContentResolver
import android.net.Uri
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Certains gestionnaires de fichiers ne reconnaissent pas le type d'un .json. */
val jsonMimeTypes = arrayOf("application/json", "text/*", "application/octet-stream")

suspend fun ContentResolver.writeText(uri: Uri, content: String): Boolean = withContext(Dispatchers.IO) {
    try {
        openOutputStream(uri, "wt")?.use { it.write(content.toByteArray()) } != null
    } catch (_: IOException) {
        false
    }
}

/** `null` si le fichier n'a pas pu être lu. */
suspend fun ContentResolver.readText(uri: Uri): String? = withContext(Dispatchers.IO) {
    try {
        openInputStream(uri)?.use { it.readBytes().decodeToString() }
    } catch (_: IOException) {
        null
    }
}
