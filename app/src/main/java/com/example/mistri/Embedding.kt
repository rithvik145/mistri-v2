package com.example.mistri

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.channels.FileChannel
import kotlin.math.sqrt

/** YAMNet's input: 0.975 s of 16 kHz mono sound. */
const val EMBED_SAMPLES = 15_600

/**
 * The PDF's anomaly layer: a pretrained audio model (YAMNet, trained on AudioSet) turns each second of sound into
 * 521 scores, one per kind of sound. How far those scores move from the machine's healthy average is a second,
 * learned way to notice a changed sound, alongside the band energies in [analyzeSound].
 */
class SoundEmbedder private constructor(private val interpreter: Interpreter) : AutoCloseable {
    private val size = interpreter.getOutputTensor(0).shape().last()

    /** [samples] are 16 kHz floats from -1 to 1; the last [EMBED_SAMPLES] are used. Not thread-safe. */
    fun embed(samples: FloatArray): FloatArray {
        val input = if (samples.size == EMBED_SAMPLES) samples else samples.copyOfRange(samples.size - EMBED_SAMPLES, samples.size)
        val out = Array(1) { FloatArray(size) }
        interpreter.run(input, out)
        return out[0]
    }

    override fun close() = interpreter.close()

    companion object {
        fun load(context: Context): SoundEmbedder? = runCatching {
            val buffer = context.assets.openFd("ml/yamnet.tflite").use { fd ->
                FileInputStream(fd.fileDescriptor).channel.use { it.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength) }
            }
            SoundEmbedder(Interpreter(buffer, Interpreter.Options().setNumThreads(1)))
        }.getOrNull()
    }
}

fun cosineDistance(a: FloatArray, b: FloatArray): Float {
    var dot = 0.0
    var na = 0.0
    var nb = 0.0
    for (i in 0 until minOf(a.size, b.size)) {
        dot += a[i] * b[i]
        na += a[i] * a[i]
        nb += b[i] * b[i]
    }
    if (na == 0.0 || nb == 0.0) return 1f
    return (1.0 - dot / sqrt(na * nb)).toFloat()
}

/** The healthy average embedding and how far healthy seconds usually sit from it. */
class EmbeddingBaseline(val mean: FloatArray, val distMean: Float, val distSpread: Float)

/** Like [Detector], but on embeddings: alerts when the distance from healthy stays well above normal. */
class EmbeddingDetector(
    private val threshold: Float = 5f,
    private val windowsToFlip: Int = 3,
    private val minWindows: Int = 6,
) {
    var status = Status.NO_BASELINE
        private set
    var score = 0f
        private set
    private val samples = mutableListOf<FloatArray>()
    private var baseline: EmbeddingBaseline? = null
    private var bad = 0
    private var good = 0

    fun startLearning() {
        samples.clear()
        baseline = null
        score = 0f
        status = Status.LEARNING
    }

    fun finishLearning(): Boolean {
        if (samples.size < minWindows) {
            forget()
            return false
        }
        val n = samples[0].size
        val mean = FloatArray(n) { i -> samples.sumOf { it[i].toDouble() }.toFloat() / samples.size }
        val d = samples.map { cosineDistance(it, mean) }
        val dm = d.average().toFloat()
        val ds = sqrt(d.map { (it - dm) * (it - dm) }.average()).toFloat()
        restore(EmbeddingBaseline(mean, dm, maxOf(ds, 0.02f)))
        return true
    }

    fun learned() = baseline

    fun restore(b: EmbeddingBaseline) {
        samples.clear()
        baseline = b
        bad = 0
        good = 0
        score = 0f
        status = Status.NORMAL
    }

    fun forget() {
        samples.clear()
        baseline = null
        score = 0f
        status = Status.NO_BASELINE
    }

    fun add(e: FloatArray): Status {
        when (status) {
            Status.NO_BASELINE -> return status
            Status.LEARNING -> {
                samples += e
                return status
            }
            else -> Unit
        }
        val b = baseline ?: return status
        score = ((cosineDistance(e, b.mean) - b.distMean) / b.distSpread).coerceAtLeast(0f)
        if (score > threshold) {
            bad++
            good = 0
            status = if (status == Status.ALERT || bad >= windowsToFlip) Status.ALERT else Status.CHECKING
        } else {
            good++
            bad = 0
            status = if (status == Status.ALERT && good < windowsToFlip) Status.ALERT else Status.NORMAL
        }
        return status
    }
}

fun embeddingToJson(b: EmbeddingBaseline): JSONObject = JSONObject()
    .put("mean", JSONArray().also { a -> b.mean.forEach { a.put(it.toDouble()) } })
    .put("distMean", b.distMean.toDouble())
    .put("distSpread", b.distSpread.toDouble())

fun embeddingFromJson(o: JSONObject?): EmbeddingBaseline? = o?.let {
    runCatching {
        val m = it.getJSONArray("mean")
        EmbeddingBaseline(FloatArray(m.length()) { i -> m.getDouble(i).toFloat() }, it.getDouble("distMean").toFloat(), it.getDouble("distSpread").toFloat())
    }.getOrNull()
}
