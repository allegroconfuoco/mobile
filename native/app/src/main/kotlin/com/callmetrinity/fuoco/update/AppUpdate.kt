package com.callmetrinity.fuoco.update

import com.callmetrinity.fuoco.account.AppVersion

/** Une version plus récente à télécharger. [isRequired] : l'installée n'est plus prise en charge. */
data class AppUpdate(val version: String, val url: String, val isRequired: Boolean)

fun updateFor(installed: String, published: AppVersion): AppUpdate? {
    if (compareVersions(installed, published.latestVersion) >= 0) return null
    return AppUpdate(published.latestVersion, published.downloadUrl, compareVersions(installed, published.minVersion) < 0)
}

/** Compare deux versions « x.y.z ». Un segment absent ou illisible vaut 0. */
internal fun compareVersions(a: String, b: String): Int {
    fun parts(version: String) = version.split('.').map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    val left = parts(a)
    val right = parts(b)
    for (i in 0 until 3) {
        val order = (left.getOrNull(i) ?: 0).compareTo(right.getOrNull(i) ?: 0)
        if (order != 0) return order
    }
    return 0
}
