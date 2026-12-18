package com.example.mistri

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What one window of vibration looks like. [spectrum] is power per FFT bin.
 * [gravity] is the average acceleration on each axis, which shows which way up the phone is lying.
 */
class Analysis(
    val rms: Float,
    val peakHz: Float,
    val spectrum: FloatArray,
    val hzPerBin: Float,
    val features: FloatArray,
    val gravity: FloatArray = FloatArray(3),
)

/** The angle in degrees between two directions, or null if either is too weak to tell (no gravity measured). */
fun angleBetween(a: FloatArray, b: FloatArray): Float? {
    val na = sqrt(a.sumOf { it.toDouble() * it }).toFloat()
    val nb = sqrt(b.sumOf { it.toDouble() * it }).toFloat()
    if (na < 5f || nb < 5f) return null
    val cos = (a[0] * b[0] + a[1] * b[1] + a[2] * b[2]) / (na * nb)
    return Math.toDegrees(acos(cos.coerceIn(-1f, 1f).toDouble())).toFloat()
}

private val BAND_EDGES_HZ = floatArrayOf(3f, 8f, 13f, 18f, 25f, 35f, 50f, 70f, 100f)

/** Analyses one window of 3-axis acceleration. Array length must be a power of two. */
fun analyze(x: FloatArray, y: FloatArray, z: FloatArray, sampleRate: Float): Analysis {
    val n = x.size
    val power = FloatArray(n / 2)
    val gravity = FloatArray(3)
    var variance = 0.0
    for ((index, axis) in arrayOf(x, y, z).withIndex()) {
        val mean = axis.average() // removes gravity
        gravity[index] = mean.toFloat()
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        for (i in 0 until n) {
            val v = axis[i] - mean
            variance += v * v / n
            re[i] = v * (0.5 - 0.5 * cos(2 * PI * i / (n - 1))) // Hann window
        }
        fft(re, im)
        for (k in power.indices) {
            power[k] += ((re[k] * re[k] + im[k] * im[k]) / (n.toDouble() * n)).toFloat()
        }
    }
    val hzPerBin = sampleRate / n
    var peak = -1
    for (k in power.indices) {
        if (k * hzPerBin >= 3f && (peak < 0 || power[k] > power[peak])) peak = k
    }
    val rms = sqrt(variance).toFloat()
    val features = FloatArray(BAND_EDGES_HZ.size) { b ->
        if (b == BAND_EDGES_HZ.size - 1) {
            log10(rms + 1e-4f) * 2 // overall level
        } else {
            var energy = 0f
            for (k in power.indices) {
                val f = k * hzPerBin
                if (f >= BAND_EDGES_HZ[b] && f < BAND_EDGES_HZ[b + 1]) energy += power[k]
            }
            log10(energy + 1e-5f)
        }
    }
    return Analysis(rms, maxOf(peak, 0) * hzPerBin, power, hzPerBin, features, gravity)
}

internal fun fft(re: DoubleArray, im: DoubleArray) {
    val n = re.size
    var j = 0
    for (i in 1 until n) {
        var bit = n shr 1
        while (j and bit != 0) {
            j = j xor bit
            bit = bit shr 1
        }
        j = j xor bit
        if (i < j) {
            re[i] = re[j].also { re[j] = re[i] }
            im[i] = im[j].also { im[j] = im[i] }
        }
    }
    var len = 2
    while (len <= n) {
        val ang = -2 * PI / len
        for (start in 0 until n step len) {
            for (k in 0 until len / 2) {
                val wr = cos(ang * k)
                val wi = sin(ang * k)
                val a = start + k
                val b = a + len / 2
                val tr = re[b] * wr - im[b] * wi
                val ti = re[b] * wi + im[b] * wr
                re[b] = re[a] - tr
                im[b] = im[a] - ti
                re[a] += tr
                im[a] += ti
            }
        }
        len = len shl 1
    }
}

enum class Status { NO_BASELINE, LEARNING, NORMAL, CHECKING, ALERT, STOPPED, MOVED }

/** Everything the detector learned about one healthy machine, so it can be saved and brought back. */
class Learned(
    val mean: FloatArray,
    val spread: FloatArray,
    val rms: Float,
    val baseline: Analysis,
)

/** Learns a machine's healthy vibration, then flags sustained departures from it. */
class Detector(
    private val threshold: Float = 4f,
    private val windowsToFlip: Int = 3,
    private val minWindows: Int = 6,
    private val movedDegrees: Float = 25f,
) {
    var status = Status.NO_BASELINE
        private set
    var score = 0f
        private set
    var baseline: Analysis? = null
        private set

    private val samples = mutableListOf<Analysis>()
    private var mean = FloatArray(0)
    private var spread = FloatArray(0)
    private var baselineRms = 0f
    private var bad = 0
    private var good = 0
    private var moved = 0

    fun startLearning() {
        samples.clear()
        baseline = null
        score = 0f
        status = Status.LEARNING
    }

    /** Returns false if there was not enough data to learn from. */
    fun finishLearning(): Boolean {
        if (samples.size < minWindows) {
            status = Status.NO_BASELINE
            return false
        }
        val size = samples[0].features.size
        mean = FloatArray(size) { i -> samples.map { it.features[i] }.average().toFloat() }
        spread = FloatArray(size) { i ->
            val v = samples.map { (it.features[i] - mean[i]).let { d -> d * d } }.average()
            maxOf(sqrt(v).toFloat(), 0.15f)
        }
        baselineRms = samples.map { it.rms }.average().toFloat()
        val bins = samples[0].spectrum.size
        baseline = Analysis(
            baselineRms,
            samples.map { it.peakHz }.average().toFloat(),
            FloatArray(bins) { k -> samples.map { it.spectrum[k] }.average().toFloat() },
            samples[0].hzPerBin,
            mean,
            FloatArray(3) { i -> samples.map { it.gravity[i] }.average().toFloat() },
        )
        bad = 0
        good = 0
        moved = 0
        status = Status.NORMAL
        return true
    }

    /** What was learned, or null if nothing has been learned yet. */
    fun learned(): Learned? = baseline?.let { Learned(mean, spread, baselineRms, it) }

    /** Brings back a baseline learned earlier, as if it had just been learned. */
    fun restore(learned: Learned) {
        samples.clear()
        mean = learned.mean.copyOf()
        spread = learned.spread.copyOf()
        baselineRms = learned.rms
        baseline = learned.baseline
        bad = 0
        good = 0
        moved = 0
        score = 0f
        status = Status.NORMAL
    }

    /** Forgets the baseline, for a machine that has not been learned yet. */
    fun forget() {
        samples.clear()
        baseline = null
        score = 0f
        status = Status.NO_BASELINE
    }

    fun add(a: Analysis): Status {
        when (status) {
            Status.NO_BASELINE -> return status
            Status.LEARNING -> {
                samples += a
                return status
            }
            // The baseline belongs to where the phone was. Only learning again fixes that.
            Status.MOVED -> return status
            else -> Unit
        }
        val angle = baseline?.let { angleBetween(it.gravity, a.gravity) }
        if (angle != null && angle > movedDegrees) {
            // Don't judge the machine while the phone itself is being moved.
            if (++moved >= windowsToFlip) {
                score = 0f
                status = Status.MOVED
            }
            return status
        }
        moved = 0
        if (a.rms < baselineRms * 0.25f) {
            bad = 0
            good = 0
            score = 0f
            status = Status.STOPPED
            return status
        }
        score = a.features.indices.maxOf { abs(a.features[it] - mean[it]) / spread[it] }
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
