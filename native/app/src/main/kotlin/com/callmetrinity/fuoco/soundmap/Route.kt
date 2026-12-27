package com.callmetrinity.fuoco.soundmap

import kotlin.math.hypot

/** Titres d'un tracé : de quoi tenir plus d'une heure. */
const val ROUTE_TITLES = 20

/** Distance au tracé, en largeurs de carte, au-delà de laquelle un morceau n'a rien à y faire. */
private const val REACH = 0.14f

/** Un écart qui se remarque : il vaut à peu près la distance entre deux braises. */
private const val STEP = 0.05f

/**
 * Morceaux rencontrés le long d'un tracé, dans l'ordre. [xs] et [ys] sont en coordonnées de la carte,
 * [aspect] est sa hauteur à l'écran rapportée à sa largeur.
 *
 * À distance égale, on préfère un morceau qui sonne comme le précédent : sur la carte, deux braises
 * peuvent se toucher sans se ressembler. Vide si le tracé est trop court ou passe dans le vide.
 */
fun route(map: SoundMap, xs: List<Float>, ys: List<Float>, aspect: Float, count: Int = ROUTE_TITLES): List<Int> {
    if (xs.size < 2) return emptyList()
    val lengths = FloatArray(xs.size)
    for (i in 1 until xs.size) lengths[i] = lengths[i - 1] + hypot(xs[i] - xs[i - 1], (ys[i] - ys[i - 1]) * aspect)
    val total = lengths.last()
    if (total < STEP) return emptyList()

    val chosen = LinkedHashSet<Int>()
    var segment = 1
    var previous: MapPoint? = null
    for (step in 0 until count) {
        val at = total * step / (count - 1).coerceAtLeast(1)
        while (segment < xs.lastIndex && lengths[segment] < at) segment++
        val span = lengths[segment] - lengths[segment - 1]
        val share = if (span > 0) ((at - lengths[segment - 1]) / span).coerceIn(0f, 1f) else 0f
        val x = xs[segment - 1] + (xs[segment] - xs[segment - 1]) * share
        val y = ys[segment - 1] + (ys[segment] - ys[segment - 1]) * share

        var best = -1
        var lowest = Float.MAX_VALUE
        for ((i, point) in map.points.withIndex()) {
            if (i in chosen) continue
            val distance = hypot(point.x - x, (point.y - y) * aspect)
            if (distance > REACH) continue
            val cost = distance / STEP - if (previous != null && i in previous.neighbors) 0.8f else 0f
            if (cost < lowest) {
                lowest = cost
                best = i
            }
        }
        if (best >= 0) {
            chosen += best
            previous = map.points[best]
        }
    }
    return chosen.toList()
}
