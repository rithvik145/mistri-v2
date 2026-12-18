package com.example.mistri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class FaultsTest {
    private val rate = 400f
    private val rnd = Random(3)

    /** A machine running at 20 Hz, with optional extra parts: (frequency, amplitude). */
    private fun window(vararg parts: Pair<Float, Float>, noise: Float = 0.05f): Analysis {
        fun axis() = FloatArray(512) { i ->
            parts.sumOf { (hz, amp) -> amp * sin(2 * PI * hz * i / rate) }.toFloat() + (rnd.nextFloat() - 0.5f) * noise
        }
        return analyze(axis(), axis(), axis(), rate)
    }

    private val healthy = window(20f to 1f, 40f to 0.1f, 60f to 0.05f)

    private fun strength(live: Analysis) = live.rms / healthy.rms

    @Test fun strongerRunningSpeedIsImbalance() {
        val live = window(20f to 3f, 40f to 0.1f, 60f to 0.05f)
        assertEquals(Fault.IMBALANCE, classify(healthy, live, strength(live)))
    }

    @Test fun growingHarmonicsIsLooseness() {
        val live = window(20f to 1f, 40f to 0.8f, 60f to 0.6f)
        assertEquals(Fault.LOOSENESS, classify(healthy, live, strength(live)))
    }

    @Test fun rattlingAcrossManyFrequenciesIsLooseness() {
        val live = window(20f to 1f, 40f to 0.1f, 60f to 0.05f, noise = 3f)
        assertEquals(Fault.LOOSENESS, classify(healthy, live, strength(live)))
    }

    @Test fun aNewFrequencyAtTheSameStrengthIsNotNamed() {
        val live = window(33f to 1f)
        assertNull(classify(healthy, live, strength(live)))
    }

    @Test fun healthyIsNotNamed() {
        val live = window(20f to 1f, 40f to 0.1f, 60f to 0.05f)
        assertNull(classify(healthy, live, strength(live)))
    }

    @Test fun everyFaultHasWordsInEveryLanguage() {
        for (lang in Lang.entries) for (fault in Fault.entries) {
            assertTrue(faultText(lang, fault).isNotBlank())
            assertTrue(spoken(lang, fault.event()).isNotBlank())
        }
    }

    @Test fun faultGoesToTheAi() {
        val body = JSONObject(requestBody(null, "x", Lang.ENGLISH, Readings(2f, 20f, 20f, 6f, Fault.IMBALANCE)))
        assertEquals("IMBALANCE", body.getJSONObject("readings").getString("fault"))
    }

    @Test fun growingSecondHarmonicIsMisalignment() {
        val live = window(20f to 1f, 40f to 0.8f, 60f to 0.05f)
        assertEquals(Fault.MISALIGNMENT, classify(healthy, live, strength(live)))
    }

    @Test fun misalignmentIsFoundEvenWhenTheLivePeakMovesToTwiceTheSpeed() {
        // The 2x line is now the loudest, so the live peak is at 40 Hz; the healthy peak tells the real speed.
        val live = window(20f to 1f, 40f to 1.6f, 60f to 0.05f)
        assertEquals(40f, live.peakHz, 2f)
        assertEquals(Fault.MISALIGNMENT, classify(healthy, live, strength(live)))
    }

    @Test fun nameplateSpeedIsUsedForTheRunningFrequency() {
        // A louder 33 Hz tone (say, blade pass) hides the 25 Hz running speed from the peak finder.
        val machine = window(25f to 0.3f, 33f to 1f)
        val live = window(25f to 0.95f, 33f to 1f)
        assertEquals(33f, live.peakHz, 1f)
        val strength = live.rms / machine.rms
        assertTrue(classify(machine, live, strength) != Fault.IMBALANCE)
        assertEquals(Fault.IMBALANCE, classify(machine, live, strength, runningHz = 1500 / 60f))
    }

    @Test fun ruleConfidenceStaysBetweenHalfAndAlmostSure() {
        val live = window(20f to 3f, 40f to 0.1f, 60f to 0.05f)
        val c = ruleConfidence(healthy, live, Fault.IMBALANCE)
        assertTrue(c in 0.5f..0.95f)
    }
}
