package com.example.mistri

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.sqrt

/** Raw 3-axis acceleration from one health-check recording. [t] is in nanoseconds. */
class Recording(val x: FloatArray, val y: FloatArray, val z: FloatArray, val t: LongArray) {
    val size get() = x.size
    val seconds get() = if (size < 2) 0f else (t[size - 1] - t[0]) / 1e9f
    /** The rate the phone really delivered, which is often lower than asked for. */
    val sampleRate get() = if (seconds <= 0f) 0f else (size - 1) / seconds
}

/**
 * Turns a recording into the same healthy-style summary the detector learns: windows of [WINDOW] samples with
 * 50% overlap, each analysed, then averaged. Null when the recording is too short for two windows.
 */
fun summarize(rec: Recording): Learned? {
    if (rec.size < WINDOW + WINDOW / 2) return null
    val detector = Detector(minWindows = 2)
    detector.startLearning()
    var start = 0
    while (start + WINDOW <= rec.size) {
        val seconds = (rec.t[start + WINDOW - 1] - rec.t[start]) / 1e9f
        if (seconds > 0f) {
            detector.add(analyze(rec.x.copyOfRange(start, start + WINDOW), rec.y.copyOfRange(start, start + WINDOW), rec.z.copyOfRange(start, start + WINDOW), (WINDOW - 1) / seconds))
        }
        start += WINDOW / 2
    }
    return if (detector.finishLearning()) detector.learned() else null
}

/**
 * Finds taps in the acceleration: a sharp spike well above the running noise. A tap on the machine right next to
 * the phone only shows up clearly when the phone is pressed firmly against it, which is the PDF's mount check.
 */
class TapFinder(private val minJump: Float = 1.0f, private val overNoise: Float = 6f, private val gapNs: Long = 150_000_000L) {
    private var slow = Float.NaN
    private var noise = 0.05f
    private var lastTap = Long.MIN_VALUE / 2
    var taps = 0
        private set

    /** Returns true when this sample is a new tap. */
    fun add(magnitude: Float, timeNs: Long): Boolean {
        if (slow.isNaN()) slow = magnitude
        val jump = abs(magnitude - slow)
        val isTap = jump > minJump && jump > overNoise * noise && timeNs - lastTap > gapNs
        slow += (magnitude - slow) * 0.02f
        // A tap must not raise the noise level it is measured against.
        if (!isTap) noise += (jump - noise) * 0.01f
        if (isTap) {
            lastTap = timeNs
            taps++
        }
        return isTap
    }
}

/**
 * The health check's sensors: a live waveform, the mount check (phone steady and a tap felt through the machine) and
 * a timed recording. Separate from [Engine], which keeps watching for the home screen. Call on the main thread.
 */
class VibrationRecorder(context: Context) : SensorEventListener {
    private val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscope = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    val hasAccelerometer get() = accelerometer != null
    val hasGyroscope get() = gyroscope != null

    private val ring = FloatArray(WAVE_POINTS)
    private var ringAt = 0
    private var slow = Float.NaN
    private var lastDraw = 0L
    private val tapFinder = TapFinder()
    private var spin = 0f
    private var gravity = FloatArray(3)
    private var gravityThen = FloatArray(3)
    private var gravityThenAt = 0L
    private var tilt = 0f

    /** The last few seconds of vibration (acceleration minus its slow average), for drawing. */
    var waveform by mutableStateOf(FloatArray(WAVE_POINTS))
        private set
    var taps by mutableIntStateOf(0)
        private set
    /** True when the phone is lying still: little rotation and gravity not changing direction. */
    var steady by mutableStateOf(false)
        private set
    var sampleRate by mutableFloatStateOf(0f)
        private set
    var secondsLeft by mutableIntStateOf(0)
        private set
    var recording by mutableStateOf(false)
        private set

    private var xs = FloatArray(0)
    private var ys = FloatArray(0)
    private var zs = FloatArray(0)
    private var ts = LongArray(0)
    private var count = 0
    private var endAt = 0L
    private var onDone: ((Recording) -> Unit)? = null
    private var rateCount = 0
    private var rateStart = 0L

    fun start() {
        accelerometer?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST) }
        gyroscope?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        sensors.unregisterListener(this)
        recording = false
        onDone = null
    }

    /** Starts the mount check again: forgets earlier taps. */
    fun resetTaps() {
        taps = 0
    }

    fun record(seconds: Int, done: (Recording) -> Unit) {
        val capacity = seconds * 600
        xs = FloatArray(capacity)
        ys = FloatArray(capacity)
        zs = FloatArray(capacity)
        ts = LongArray(capacity)
        count = 0
        endAt = SystemClock.elapsedRealtime() + seconds * 1000L
        secondsLeft = seconds
        onDone = done
        recording = true
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
            val w = sqrt(event.values[0] * event.values[0] + event.values[1] * event.values[1] + event.values[2] * event.values[2])
            spin += (w - spin) * 0.1f
            return
        }
        val ax = event.values[0]
        val ay = event.values[1]
        val az = event.values[2]
        val magnitude = sqrt(ax * ax + ay * ay + az * az)
        if (slow.isNaN()) slow = magnitude
        slow += (magnitude - slow) * 0.02f
        ring[ringAt] = magnitude - slow
        ringAt = (ringAt + 1) % WAVE_POINTS
        if (tapFinder.add(magnitude, event.timestamp)) taps = tapFinder.taps

        for (i in 0..2) gravity[i] += (event.values[i] - gravity[i]) * 0.05f
        if (event.timestamp - gravityThenAt > 1_000_000_000L) {
            tilt = angleBetween(gravity, gravityThen) ?: 0f
            gravityThen = gravity.copyOf()
            gravityThenAt = event.timestamp
            steady = tilt < 3f && (gyroscope == null || spin < 0.08f)
        }

        rateCount++
        if (rateStart == 0L) rateStart = event.timestamp
        if (event.timestamp - rateStart > 2_000_000_000L) {
            sampleRate = (rateCount - 1) / ((event.timestamp - rateStart) / 1e9f)
            rateCount = 0
            rateStart = 0L
        }

        val now = SystemClock.elapsedRealtime()
        if (recording) {
            if (count < xs.size) {
                xs[count] = ax
                ys[count] = ay
                zs[count] = az
                ts[count] = event.timestamp
                count++
            }
            secondsLeft = ((endAt - now + 999) / 1000).toInt().coerceAtLeast(0)
            if (now >= endAt) {
                recording = false
                val done = onDone
                onDone = null
                done?.invoke(Recording(xs.copyOf(count), ys.copyOf(count), zs.copyOf(count), ts.copyOf(count)))
            }
        }
        if (now - lastDraw > 50) {
            lastDraw = now
            waveform = FloatArray(WAVE_POINTS) { ring[(ringAt + it) % WAVE_POINTS] }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        const val WAVE_POINTS = 600
    }
}
