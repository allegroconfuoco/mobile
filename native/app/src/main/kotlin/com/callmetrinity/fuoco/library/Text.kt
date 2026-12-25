package com.callmetrinity.fuoco.library

import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Minuscules sans accents, pour chercher et comparer (« riviere » trouve « Rivière »).
 *
 * Sert aussi à rapprocher les pistes entre appareils (`match_key` en base et côté serveur) :
 * changer cette règle casserait les rapprochements existants.
 */
fun normalizeForSearch(value: String): String {
    val lower = value.lowercase(Locale.ROOT)
    if (lower.all { it.code < 0x80 }) return lower.trim()
    return buildString(lower.length) {
        for (c in Normalizer.normalize(lower, Normalizer.Form.NFD)) {
            if (c.code !in 0x0300..0x036F) append(c)
        }
    }.trim()
}

private val foldCache = ConcurrentHashMap<String, String>()

/** [normalizeForSearch] mémorisé, réservé aux textes de la bibliothèque (nombre borné). */
fun foldKey(value: String): String = foldCache.getOrPut(value) { normalizeForSearch(value) }

/** Ordre alphabétique sans tenir compte de la casse ni des accents. */
fun compareFolded(a: String, b: String): Int = foldKey(a).compareTo(foldKey(b))

fun matchKey(artist: String?, title: String?): String =
    normalizeForSearch("${artist.orEmpty()} ${title.orEmpty()}")
