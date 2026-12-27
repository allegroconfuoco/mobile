package com.callmetrinity.fuoco.soundmap

import androidx.compose.runtime.Immutable
import com.callmetrinity.fuoco.library.Track
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/** Un morceau sur la carte. */
@Immutable
class MapPoint(
    val track: Track,
    /** De 0 (sombre) à 1 (brillant). */
    val x: Float,
    /** De 0 (intense, en haut) à 1 (calme, en bas). */
    val y: Float,
    /** De 0 (calme) à 1 (intense), avant tout déplacement vers ses voisins. */
    val intensity: Float,
    /** Rang dans la carte des morceaux qui sonnent le plus comme lui, du plus proche au moins proche. */
    val neighbors: List<Int>,
)

/** Artiste dont les titres forment un îlot : un repère quand la carte est vue de loin. */
@Immutable
class Landmark(val name: String, val x: Float, val y: Float, val titles: Int)

@Immutable
class SoundMap(val points: List<MapPoint>) {
    val landmarks: List<Landmark> = points.groupBy { leadArtist(it.track.artist) }.mapNotNull { (artist, own) ->
        if (artist == null || own.size < 4) return@mapNotNull null
        val x = own.map { it.x }.sorted()[own.size / 2]
        val y = own.map { it.y }.sorted()[own.size / 2]
        val close = own.count { hypot(it.x - x, it.y - y) < 0.2f }
        Landmark(artist, x, y, own.size).takeIf { close * 2 >= own.size }
    }.sortedByDescending { it.titles }
}

/** Morceaux joués à la suite de celui qu'on touche. */
const val MAP_NEIGHBORS = 24

/** Place les morceaux. Le même contenu donne toujours la même carte. */
fun buildSoundMap(tracks: List<Track>, prints: List<SoundPrint>, similarity: Similarity): SoundMap {
    val neighbors = similarity.neighbors(MAP_NEIGHBORS)
    val brightness = ranks(brightness(prints))
    val intensity = ranks(intensity(prints))
    val places = arrange(brightness, FloatArray(tracks.size) { 1 - intensity[it] }, neighbors)
    return SoundMap(tracks.mapIndexed { i, track -> MapPoint(track, places.x[i], places.y[i], intensity[i], neighbors[i]) })
}

private fun traitStart(trait: Trait) = Trait.entries.takeWhile { it != trait }.sumOf { it.size }

/** Pente générale du spectre : le premier nombre de la couleur monte avec les graves. */
internal fun brightness(prints: List<SoundPrint>) = FloatArray(prints.size) { -prints[it].profile[traitStart(Trait.Color)] }

/**
 * Médiums saturés d'abord, attaques fréquentes ensuite : les attaques seules placeraient la dance
 * devant le metal. Jamais le volume, qui dépend de l'enregistrement.
 */
internal fun intensity(prints: List<SoundPrint>): FloatArray {
    val texture = traitStart(Trait.Texture)
    val rhythm = traitStart(Trait.Rhythm)
    fun ranked(index: Int) = ranks(FloatArray(prints.size) { prints[it].profile[index] })
    val low = ranked(texture)
    val middle = ranked(texture + 1)
    val attacks = ranked(rhythm)
    return FloatArray(prints.size) { low[it] + 2 * middle[it] + attacks[it] }
}

/** De 0 à 1 dans l'ordre des valeurs : la carte se remplit partout, même si tout se ressemble. */
internal fun ranks(values: FloatArray): FloatArray {
    val result = FloatArray(values.size)
    values.indices.sortedBy { values[it] }.forEachIndexed { rank, i -> result[i] = (rank + 0.5f) / values.size }
    return result
}

internal class Places(val x: FloatArray, val y: FloatArray)

/**
 * Part des axes, rapproche chaque morceau de ses voisins, puis écarte ceux qui se touchent.
 * [attraction] : 0 garde les axes exacts, 1 les oublie au profit des voisins.
 */
internal fun arrange(
    axisX: FloatArray,
    axisY: FloatArray,
    neighbors: List<List<Int>>,
    attraction: Float = 0.85f,
    steps: Int = 160,
): Places {
    val size = axisX.size
    val x = axisX.copyOf()
    val y = axisY.copyOf()
    if (size < 2) return Places(x, y)
    val gap = 0.6f / sqrt(size.toFloat())
    repeat(steps) { step ->
        val fromX = x.copyOf()
        val fromY = y.copyOf()
        for (i in 0 until size) {
            var sumX = 0f
            var sumY = 0f
            val close = neighbors[i].take(LINKS)
            for (j in close) {
                sumX += fromX[j]
                sumY += fromY[j]
            }
            val pull = if (close.isEmpty()) 0f else attraction
            val targetX = axisX[i] + pull * (sumX / close.size.coerceAtLeast(1) - axisX[i])
            val targetY = axisY[i] + pull * (sumY / close.size.coerceAtLeast(1) - axisY[i])
            // De plus en plus doux, pour que l'écartement ait le dernier mot.
            val pace = 0.3f * (1 - step.toFloat() / steps)
            x[i] += pace * (targetX - x[i])
            y[i] += pace * (targetY - y[i])
        }
        separate(x, y, gap)
    }
    fill(x)
    fill(y)
    repeat(20) { separate(x, y, gap) }
    for (i in 0 until size) {
        x[i] = x[i].coerceIn(0f, 1f)
        y[i] = y[i].coerceIn(0f, 1f)
    }
    return Places(x, y)
}

private const val LINKS = 8

private fun separate(x: FloatArray, y: FloatArray, gap: Float) {
    // Trié par abscisse : inutile de comparer deux morceaux éloignés.
    val order = x.indices.sortedBy { x[it] }
    for (p in order.indices) {
        val i = order[p]
        for (q in p + 1 until order.size) {
            val j = order[q]
            val dx = x[j] - x[i]
            if (dx > gap) break
            val dy = y[j] - y[i]
            if (abs(dy) >= gap) continue
            val distance = hypot(dx, dy)
            if (distance >= gap) continue
            // Exactement au même endroit : on les sépare dans une direction fixe.
            val push = (gap - distance) / 4
            val ux = if (distance > 1e-6f) dx / distance else 0.6f
            val uy = if (distance > 1e-6f) dy / distance else 0.8f
            x[i] -= ux * push
            y[i] -= uy * push
            x[j] += ux * push
            y[j] += uy * push
        }
    }
}

/** Étire jusqu'aux bords : se rapprocher de ses voisins ramène tout le monde vers le centre. */
private fun fill(values: FloatArray) {
    val low = values.min()
    val high = values.max()
    if (high - low > 1e-6f) for (i in values.indices) values[i] = (values[i] - low) / (high - low)
}
