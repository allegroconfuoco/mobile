package com.callmetrinity.fuoco.player

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Transformée de Fourier rapide sur [size] échantillons, une puissance de deux. */
internal class Fourier(private val size: Int) {
    private val real = FloatArray(size)
    private val imaginary = FloatArray(size)
    private val result = FloatArray(size / 2)
    private val cosines = FloatArray(size / 2) { cos(2 * PI * it / size).toFloat() }
    private val sines = FloatArray(size / 2) { sin(2 * PI * it / size).toFloat() }

    /** Fenêtre de Hann : sans elle, une note déborde sur toutes les fréquences. */
    private val window = FloatArray(size) { (0.5 - 0.5 * cos(2 * PI * it / size)).toFloat() }
    private val shift = 32 - Integer.numberOfTrailingZeros(size)

    /** Amplitude de chaque fréquence, réutilisée d'un appel à l'autre. Une note pure rend la sienne. */
    fun amplitudes(samples: FloatArray): FloatArray {
        for (i in 0 until size) {
            real[Integer.reverse(i) ushr shift] = samples[i] * window[i]
        }
        imaginary.fill(0f)
        var half = 1
        while (half < size) {
            val step = size / (2 * half)
            for (start in 0 until size step 2 * half) {
                for (k in 0 until half) {
                    val c = cosines[k * step]
                    val s = sines[k * step]
                    val a = start + k
                    val b = a + half
                    val re = real[b] * c + imaginary[b] * s
                    val im = imaginary[b] * c - real[b] * s
                    real[b] = real[a] - re
                    imaginary[b] = imaginary[a] - im
                    real[a] += re
                    imaginary[a] += im
                }
            }
            half *= 2
        }
        for (i in result.indices) result[i] = hypot(real[i], imaginary[i]) * 4 / size
        return result
    }
}
