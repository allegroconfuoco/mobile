package com.callmetrinity.fuoco.library

private val storagePrefix = Regex("^/storage/emulated/\\d+/")
private val appMedia = Regex("/Android/(media|data)/", RegexOption.IGNORE_CASE)
private val nonMusicSegment =
    Regex("(?:^|/)(ringtones?|notifications?|alarms?|ui|sounds?)(?:/|$)", RegexOption.IGNORE_CASE)

fun folderOf(path: String): String {
    val slash = path.lastIndexOf('/')
    return if (slash > 0) path.substring(0, slash) else ""
}

/** `/storage/emulated/0/Music/Rock` devient `Music/Rock`. */
fun displayFolder(folder: String): String =
    folder.replace(storagePrefix, "").trim('/').ifEmpty { "Racine" }

/** Sonneries, notifications et sons d'applications : exclus par défaut, l'utilisateur peut les réinclure. */
fun isAutoExcluded(folder: String): Boolean =
    appMedia.containsMatchIn("$folder/") || nonMusicSegment.containsMatchIn(folder)
