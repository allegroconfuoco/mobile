package com.callmetrinity.fuoco.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/** Multiplie le son décodé par la correction du morceau. */
internal class Leveler(private val gainOf: (trackId: String) -> Float) {
    private var trackId: String? = null
    private var channels = 0
    private var encoding = C.ENCODING_INVALID
    private var follow = 0f
    private var output = ByteBuffer.allocateDirect(0)

    /** Correction appliquée au dernier son passé. */
    @Volatile
    var gain = 1f
        private set

    /** Faux pour un son que le téléphone ne décode pas lui-même. */
    val canScale: Boolean get() = trackId != null && channels > 0 && encoding in SCALABLE

    fun configure(trackId: String?, sampleRate: Int, channels: Int, encoding: Int) {
        // Un nouveau morceau prend sa correction d'un coup, avant son premier son.
        if (trackId != this.trackId && trackId != null) gain = gainOf(trackId)
        this.trackId = trackId
        this.channels = channels
        this.encoding = encoding
        follow = if (sampleRate > 0) 1 - exp(-1f / (sampleRate * RAMP_SECONDS)) else 1f
    }

    /** Copie corrigée de [input], qui n'est pas consommé. Valable jusqu'au prochain appel. */
    fun scale(input: ByteBuffer): ByteBuffer {
        val source = input.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        if (output.capacity() < source.remaining()) output = ByteBuffer.allocateDirect(source.remaining()).order(ByteOrder.LITTLE_ENDIAN)
        output.clear()
        // Mesuré pendant qu'il joue, le morceau rejoint sa correction en douceur.
        val target = gainOf(checkNotNull(trackId))
        var current = gain
        while (source.hasRemaining()) {
            if (current != target) current = if (abs(target - current) < 1e-4f) target else current + (target - current) * follow
            repeat(channels) {
                when (encoding) {
                    C.ENCODING_PCM_16BIT ->
                        output.putShort((source.getShort() * current).roundToInt().coerceIn(-32_768, 32_767).toShort())
                    C.ENCODING_PCM_24BIT -> {
                        val low = source.getShort().toInt() and 0xFFFF
                        val sample = ((source.get().toInt() shl 16 or low) * current).roundToInt().coerceIn(-8_388_608, 8_388_607)
                        output.putShort(sample.toShort()).put((sample shr 16).toByte())
                    }
                    // La conversion s'arrête d'elle-même aux limites de l'entier.
                    C.ENCODING_PCM_32BIT -> output.putInt((source.getInt() * current.toDouble()).toInt())
                    else -> output.putFloat(source.getFloat() * current)
                }
            }
        }
        gain = current
        output.flip()
        return output
    }

    private companion object {
        const val RAMP_SECONDS = 0.6f
        val SCALABLE = setOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT)
    }
}

/** Sortie audio où tous les morceaux s'entendent aussi fort. */
@OptIn(UnstableApi::class)
internal class LeveledAudioSink(sink: AudioSink, private val leveler: Leveler) : ForwardingAudioSink(sink) {
    /** Bloc corrigé que la sortie n'a pas encore entièrement pris. */
    private var pending: ByteBuffer? = null

    // Appelé avant le premier son de chaque morceau, même quand le format ne change pas.
    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        super.configure(audioSinkConfig)
        val format = audioSinkConfig.format
        leveler.configure(audioSinkConfig.trackId, format.sampleRate, format.channelCount, format.pcmEncoding)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (!leveler.canScale) return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        // Une sortie pleine refuse le bloc : on lui représente la même copie.
        val scaled = pending ?: leveler.scale(buffer).also { pending = it }
        if (!super.handleBuffer(scaled, presentationTimeUs, encodedAccessUnitCount)) return false
        pending = null
        buffer.position(buffer.limit())
        return true
    }

    override fun flush() {
        super.flush()
        pending = null
    }

    override fun reset() {
        super.reset()
        pending = null
    }

    private val AudioSink.AudioSinkConfig.trackId: String?
        get() {
            val index = mediaPeriodId?.let { timeline?.getIndexOfPeriod(it.periodUid) } ?: return null
            if (index == C.INDEX_UNSET) return null
            val window = timeline.getPeriod(index, Timeline.Period()).windowIndex
            return timeline.getWindow(window, Timeline.Window()).mediaItem.mediaId
        }
}
