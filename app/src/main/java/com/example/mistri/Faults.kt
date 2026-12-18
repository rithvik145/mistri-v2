package com.example.mistri

import kotlin.math.abs
import kotlin.math.max

/**
 * Fault types Mistri can name from vibration alone. These are rules of thumb that mechanics use,
 * not certainties, so every message about them says "probably".
 * Dry running is left out on purpose: a phone accelerometer cannot tell it apart reliably.
 */
enum class Fault { IMBALANCE, LOOSENESS }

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
 * - Looseness: energy grows at 2x and 3x that frequency, or spreads across many frequencies (rattling).
 * Returns null when the change does not look clearly like either.
 */
fun classify(healthy: Analysis, live: Analysis, strengthRatio: Float): Fault? {
    val f = live.peakHz
    if (f < 3f) return null
    val floor = max(healthy.spectrum.sum() * 1e-3f, 1e-9f)
    fun ratio(liveP: Float, healthyP: Float) = (liveP + floor) / (healthyP + floor)
    val harmonics = listOf(2 * f, 3 * f)
    val main = ratio(bandPower(live, f), bandPower(healthy, f))
    val overtones = ratio(harmonics.sumOf { bandPower(live, it).toDouble() }.toFloat(), harmonics.sumOf { bandPower(healthy, it).toDouble() }.toFloat())
    val spread = ratio(otherPower(live, listOf(f) + harmonics), otherPower(healthy, listOf(f) + harmonics))
    return when {
        strengthRatio >= 1.3f && main >= 2.5f && main >= 2f * overtones && main >= 2f * spread -> Fault.IMBALANCE
        overtones >= 2.5f && overtones >= 1.5f * main -> Fault.LOOSENESS
        spread >= 2.5f && spread >= 1.5f * main -> Fault.LOOSENESS
        else -> null
    }
}

/** The spoken warning for a named fault. */
fun Fault.event() = when (this) {
    Fault.IMBALANCE -> Event.IMBALANCE
    Fault.LOOSENESS -> Event.LOOSENESS
}

/** The short "likely cause" line shown under the status. */
fun faultText(lang: Lang, fault: Fault): String = when (lang) {
    Lang.ENGLISH -> when (fault) {
        Fault.IMBALANCE -> "Likely cause: out of balance"
        Fault.LOOSENESS -> "Likely cause: something is loose"
    }
    Lang.HINDI -> when (fault) {
        Fault.IMBALANCE -> "शायद वजह: संतुलन बिगड़ा है"
        Fault.LOOSENESS -> "शायद वजह: कुछ ढीला है"
    }
    Lang.TAMIL -> when (fault) {
        Fault.IMBALANCE -> "காரணம் இருக்கலாம்: பேலன்ஸ் சரியில்ல"
        Fault.LOOSENESS -> "காரணம் இருக்கலாம்: ஏதோ லூஸா இருக்கு"
    }
}
