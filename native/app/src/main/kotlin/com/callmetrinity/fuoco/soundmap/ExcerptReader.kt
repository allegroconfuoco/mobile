package com.callmetrinity.fuoco.soundmap

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.core.net.toUri
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Décode quelques passages d'un fichier audio, sans lire le reste. */
class ExcerptReader(private val context: Context) {
    /** Bloquant. Lève une exception si le fichier est illisible. */
    fun read(uri: String): List<Excerpt> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri.toUri(), null)
            val index = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).mime.startsWith("audio/") }
            extractor.selectTrack(index)
            val format = extractor.getTrackFormat(index)
            val codec = MediaCodec.createDecoderByType(format.mime)
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0
                return starts(duration).mapIndexed { i, start ->
                    if (i > 0) codec.flush()
                    extractor.seekTo(start, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    decode(extractor, codec)
                }
            } finally {
                codec.release()
            }
        } finally {
            extractor.release()
        }
    }

    /** Au quart, à la moitié et aux trois quarts : ni l'intro ni la fin. Un morceau court est lu d'une traite. */
    private fun starts(durationUs: Long): List<Long> =
        if (durationUs < 4 * EXCERPT_US) listOf(0) else listOf(1, 2, 3).map { durationUs * it / 4 - EXCERPT_US / 2 }

    private fun decode(extractor: MediaExtractor, codec: MediaCodec): Excerpt {
        val info = MediaCodec.BufferInfo()
        var samples = FloatArray(0)
        var filled = 0
        var rate = 0
        var channels = 0
        var isFloat = false
        var inputDone = false
        var idle = 0

        fun useFormat(format: MediaFormat) {
            rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            isFloat = format.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            samples = samples.copyOf((rate * EXCERPT_US / 1_000_000).toInt())
        }

        while (samples.isEmpty() || filled < samples.size) {
            if (!inputDone) {
                val input = codec.dequeueInputBuffer(0)
                if (input >= 0) {
                    val size = extractor.readSampleData(codec.getInputBuffer(input)!!, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val output = codec.dequeueOutputBuffer(info, WAIT_US)
            when {
                output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> useFormat(codec.outputFormat)
                output >= 0 -> {
                    idle = 0
                    // Après un `flush`, le format n'est pas annoncé à nouveau.
                    if (samples.isEmpty()) useFormat(codec.outputFormat)
                    val data = codec.getOutputBuffer(output)!!
                    data.position(info.offset).limit(info.offset + info.size)
                    filled = append(data, samples, filled, channels, isFloat)
                    codec.releaseOutputBuffer(output, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
                // Un décodeur bloqué sur un fichier abîmé ne doit pas arrêter toute l'analyse.
                ++idle > MAX_IDLE -> error("Décodeur sans réponse")
            }
        }
        return Excerpt(samples.copyOf(filled), rate)
    }

    private fun append(data: ByteBuffer, samples: FloatArray, from: Int, channels: Int, isFloat: Boolean): Int {
        data.order(ByteOrder.LITTLE_ENDIAN)
        val bytes = if (isFloat) 4 else 2
        var at = from
        while (at < samples.size && data.remaining() >= bytes * channels) {
            var sum = 0f
            repeat(channels) { sum += if (isFloat) data.getFloat() else data.getShort() / 32_768f }
            samples[at++] = sum / channels
        }
        return at
    }

    private val MediaFormat.mime get() = getString(MediaFormat.KEY_MIME).orEmpty()

    private companion object {
        const val EXCERPT_US = 10_000_000L
        const val WAIT_US = 10_000L
        const val MAX_IDLE = 300
    }
}
