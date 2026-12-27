package com.callmetrinity.fuoco.soundmap

import java.util.stream.IntStream
import kotlin.math.sqrt

/** Ce que l'analyse retient d'un morceau : ses mesures ([describe]) et son empreinte ([Yamnet]). */
class SoundPrint(val profile: FloatArray, val embedding: FloatArray)

/**
 * Ressemblance entre tous les morceaux d'une bibliothèque.
 *
 * Les mesures décrivent le timbre et le rythme, l'empreinte reconnaît les voix, les instruments et
 * les styles : ensemble, elles suivent mieux l'oreille que chacune seule.
 *
 * [artists] donne l'artiste de chaque morceau (`null` si inconnu). Chaque artiste pèse autant dans ce
 * qui est « habituel » : cent titres du même rappeur n'en font pas la norme.
 */
class Similarity(prints: List<SoundPrint>, artists: List<String?>) {
    val size = prints.size

    private val spaces: List<Space> = if (prints.isEmpty()) emptyList() else {
        val shares = shares(artists)
        listOf(
            Space(balance(standardize(prints.map { it.profile }, shares))) { sqrt(it) },
            Space(center(prints.map { it.embedding }, shares)) { it / 2 },
        )
    }

    fun distance(a: Int, b: Int): Float {
        var sum = 0f
        for (space in spaces) sum += space.distance(a, b)
        return sum
    }

    /** Les [count] morceaux les plus proches de [index], du plus au moins ressemblant. */
    fun nearest(index: Int, count: Int = size): List<Int> {
        val distances = FloatArray(size) { distance(index, it) }
        return (0 until size).filter { it != index }.sortedBy { distances[it] }.take(count)
    }

    /** [nearest] pour chaque morceau. */
    fun neighbors(count: Int): List<List<Int>> = parallel(size) { nearest(it, count) }
}

/** Une façon de comparer les morceaux. [metric] part du carré de l'écart entre deux vecteurs. */
private class Space(private val vectors: List<FloatArray>, private val metric: (Float) -> Float) {
    /**
     * Un morceau « moyen » est proche de tous et serait le voisin de tout le monde. On juge donc la
     * distance par rapport au voisinage habituel de chacun.
     */
    private val reach: List<Float> = parallel(vectors.size) { i ->
        val sorted = FloatArray(vectors.size) { raw(i, it) }.apply { sort() }
        sqrt(sorted[minOf(NEIGHBORHOOD, vectors.size - 1)].coerceAtLeast(1e-6f))
    }

    fun distance(a: Int, b: Int) = raw(a, b) / (reach[a] * reach[b])

    private fun raw(a: Int, b: Int): Float {
        val x = vectors[a]
        val y = vectors[b]
        var sum = 0f
        for (c in x.indices) sum += (x[c] - y[c]) * (x[c] - y[c])
        return metric(sum)
    }

    private companion object {
        const val NEIGHBORHOOD = 10
    }
}

private fun <T> parallel(size: Int, value: (Int) -> T): List<T> {
    val results = arrayOfNulls<Any?>(size)
    IntStream.range(0, size).parallel().forEach { results[it] = value(it) }
    @Suppress("UNCHECKED_CAST")
    return results.asList() as List<T>
}

/** Poids de chaque morceau pour que tous les artistes comptent autant. */
internal fun shares(artists: List<String?>): FloatArray {
    val titles = artists.groupingBy { it }.eachCount()
    return FloatArray(artists.size) { i -> artists[i]?.let { 1f / titles.getValue(it) } ?: 1f }
}

private fun means(vectors: List<FloatArray>, shares: FloatArray): FloatArray {
    val sums = DoubleArray(vectors.first().size)
    vectors.forEachIndexed { i, vector -> for (c in sums.indices) sums[c] += (vector[c] * shares[i]).toDouble() }
    val total = shares.sum()
    return FloatArray(sums.size) { (sums[it] / total).toFloat() }
}

/** Chaque nombre, comparé à ce qui est habituel : 10 battements d'écart ne valent pas 10 décibels. */
internal fun standardize(vectors: List<FloatArray>, shares: FloatArray): List<FloatArray> {
    val means = means(vectors, shares)
    val variances = means(vectors.map { v -> FloatArray(v.size) { (v[it] - means[it]) * (v[it] - means[it]) } }, shares)
    return vectors.map { v ->
        // Bornés : une seule valeur extrême ne doit pas décider de tout.
        FloatArray(v.size) { c -> if (variances[c] > 1e-12f) ((v[c] - means[c]) / sqrt(variances[c])).coerceIn(-3f, 3f) else 0f }
    }
}

/** Donne le même poids à chaque [Trait], quel que soit son nombre de valeurs. */
private fun balance(vectors: List<FloatArray>): List<FloatArray> {
    val scales = Trait.entries.flatMap { trait -> List(trait.size) { 1 / sqrt(trait.size.toFloat()) } }
    return vectors.map { v -> FloatArray(v.size) { v[it] * scales[it] } }
}

/** Retire ce que tous les morceaux ont en commun, pour ne comparer que les directions. */
private fun center(vectors: List<FloatArray>, shares: FloatArray): List<FloatArray> {
    fun unit(v: FloatArray): FloatArray {
        val length = sqrt(v.fold(0f) { sum, x -> sum + x * x }).coerceAtLeast(1e-9f)
        return FloatArray(v.size) { v[it] / length }
    }
    val units = vectors.map(::unit)
    val means = means(units, shares)
    return units.map { v -> unit(FloatArray(v.size) { v[it] - means[it] }) }
}

/** Artiste principal, sans les invités : « Mick Gordon & Chad Mossholder » compte pour Mick Gordon. */
fun leadArtist(artist: String?): String? =
    artist?.trim()?.takeIf { it.isNotEmpty() && it != "<unknown>" }?.split(GUESTS)?.first()?.trim()

private val GUESTS = Regex(""",| & | x | feat\.? | ft\.? """, RegexOption.IGNORE_CASE)
