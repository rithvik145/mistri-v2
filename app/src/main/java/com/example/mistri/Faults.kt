package com.example.mistri

import kotlin.math.abs
import kotlin.math.max

/**
 * Fault types Mistri can name from vibration alone. These are rules of thumb that mechanics use,
 * not certainties, so every message about them says "probably".
 * Dry running is left out on purpose: a phone accelerometer cannot tell it apart reliably.
 * Bearing faults sit far above what a phone accelerometer can sample (see [nyquistNote]), so they are not named here.
 */
enum class Fault { IMBALANCE, LOOSENESS, MISALIGNMENT }

/** Power within a few percent of [hz]. */
private fun bandPower(a: Analysis, hz: Float): Float {
    if (hz <= 0f) return 0f
    val width = max(a.hzPerBin * 1.5f, hz * 0.08f)
    var sum = 0f
    for (k in a.spectrum.indices) if (abs(k * a.hzPerBin - hz) <= width) sum += a.spectrum[k]
    return sum
}

/** Power from 3 Hz up, leaving out the bands around [skip] frequencies. */
private fun otherPower(a: Analysis, skip: List<Float>): Float {
    var sum = 0f
    for (k in a.spectrum.indices) {
        val f = k * a.hzPerBin
        if (f < 3f) continue
        if (skip.any { abs(f - it) <= max(a.hzPerBin * 1.5f, it * 0.08f) }) continue
        sum += a.spectrum[k]
    }
    return sum
}

/**
 * Compares the live vibration with the healthy one at the moment of an alert.
 * - Imbalance: the machine shakes harder and the extra energy sits at one frequency (1x running speed).
 * - Misalignment: the energy at 2x running speed grows much more than at 1x or 3x.
 * - Looseness: energy grows at 2x and 3x that frequency, or spreads across many frequencies (rattling).
 * [runningHz] is the nameplate's speed (rpm / 60) when known. Without it the running speed is taken from the
 * live peak, or from the healthy peak when the live peak sits at twice that.
 * Returns null when the change does not look clearly like any of them.
 */
fun classify(healthy: Analysis, live: Analysis, strengthRatio: Float, runningHz: Float? = null): Fault? {
    val nyquist = live.hzPerBin * live.spectrum.size
    val f = runningHz?.takeIf { it >= 3f && it < nyquist }
        ?: healthy.peakHz.takeIf { it >= 3f && abs(live.peakHz - 2 * it) <= max(live.hzPerBin * 1.5f, it * 0.08f) }
        ?: live.peakHz
    if (f < 3f) return null
    val floor = max(healthy.spectrum.sum() * 1e-3f, 1e-9f)
    fun ratio(liveP: Float, healthyP: Float) = (liveP + floor) / (healthyP + floor)
    val harmonics = listOf(2 * f, 3 * f)
    val main = ratio(bandPower(live, f), bandPower(healthy, f))
    val second = ratio(bandPower(live, 2 * f), bandPower(healthy, 2 * f))
    val third = ratio(bandPower(live, 3 * f), bandPower(healthy, 3 * f))
    val overtones = ratio(harmonics.sumOf { bandPower(live, it).toDouble() }.toFloat(), harmonics.sumOf { bandPower(healthy, it).toDouble() }.toFloat())
    val spread = ratio(otherPower(live, listOf(f) + harmonics), otherPower(healthy, listOf(f) + harmonics))
    return when {
        strengthRatio >= 1.3f && main >= 2.5f && main >= 2f * overtones && main >= 2f * spread -> Fault.IMBALANCE
        2 * f < nyquist && second >= 2.5f && second >= 2f * third && second >= 1.5f * main && second >= 1.5f * spread -> Fault.MISALIGNMENT
        overtones >= 2.5f && overtones >= 1.5f * main -> Fault.LOOSENESS
        spread >= 2.5f && spread >= 1.5f * main -> Fault.LOOSENESS
        else -> null
    }
}

/** How sure the rule is, from 0.5 to 0.95: how far the deciding ratio cleared its threshold. Not a trained probability. */
fun ruleConfidence(healthy: Analysis, live: Analysis, fault: Fault, runningHz: Float? = null): Float {
    val f = runningHz ?: live.peakHz
    val floor = max(healthy.spectrum.sum() * 1e-3f, 1e-9f)
    fun ratio(hz: Float) = (bandPower(live, hz) + floor) / (bandPower(healthy, hz) + floor)
    val margin = when (fault) {
        Fault.IMBALANCE -> ratio(f) / 2.5f
        Fault.MISALIGNMENT -> ratio(2 * f) / 2.5f
        Fault.LOOSENESS -> (ratio(2 * f) + ratio(3 * f)) / 5f
    }
    return (0.5f + 0.15f * kotlin.math.ln(margin.coerceAtLeast(1f))).coerceIn(0.5f, 0.95f)
}

/** The highest frequency the phone's accelerometer can see: half its sampling rate. */
fun nyquistNote(sampleRate: Float) = sampleRate / 2f

/** The spoken warning for a named fault. */
fun Fault.event() = when (this) {
    Fault.IMBALANCE -> Event.IMBALANCE
    Fault.LOOSENESS -> Event.LOOSENESS
    Fault.MISALIGNMENT -> Event.MISALIGNMENT
}

/** The short "likely cause" line shown under the status. */
fun faultText(lang: Lang, fault: Fault): String = when (lang) {
    Lang.ENGLISH -> when (fault) {
        Fault.IMBALANCE -> "Likely cause: out of balance"
        Fault.LOOSENESS -> "Likely cause: something is loose"
        Fault.MISALIGNMENT -> "Likely cause: shafts out of line (misalignment)"
    }
    Lang.HINDI -> when (fault) {
        Fault.IMBALANCE -> "शायद वजह: संतुलन बिगड़ा है"
        Fault.LOOSENESS -> "शायद वजह: कुछ ढीला है"
        Fault.MISALIGNMENT -> "शायद वजह: शाफ़्ट सीध में नहीं है"
    }
    Lang.TAMIL -> when (fault) {
        Fault.IMBALANCE -> "காரணம் இருக்கலாம்: பேலன்ஸ் சரியில்ல"
        Fault.LOOSENESS -> "காரணம் இருக்கலாம்: ஏதோ லூஸா இருக்கு"
        Fault.MISALIGNMENT -> "காரணம் இருக்கலாம்: ஷாஃப்ட் நேரா இல்ல (misalignment)"
    }
}
