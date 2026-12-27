package com.callmetrinity.fuoco.soundmap

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Change la fréquence d'échantillonnage, en retirant d'abord les aigus que la nouvelle ne peut pas
 * porter : sinon ils se replient dans les médiums.
 */
fun resample(excerpt: Excerpt, rate: Int): FloatArray {
    if (excerpt.sampleRate == rate) return excerpt.samples
    val filter = filters.getOrPut(excerpt.sampleRate to rate) { Filter(excerpt.sampleRate, rate) }
    val source = excerpt.samples
    return FloatArray((source.size.toLong() * filter.up / filter.down).toInt()) { i ->
        val position = i.toLong() * filter.down
        val taps = filter.phases[(position % filter.up).toInt()]
        val first = (position / filter.up).toInt() - filter.reach + 1
        var value = 0f
        for (k in maxOf(0, -first) until minOf(taps.size, source.size - first)) value += source[first + k] * taps[k]
        value
    }
}

private val filters = ConcurrentHashMap<Pair<Int, Int>, Filter>()

/** Entre deux fréquences entières, le décalage ne prend que [up] valeurs : le filtre se calcule une fois. */
private class Filter(from: Int, to: Int) {
    private val common = generateSequence(from to to) { (a, b) -> if (b == 0) null else b to a % b }.last().first
    val up = to / common
    val down = from / common
    private val cutoff = minOf(1.0, up.toDouble() / down) * 0.95
    val reach = (16 * maxOf(1.0, down.toDouble() / up)).toInt()
    val phases = Array(up) { phase ->
        FloatArray(2 * reach) { k ->
            val x = phase.toDouble() / up - (k - reach + 1)
            val sinc = if (x == 0.0) cutoff else sin(PI * cutoff * x) / (PI * x)
            (sinc * (0.5 + 0.5 * cos(PI * x / reach))).toFloat()
        }
    }
}
