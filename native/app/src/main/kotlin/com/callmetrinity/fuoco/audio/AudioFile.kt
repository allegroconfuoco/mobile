package com.callmetrinity.fuoco.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.core.net.toUri
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Un bloc de son décodé, en 16 bits ou en flottants, canaux entrelacés. Valable le temps de l'appel. */
class Pcm(val data: ByteBuffer, val rate: Int, val channels: Int, val isFloat: Boolean) {
    val frames: Int get() = data.remaining() / ((if (isFloat) 4 else 2) * channels)
}

/** Copie des blocs en valeurs de -1 à 1, dans des tableaux réutilisés d'un bloc à l'autre. */
class PcmReader {
    private var shorts = ShortArray(0)

    /** Les `frames * channels` premières valeurs sont celles du dernier bloc lu. */
    var values = FloatArray(0)
        private set

    /** Rend le nombre de valeurs lues. */
    fun read(pcm: Pcm): Int {
        val count = pcm.frames * pcm.channels
        if (values.size < count) values = FloatArray(count)
        if (pcm.isFloat) {
            pcm.data.asFloatBuffer().get(values, 0, count)
        } else {
            if (shorts.size < count) shorts = ShortArray(count)
            pcm.data.asShortBuffer().get(shorts, 0, count)
            for (i in 0 until count) values[i] = shorts[i] / 32_768f
        }
        return count
    }
}

/** Décode un fichier audio plus vite qu'il ne se joue. Bloquant ; lève une exception s'il est illisible. */
class AudioFile(context: Context, uri: String) : Closeable {
    private val extractor = MediaExtractor()
    private val source: MediaFormat

    /** `null` si le fichier contient déjà du son décodé. */
    private val codec: MediaCodec?
    private var isStarted = false

    /** 0 si le fichier ne la dit pas. */
    val durationUs: Long

    init {
        var created: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri.toUri(), null)
            val index = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).mime.startsWith("audio/") }
            extractor.selectTrack(index)
            source = extractor.getTrackFormat(index)
            durationUs = if (source.containsKey(MediaFormat.KEY_DURATION)) source.getLong(MediaFormat.KEY_DURATION) else 0
            codec = if (source.isReadable) null else MediaCodec.createDecoderByType(source.mime).also { created = it }
            codec?.configure(source, null, null, 0)
            codec?.start()
        } catch (e: Exception) {
            created?.release()
            extractor.release()
            throw e
        }
    }

    /** Décode depuis [startUs] jusqu'à la fin, ou tant que [onPcm] rend vrai. */
    fun decode(startUs: Long, onPcm: (Pcm) -> Boolean) {
        if (isStarted) codec?.flush()
        isStarted = true
        extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        if (codec == null) copy(onPcm) else decode(codec, onPcm)
    }

    /**
     * Un FLAC ou un WAV sort déjà décodé de l'extracteur, parfois par miettes de 136 octets : les faire passer
     * par un décodeur prendrait autant de temps que d'écouter le morceau.
     */
    private fun copy(onPcm: (Pcm) -> Boolean) {
        val largest = if (source.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) source.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0
        val data = ByteBuffer.allocateDirect(maxOf(largest, COPY_BYTES))
        while (true) {
            data.clear()
            val size = extractor.readSampleData(data, 0)
            if (size < 0) return
            data.position(0).limit(size)
            if (!onPcm(source.pcm(data))) return
            extractor.advance()
        }
    }

    private fun decode(codec: MediaCodec, onPcm: (Pcm) -> Boolean) {
        val info = MediaCodec.BufferInfo()
        var format: MediaFormat? = null
        var inputDone = false
        var idle = 0

        while (true) {
            // Toutes les places libres sont remplies d'un coup : servi bloc par bloc, le décodeur attendrait sans cesse.
            while (!inputDone) {
                val input = codec.dequeueInputBuffer(0)
                if (input < 0) break
                val size = extractor.readSampleData(codec.getInputBuffer(input)!!, 0)
                if (size < 0) {
                    codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    codec.queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
                    extractor.advance()
                }
            }
            val output = codec.dequeueOutputBuffer(info, WAIT_US)
            when {
                output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> format = codec.outputFormat
                output >= 0 -> {
                    idle = 0
                    // Après un `flush`, le format n'est pas annoncé à nouveau.
                    val known = format ?: codec.outputFormat.also { format = it }
                    val data = codec.getOutputBuffer(output)!!
                    data.position(info.offset).limit(info.offset + info.size)
                    val goesOn = onPcm(known.pcm(data))
                    codec.releaseOutputBuffer(output, false)
                    if (!goesOn || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
                // Un décodeur bloqué sur un fichier abîmé ne doit pas arrêter toute l'analyse.
                ++idle > MAX_IDLE -> error("Décodeur sans réponse")
            }
        }
    }

    override fun close() {
        codec?.release()
        extractor.release()
    }

    private fun MediaFormat.pcm(data: ByteBuffer) = Pcm(
        data.order(ByteOrder.LITTLE_ENDIAN),
        getInteger(MediaFormat.KEY_SAMPLE_RATE),
        getInteger(MediaFormat.KEY_CHANNEL_COUNT),
        encoding == AudioFormat.ENCODING_PCM_FLOAT,
    )

    private val MediaFormat.encoding
        get() = if (containsKey(MediaFormat.KEY_PCM_ENCODING)) getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT

    /** Les autres encodages bruts passent par le décodeur, qui les ramène à l'un de ces deux-là. */
    private val MediaFormat.isReadable
        get() = mime == MediaFormat.MIMETYPE_AUDIO_RAW && (encoding == AudioFormat.ENCODING_PCM_16BIT || encoding == AudioFormat.ENCODING_PCM_FLOAT)

    private val MediaFormat.mime get() = getString(MediaFormat.KEY_MIME).orEmpty()

    private companion object {
        const val WAIT_US = 10_000L
        const val MAX_IDLE = 300
        const val COPY_BYTES = 1 shl 18
    }
}
