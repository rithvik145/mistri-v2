package com.example.mistri

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sqrt

const val SOUND_RATE = 16_000
const val SOUND_FRAME = 2048
/** Eight frames make one window of about one second, so a single clap or word is averaged away. */
const val SOUND_FRAMES = 8

private val SOUND_BANDS_HZ = floatArrayOf(100f, 200f, 400f, 700f, 1000f, 1500f, 2000f, 3000f, 4000f, 5500f, 7900f)

/**
 * Turns about one second of sound into the same kind of [Analysis] the vibration uses, so one [Detector] design
 * works for both. Features are log energies in bands from 100 Hz to 7.9 kHz, plus the overall level.
 */
fun analyzeSound(samples: FloatArray, sampleRate: Int = SOUND_RATE): Analysis {
    val n = SOUND_FRAME
    val frames = samples.size / n
    require(frames >= 1) { "Need at least $n samples" }
    val power = FloatArray(n / 2)
    var variance = 0.0
    val hann = DoubleArray(n) { 0.5 - 0.5 * cos(2 * PI * it / (n - 1)) }
    for (f in 0 until frames) {
        val start = f * n
        var mean = 0.0
        for (i in 0 until n) mean += samples[start + i]
        mean /= n
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        for (i in 0 until n) {
            val v = samples[start + i] - mean
            variance += v * v / (n * frames)
            re[i] = v * hann[i]
        }
        fft(re, im)
        for (k in power.indices) power[k] += ((re[k] * re[k] + im[k] * im[k]) / (n.toDouble() * n * frames)).toFloat()
    }
    val hzPerBin = sampleRate.toFloat() / n
    var peak = 0
    for (k in power.indices) if (k * hzPerBin >= SOUND_BANDS_HZ[0] && power[k] > power[peak]) peak = k
    val rms = sqrt(variance).toFloat()
    val features = FloatArray(SOUND_BANDS_HZ.size) { b ->
        if (b == SOUND_BANDS_HZ.size - 1) {
            log10(rms + 1e-5f) * 2
        } else {
            var energy = 0f
            for (k in power.indices) {
                val hz = k * hzPerBin
                if (hz >= SOUND_BANDS_HZ[b] && hz < SOUND_BANDS_HZ[b + 1]) energy += power[k]
            }
            log10(energy + 1e-9f)
        }
    }
    return Analysis(rms, peak * hzPerBin, power, hzPerBin, features)
}

/** How far the vibration must move (in the detector's units, alert at 4) for a sound change to count as the machine. */
const val AGREE_SCORE = 2f

/**
 * The PDF's noise rejection: a sound change counts only if the accelerometer also feels something, either a
 * vibration change of at least half the alert level or the detector already checking or alerting.
 */
fun soundIsMachine(vibrationScore: Float, vibrationStatus: Status) =
    vibrationStatus == Status.CHECKING || vibrationStatus == Status.ALERT || vibrationScore >= AGREE_SCORE

/** A detector tuned for sound: rooms are noisier than a machine's body, so it needs a bigger change. */
fun soundDetector() = Detector(threshold = 5f, windowsToFlip = 3, minWindows = 6)

fun hasMicPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/**
 * Listens to the microphone on its own thread and hands one [Analysis] per second to [onWindow] on the main thread.
 * Nothing is recorded to a file and nothing leaves the phone: each second of sound is reduced to numbers and dropped.
 */
class Ear(private val onWindow: (Analysis, FloatArray?) -> Unit) {
    /** Set to also run the pretrained sound model on each window (on the microphone thread). */
    @Volatile var embed: ((FloatArray) -> FloatArray?)? = null
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var generation = 0
    private var thread: Thread? = null

    val running get() = thread != null

    @SuppressLint("MissingPermission") // checked with hasMicPermission() first
    fun start(context: Context): Boolean {
        if (thread != null) return true
        if (!hasMicPermission(context)) return false
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        // Ask for sound without noise suppression or automatic volume, which would hide changes in the machine.
        val source = if (audio.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true") {
            MediaRecorder.AudioSource.UNPROCESSED
        } else {
            MediaRecorder.AudioSource.VOICE_RECOGNITION
        }
        val minBuffer = AudioRecord.getMinBufferSize(SOUND_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) return false
        val record = runCatching {
            AudioRecord(source, SOUND_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, SOUND_FRAME * 4))
        }.getOrNull()
        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            record?.release()
            return false
        }
        val mine = ++generation
        thread = Thread({
            val shorts = ShortArray(SOUND_FRAME * SOUND_FRAMES)
            try {
                record.startRecording()
                while (generation == mine) {
                    var got = 0
                    while (got < shorts.size && generation == mine) {
                        val n = record.read(shorts, got, shorts.size - got)
                        if (n <= 0) break
                        got += n
                    }
                    if (got < shorts.size) break
                    val samples = FloatArray(shorts.size) { shorts[it] / 32768f }
                    val analysis = analyzeSound(samples)
                    val embedding = embed?.let { f -> runCatching { f(samples) }.getOrNull() }
                    main.post { if (generation == mine) onWindow(analysis, embedding) }
                }
            } catch (e: Exception) {
                Log.w("MistriEar", "microphone stopped", e)
            } finally {
                runCatching { record.stop() }
                record.release()
            }
        }, "mistri-ear").apply { start() }
        return true
    }

    fun stop() {
        generation++
        thread = null
    }
}

class SoundWords(
    val toggle: String,
    val explain: String,
    val learnAgain: String,
    val denied: String,
    val alertLine: String,
)

fun soundWords(lang: Lang): SoundWords = when (lang) {
    Lang.ENGLISH -> SoundWords(
        toggle = "Also listen with the microphone",
        explain = "For faults you hear before you feel. Only while Mistri is open. Sound is never saved or sent.",
        learnAgain = "Press Learn again so Mistri learns how this machine sounds.",
        denied = "Microphone permission was not given.",
        alertLine = "It sounds different from usual",
    )
    Lang.HINDI -> SoundWords(
        toggle = "माइक्रोफ़ोन से भी सुनें",
        explain = "उन दिक्कतों के लिए जो महसूस होने से पहले सुनाई देती हैं। सिर्फ़ Mistri खुला होने पर। आवाज़ न सेव होती है, न कहीं भेजी जाती है।",
        learnAgain = "'फिर से सीखो' दबाएँ ताकि Mistri इस मशीन की आवाज़ भी सीख ले।",
        denied = "माइक्रोफ़ोन की अनुमति नहीं मिली।",
        alertLine = "आवाज़ रोज़ से अलग है",
    )
    Lang.TAMIL -> SoundWords(
        toggle = "Microphone-லயும் கேளு",
        explain = "உணர்றதுக்கு முன்னாடியே கேக்குற பிரச்சனைகளுக்கு. Mistri திறந்திருக்கும்போது மட்டும். சத்தம் save ஆகாது, எங்கயும் அனுப்பப்படாது.",
        learnAgain = "இந்த மெஷினோட சத்தத்தையும் கத்துக்க 'மறுபடி கத்துக்கோ' அழுத்துங்க.",
        denied = "Microphone permission கிடைக்கல.",
        alertLine = "சத்தம் வழக்கத்தை விட வித்தியாசமா இருக்கு",
    )
}
