package com.callmetrinity.fuoco.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Mesure le son décodé, par bandes de fréquences, et rend le niveau de ce qu'on entend maintenant.
 *
 * Le lecteur décode en avance : chaque mesure est donc datée, puis retrouvée d'après la position
 * réellement entendue. Écrit par le fil de lecture, lu par l'interface.
 */
class SoundMeter(private val nanoTime: () -> Long = System::nanoTime) {
    private val times = LongArray(CAPACITY)
    private val history = Array(CAPACITY) { FloatArray(BANDS) }
    private var written = 0

    private var heardUs = 0L
    private var heardAt = 0L

    // Le reste n'appartient qu'au fil de lecture.
    private var sampleRate = 0
    private var channels = 0
    private var encoding = C.ENCODING_INVALID
    private val samples = FloatArray(SIZE)
    private var filled = 0
    private val fourier = Fourier(SIZE)
    private val edges = IntArray(BANDS + 1)
    private val measured = FloatArray(BANDS)
    private val peaks = FloatArray(BANDS)

    fun configure(sampleRate: Int, channels: Int, encoding: Int) {
        this.sampleRate = sampleRate
        this.channels = channels
        this.encoding = encoding
        if (sampleRate <= 0) return
        // Bandes de même largeur à l'oreille : chacune couvre le même rapport de fréquences.
        for (i in 0..BANDS) {
            val hertz = LOWEST_HZ * (HIGHEST_HZ / LOWEST_HZ).pow(i.toFloat() / BANDS)
            val bin = (hertz * SIZE / sampleRate).roundToInt().coerceIn(1, SIZE / 2)
            edges[i] = if (i == 0) bin else maxOf(bin, edges[i - 1] + 1)
        }
    }

    /** Lit [buffer] sans le consommer. [timeUs] est la date de son premier échantillon. */
    fun add(buffer: ByteBuffer, timeUs: Long) {
        val bytes = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> return
        }
        if (sampleRate <= 0 || channels <= 0) return
        val data = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val frames = data.remaining() / (bytes * channels)
        var at = data.position()
        for (frame in 0 until frames) {
            var sum = 0f
            repeat(channels) {
                sum += when (encoding) {
                    C.ENCODING_PCM_16BIT -> data.getShort(at) / 32_768f
                    // Les deux octets forts suffisent à mesurer un niveau.
                    C.ENCODING_PCM_24BIT -> data.getShort(at + 1) / 32_768f
                    C.ENCODING_PCM_32BIT -> data.getShort(at + 2) / 32_768f
                    else -> data.getFloat(at)
                }
                at += bytes
            }
            samples[filled++] = sum / channels
            if (filled == SIZE) {
                // La mesure décrit le milieu de la fenêtre. La suivante en reprend la seconde moitié.
                measure(timeUs + (frame + 1 - SIZE / 2) * 1_000_000L / sampleRate)
                samples.copyInto(samples, 0, SIZE / 2, SIZE)
                filled = SIZE / 2
            }
        }
    }

    private fun measure(timeUs: Long) {
        val spectrum = fourier.amplitudes(samples)
        for (band in 0 until BANDS) {
            var energy = 0f
            for (bin in edges[band] until minOf(edges[band + 1], spectrum.size)) energy += spectrum[bin] * spectrum[bin]
            measured[band] = sqrt(energy)
        }
        // Un morceau calme doit brûler aussi : la référence suit les passages forts et redescend lentement.
        val decay = exp(-SIZE / 2f / sampleRate / PEAK_SECONDS)
        for (band in 0 until BANDS) peaks[band] = maxOf(measured[band], peaks[band] * decay)
        // Une bande presque vide à côté des autres ne doit pas monter aussi haut qu'elles.
        val floor = maxOf(FLOOR, peaks.max() * RELATIVE_FLOOR)
        synchronized(this) {
            val slot = written % CAPACITY
            times[slot] = timeUs
            for (band in 0 until BANDS) history[slot][band] = measured[band] / maxOf(peaks[band], floor)
            written++
        }
    }

    /** Position entendue en ce moment, dans la même base de temps que [add]. */
    @Synchronized
    fun onHeard(positionUs: Long) {
        heardUs = positionUs
        heardAt = nanoTime()
    }

    /** Oublie le son en attente : la lecture a sauté ailleurs. */
    fun clear() {
        filled = 0
        synchronized(this) { written = 0 }
    }

    /**
     * Copie dans [levels] la force de chaque bande, des graves aux aigus, de 0 à 1 par rapport à ses
     * passages les plus forts des dernières secondes.
     */
    @Synchronized
    fun read(levels: FloatArray) {
        val now = heardUs + (nanoTime() - heardAt) / 1_000
        for (i in written - 1 downTo maxOf(0, written - CAPACITY)) {
            val slot = i % CAPACITY
            if (times[slot] <= now) {
                history[slot].copyInto(levels)
                return
            }
        }
        levels.fill(0f)
    }

    companion object {
        const val BANDS = 12

        /** Échantillons par mesure : 46 ms à 44,1 kHz, une mesure toutes les 23 ms. */
        private const val SIZE = 2_048

        /** Environ 6 secondes d'avance, bien plus que ce que le lecteur en garde. */
        private const val CAPACITY = 256
        private const val LOWEST_HZ = 40f
        private const val HIGHEST_HZ = 12_000f
        private const val PEAK_SECONDS = 8f

        /** En dessous, c'est du silence ou du souffle, pas une référence. */
        private const val FLOOR = 0.004f
        private const val RELATIVE_FLOOR = 0.05f
    }
}

/** Transformée de Fourier rapide sur [size] échantillons, une puissance de deux. */
private class Fourier(private val size: Int) {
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

/** Sortie audio inchangée, dont [meter] observe le passage. */
@OptIn(UnstableApi::class)
internal class MeteredAudioSink(sink: AudioSink, private val meter: SoundMeter) : ForwardingAudioSink(sink) {
    private var lastTimeUs = C.TIME_UNSET

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        super.configure(audioSinkConfig)
        val format = audioSinkConfig.format
        meter.configure(format.sampleRate, format.channelCount, format.pcmEncoding)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        // Une sortie pleine refuse le bloc, qui est alors présenté à nouveau.
        if (presentationTimeUs != lastTimeUs) {
            lastTimeUs = presentationTimeUs
            meter.add(buffer, presentationTimeUs)
        }
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long =
        super.getCurrentPositionUs(sourceEnded).also { if (it != AudioSink.CURRENT_POSITION_NOT_SET) meter.onHeard(it) }

    override fun flush() {
        super.flush()
        forget()
    }

    override fun reset() {
        super.reset()
        forget()
    }

    private fun forget() {
        lastTimeUs = C.TIME_UNSET
        meter.clear()
    }
}
