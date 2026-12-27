package com.callmetrinity.fuoco.soundmap

import android.content.res.AssetManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.tensorflow.lite.Interpreter

/** Le modèle, chargé une fois pour tous les [Yamnet]. En `.bin` : Android ne compresse pas les `.tflite`. */
class YamnetModel(assets: AssetManager) {
    internal val bytes: ByteBuffer = assets.open("yamnet.bin").use { it.readBytes() }.let {
        ByteBuffer.allocateDirect(it.size).order(ByteOrder.nativeOrder()).put(it).apply { rewind() }
    }
}

/**
 * Modèle de Google entraîné à reconnaître les sons (voir `assets/yamnet.txt`). On n'en garde pas les
 * étiquettes, trop vagues sur la musique, mais l'empreinte dont il les tire.
 *
 * Un seul fil à la fois par instance.
 */
class Yamnet(model: YamnetModel) : AutoCloseable {
    private val interpreter = Interpreter(model.bytes, Interpreter.Options().setNumThreads(1))
    private val input = ByteBuffer.allocateDirect(WINDOW * 4).order(ByteOrder.nativeOrder())
    private val output = ByteBuffer.allocateDirect(EMBEDDING_SIZE)
    private val scale = interpreter.getOutputTensor(0).quantizationParams()

    /** Empreinte moyenne des extraits, ou `null` s'ils durent moins d'une seconde. */
    fun embed(excerpts: List<Excerpt>): FloatArray? {
        val sum = FloatArray(EMBEDDING_SIZE)
        var windows = 0
        for (excerpt in excerpts) {
            val samples = resample(excerpt, SAMPLE_RATE)
            for (start in 0..samples.size - WINDOW step WINDOW) {
                input.rewind()
                for (i in start until start + WINDOW) input.putFloat(samples[i])
                input.rewind()
                output.rewind()
                interpreter.run(input, output)
                for (i in sum.indices) sum[i] += (output.get(i) - scale.zeroPoint) * scale.scale
                windows++
            }
        }
        return if (windows == 0) null else FloatArray(sum.size) { sum[it] / windows }
    }

    override fun close() = interpreter.close()

    companion object {
        const val EMBEDDING_SIZE = 1_024
        private const val SAMPLE_RATE = 16_000
        private const val WINDOW = 15_600
    }
}
