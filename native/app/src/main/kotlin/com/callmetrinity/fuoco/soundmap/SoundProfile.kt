package com.callmetrinity.fuoco.soundmap

import com.callmetrinity.fuoco.player.Fourier
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Un passage du morceau, en mono. */
class Excerpt(val samples: FloatArray, val sampleRate: Int)

/** Ce que les nombres d'un profil décrivent. Chaque famille compte autant, quel que soit son nombre de valeurs. */
enum class Trait(val size: Int) {
    /** Couleur moyenne du son : sombre, brillant, plein, creux. */
    Color(COEFFICIENTS),

    /** Ce qui bouge dans cette couleur, d'un instant à l'autre. */
    Movement(COEFFICIENTS),

    /** Son net ou bruité, par zone : une guitare claire, une guitare saturée, un souffle. */
    Texture(2 * ZONES),

    /** Vitesse à laquelle chaque zone vibre : nappe, pas de danse, débit de parole. */
    Pulse(ZONES * PULSES),

    /** Attaques, tempo et régularité. */
    Rhythm(8),

    /** Contrastes de volume. Jamais le volume lui-même, qui dépend surtout de l'enregistrement. */
    Dynamics(3),
}

private const val COEFFICIENTS = 10
private const val ZONES = 3
private const val PULSES = 4
private const val FRAME = 2_048
private const val HOP = 1_024
private const val BANDS = 24
private const val LOWEST_HZ = 40f
private const val HIGHEST_HZ = 14_000f
private val ZONE_EDGES_HZ = floatArrayOf(100f, 800f, 3_500f, 10_000f)

/** Vibrations par seconde. */
private val PULSE_EDGES_HZ = floatArrayOf(0.5f, 1.5f, 3f, 6f, 12f)
private const val PULSE_FRAME = 256

/** En dessous du plus fort du morceau, un son ne s'entend plus : il ne doit rien décrire. */
private const val AUDIBLE_RANGE = 1e-7f

/**
 * Décrit le son d'un morceau par [PROFILE_SIZE] nombres, dans l'ordre des [Trait].
 *
 * `null` si les extraits sont trop courts ou silencieux.
 */
fun describe(excerpts: List<Excerpt>): FloatArray? {
    val spectra = excerpts.mapNotNull(::analyze)
    val passages = spectra.map { it.energies }
    val loudest = passages.maxOfOrNull { passage -> passage.maxOf { it.max() } } ?: return null
    if (loudest <= 1e-9f) return null
    val floor = loudest * AUDIBLE_RANGE
    // En décibels, comme l'oreille : multiplier le volume revient alors à décaler toutes les valeurs.
    val decibels = passages.map { passage ->
        passage.map { frame -> FloatArray(BANDS) { 10 * log10(maxOf(frame[it], floor)) } }
    }
    val frames = decibels.flatten()
    val framesPerSecond = excerpts.first().sampleRate.toFloat() / HOP

    val coefficients = frames.map(::cosines)
    val color = FloatArray(COEFFICIENTS) { c -> coefficients.mean { it[c] } }
    val movement = FloatArray(COEFFICIENTS) { c -> coefficients.deviation(color[c]) { it[c] } }

    return color + movement + texture(spectra) + pulse(decibels, framesPerSecond) + rhythm(decibels, framesPerSecond) + dynamics(passages, floor)
}

val PROFILE_SIZE = Trait.entries.sumOf { it.size }

private fun log10(value: Float) = ln(value) / ln(10f)

/** Instant par instant : l'énergie de chaque bande, et le caractère bruité de chaque zone. */
private class Spectra(val energies: List<FloatArray>, val noisiness: List<FloatArray>)

private fun analyze(excerpt: Excerpt): Spectra? {
    val count = (excerpt.samples.size - FRAME) / HOP + 1
    if (count < 40 || excerpt.sampleRate <= 0) return null
    fun bin(hertz: Float) = (hertz * FRAME / excerpt.sampleRate).roundToInt().coerceAtLeast(1)
    val edges = IntArray(BANDS + 1)
    for (i in 0..BANDS) {
        val bin = bin(LOWEST_HZ * (HIGHEST_HZ / LOWEST_HZ).pow(i.toFloat() / BANDS))
        edges[i] = if (i == 0) bin else maxOf(bin, edges[i - 1] + 1)
    }
    val fourier = Fourier(FRAME)
    val window = FloatArray(FRAME)
    val energies = ArrayList<FloatArray>(count)
    val noisiness = ArrayList<FloatArray>(count)
    for (index in 0 until count) {
        excerpt.samples.copyInto(window, 0, index * HOP, index * HOP + FRAME)
        val spectrum = fourier.amplitudes(window)
        for (i in spectrum.indices) spectrum[i] *= spectrum[i]
        energies += FloatArray(BANDS) { band ->
            var energy = 0f
            for (i in edges[band] until minOf(edges[band + 1], spectrum.size)) energy += spectrum[i]
            energy
        }
        // Un bruit remplit toutes les fréquences à égalité, une note n'en remplit que quelques-unes.
        noisiness += FloatArray(ZONES) { zone ->
            val bins = bin(ZONE_EDGES_HZ[zone]) until minOf(bin(ZONE_EDGES_HZ[zone + 1]), spectrum.size)
            var sum = 1e-12f
            for (i in bins) sum += spectrum[i]
            val tiny = sum / bins.count() * 1e-6f
            var logs = 0f
            for (i in bins) logs += log10(spectrum[i] + tiny)
            10 * (logs / bins.count() - log10(sum / bins.count()))
        }
    }
    return Spectra(energies, noisiness)
}

private fun texture(spectra: List<Spectra>): FloatArray {
    val frames = spectra.flatMap { it.noisiness }
    val means = FloatArray(ZONES) { zone -> frames.mean { it[zone] } }
    return means + FloatArray(ZONES) { zone -> frames.deviation(means[zone]) { it[zone] } }
}

private fun pulse(passages: List<List<FloatArray>>, framesPerSecond: Float): FloatArray {
    val fourier = Fourier(PULSE_FRAME)
    val window = FloatArray(PULSE_FRAME)
    val sums = FloatArray(ZONES * PULSES)
    var windows = 0
    for (passage in passages) {
        for (start in 0..maxOf(0, passage.size - PULSE_FRAME) step PULSE_FRAME / 2) {
            for (zone in 0 until ZONES) {
                val bands = zone * BANDS / ZONES until (zone + 1) * BANDS / ZONES
                window.fill(0f)
                val length = minOf(PULSE_FRAME, passage.size - start)
                for (i in 0 until length) for (band in bands) window[i] += passage[start + i][band] / bands.count()
                val average = window.sum() / length
                for (i in 0 until length) window[i] -= average
                val vibration = fourier.amplitudes(window)
                for (i in 1 until vibration.size) {
                    val hertz = i * framesPerSecond / PULSE_FRAME
                    val at = (0 until PULSES).firstOrNull { hertz >= PULSE_EDGES_HZ[it] && hertz < PULSE_EDGES_HZ[it + 1] } ?: continue
                    sums[zone * PULSES + at] += vibration[i] * vibration[i]
                }
            }
            windows++
        }
    }
    return FloatArray(sums.size) { 10 * log10(sums[it] / windows + 0.01f) }
}

/**
 * Résume la forme du spectre, de sa pente générale à ses détails. Le premier coefficient d'une telle
 * transformée est le volume : il est laissé de côté.
 */
private fun cosines(frame: FloatArray) = FloatArray(COEFFICIENTS) { c ->
    var sum = 0f
    for (band in 0 until BANDS) sum += frame[band] * COSINES[c][band]
    sum * 2 / BANDS
}

private val COSINES = Array(COEFFICIENTS) { c ->
    FloatArray(BANDS) { band -> cos(PI * (c + 1) * (band + 0.5) / BANDS).toFloat() }
}

private fun rhythm(passages: List<List<FloatArray>>, framesPerSecond: Float): FloatArray {
    // Une attaque : des bandes qui montent d'un coup.
    fun attacks(passage: List<FloatArray>, bands: IntRange) = FloatArray(passage.size - 1) { i ->
        var rise = 0f
        for (band in bands) rise += (passage[i + 1][band] - passage[i][band]).coerceIn(0f, 30f)
        rise / bands.count()
    }
    val all = passages.map { attacks(it, 0 until BANDS) }
    val low = passages.map { attacks(it, 0 until BANDS / 4) }.flatMap { it.asList() }
    val high = passages.map { attacks(it, BANDS * 2 / 3 until BANDS) }.flatMap { it.asList() }
    val flat = all.flatMap { it.asList() }
    val mean = flat.mean { it }
    val deviation = flat.deviation(mean) { it }

    // Le tempo est l'écart auquel les attaques se répètent. Cumulé sur les passages, plus fiable.
    val slowest = (framesPerSecond * 60 / 55).roundToInt()
    val fastest = (framesPerSecond * 60 / 200).roundToInt().coerceAtLeast(2)
    val repeats = FloatArray(slowest + 2)
    var power = 0f
    for (passage in all) {
        val average = passage.average().toFloat()
        for (value in passage) power += (value - average) * (value - average)
        for (lag in fastest - 1..slowest + 1) {
            var sum = 0f
            for (i in lag until passage.size) sum += (passage[i] - average) * (passage[i - lag] - average)
            repeats[lag] += sum * passage.size / (passage.size - lag).coerceAtLeast(1)
        }
    }
    var best = fastest
    var bestScore = Float.NEGATIVE_INFINITY
    for (lag in fastest..slowest) {
        // À force égale, on préfère un tempo courant : sinon le double ou la moitié l'emporte souvent.
        val octaves = log2(60 * framesPerSecond / lag / 115)
        // Un tempo tombe rarement sur un écart entier : sa force se partage entre deux voisins.
        val strength = repeats[lag] + 0.5f * (repeats[lag - 1] + repeats[lag + 1])
        val score = strength * exp(-0.5f * octaves * octaves / 0.8f)
        if (score > bestScore) {
            bestScore = score
            best = lag
        }
    }
    val regularity = if (power > 0) (maxOf(repeats[best - 1], repeats[best], repeats[best + 1]) / power).coerceIn(0f, 1f) else 0f
    // Compter 85 ou 170 battements revient au même : le tempo est placé sur un cercle, où un tempo et
    // son double se confondent. Sans rythme régulier, il ne veut rien dire et s'efface.
    val angle = 2 * PI.toFloat() * log2(60 * framesPerSecond / best)
    return floatArrayOf(
        mean,
        deviation,
        low.mean { it },
        high.mean { it },
        regularity * cos(angle),
        regularity * sin(angle),
        regularity,
        // Nombre d'attaques franches par seconde.
        flat.count { it > mean + deviation } * framesPerSecond / flat.size,
    )
}

private fun dynamics(passages: List<List<FloatArray>>, floor: Float): FloatArray {
    val volumes = passages.flatten().map { 10 * log10(maxOf(it.sum(), floor)) }
    val sorted = volumes.sorted()
    val mean = volumes.mean { it }
    return floatArrayOf(
        volumes.deviation(mean) { it },
        sorted[sorted.size * 95 / 100] - sorted[sorted.size / 2],
        sorted[sorted.size / 2] - sorted[sorted.size / 10],
    )
}

private inline fun <T> List<T>.mean(value: (T) -> Float): Float {
    var sum = 0.0
    for (item in this) sum += value(item)
    return (sum / size).toFloat()
}

private inline fun <T> List<T>.deviation(mean: Float, value: (T) -> Float): Float {
    var sum = 0.0
    for (item in this) sum += (value(item) - mean).toDouble().pow(2)
    return sqrt(sum / size).toFloat()
}
