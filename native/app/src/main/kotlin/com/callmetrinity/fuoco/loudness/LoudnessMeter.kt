package com.callmetrinity.fuoco.loudness

import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.tan

/**
 * Volume d'un morceau entier. [lufs] est le volume perçu, [peak] la valeur la plus haute, de 0 à 1.
 * Un fichier silencieux a un volume de moins l'infini.
 */
data class Loudness(val lufs: Float, val peak: Float) {
    /** Par quoi multiplier le son pour que ce morceau s'entende aussi fort que les autres. */
    val gain: Float
        get() {
            if (lufs == Float.NEGATIVE_INFINITY || peak <= 0f) return 1f
            // On ne monte pas un morceau calme au point de faire saturer ses passages forts.
            return minOf(10f.pow((TARGET_LUFS - lufs) / 20), maxOf(1f, HIGHEST_PEAK / peak))
        }

    companion object {
        /** Le réglage par défaut de Spotify. */
        const val TARGET_LUFS = -14f

        /** -1 dB : la conversion en son analogique dépasse un peu les valeurs du fichier. */
        const val HIGHEST_PEAK = 0.891f
    }
}

/**
 * Mesure le volume perçu selon la norme de la radio et de la télévision (EBU R128, ITU-R BS.1770) :
 * l'oreille entend moins les graves, et les silences ne comptent pas.
 */
class LoudnessMeter(rate: Int, private val channels: Int) {
    private val filters = Array(channels) { KWeighting(rate) }
    private val step = rate / 10

    /** Énergie de chaque dixième de seconde, passage par passage. */
    private val passages = arrayListOf(ArrayList<Double>())
    private var energy = 0.0
    private var filled = 0
    private var peak = 0f

    /** Lit les [frames] premiers instants de [values], canaux entrelacés. */
    fun add(values: FloatArray, frames: Int) {
        for (i in 0 until frames * channels) {
            val value = values[i]
            if (value > peak) peak = value else if (-value > peak) peak = -value
        }
        var from = 0
        while (from < frames) {
            val to = minOf(frames, from + step - filled)
            for (channel in 0 until channels) energy += filters[channel].energy(values, from * channels + channel, to * channels, channels)
            filled += to - from
            from = to
            if (filled == step) {
                passages.last() += energy / step
                energy = 0.0
                filled = 0
            }
        }
    }

    /** La suite vient d'un autre endroit du morceau : aucune fenêtre ne doit enjamber la coupure. */
    fun cut() {
        filters.forEach(KWeighting::clear)
        energy = 0.0
        filled = 0
        passages += ArrayList<Double>()
    }

    fun result(): Loudness {
        // Un fichier mono sort des deux côtés : il s'entend comme deux canaux.
        val sides = if (channels == 1) 2.0 else 1.0
        // Des fenêtres de 400 ms, une toutes les 100 ms.
        val windows = passages.flatMap { steps ->
            if (steps.size in 1..3) listOf(steps.average() * sides) else steps.windowed(4) { it.average() * sides }
        }
        val audible = windows.filter { lufs(it) > SILENCE_LUFS }
        if (audible.isEmpty()) return Loudness(Float.NEGATIVE_INFINITY, peak)
        val floor = lufs(audible.average()) - QUIET_LU
        return Loudness(lufs(audible.filter { lufs(it) > floor }.average()).toFloat(), peak)
    }

    private fun lufs(energy: Double) = -0.691 + 10 * log10(energy)

    private companion object {
        const val SILENCE_LUFS = -70.0
        const val QUIET_LU = 10.0
    }
}

/**
 * Les deux filtres de la norme, pour n'importe quelle fréquence d'échantillonnage. Calculés d'une traite sur
 * tout un bloc : un morceau compte vingt millions de valeurs.
 */
private class KWeighting(rate: Int) {
    // La tête renforce les aigus.
    private val head = tan(PI * 1681.974450955533 / rate).let { k ->
        val high = 10.0.pow(3.999843853973347 / 20)
        val band = high.pow(0.4996667741545416)
        val q = 0.7071752369554196
        val a0 = 1 + k / q + k * k
        doubleArrayOf(
            (high + band * k / q + k * k) / a0, 2 * (k * k - high) / a0, (high - band * k / q + k * k) / a0,
            2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0,
        )
    }

    // L'oreille entend mal les graves. Les trois premiers coefficients sont 1, -2 et 1.
    private val bass = tan(PI * 38.13547087602444 / rate).let { k ->
        val q = 0.5003270373238773
        val a0 = 1 + k / q + k * k
        doubleArrayOf(2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
    }
    private val memory = DoubleArray(4)

    fun clear() = memory.fill(0.0)

    /** Énergie, une fois filtrées, des valeurs de [from] à [until], de [stride] en [stride]. */
    fun energy(values: FloatArray, from: Int, until: Int, stride: Int): Double {
        val b0 = head[0]
        val b1 = head[1]
        val b2 = head[2]
        val a1 = head[3]
        val a2 = head[4]
        val c1 = bass[0]
        val c2 = bass[1]
        var h1 = memory[0]
        var h2 = memory[1]
        var g1 = memory[2]
        var g2 = memory[3]
        var sum = 0.0
        var i = from
        while (i < until) {
            val x = values[i].toDouble()
            val y = b0 * x + h1
            h1 = b1 * x - a1 * y + h2
            h2 = b2 * x - a2 * y
            val z = y + g1
            g1 = -2 * y - c1 * z + g2
            g2 = y - c2 * z
            sum += z * z
            i += stride
        }
        memory[0] = h1
        memory[1] = h2
        memory[2] = g1
        memory[3] = g2
        return sum
    }
}
