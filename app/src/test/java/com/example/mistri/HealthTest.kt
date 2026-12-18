package com.example.mistri

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class HealthTest {
    private val rate = 200f
    private val rnd = Random(5)

    /** A recording of [seconds] at [rate], with (frequency, amplitude) parts on each axis and gravity on z. */
    private fun recording(vararg parts: Pair<Float, Float>, seconds: Int = 20, noise: Float = 0.02f): Recording {
        val n = (rate * seconds).toInt()
        fun axis(g: Float) = FloatArray(n) { i -> g + parts.sumOf { (hz, a) -> a * sin(2 * PI * hz * i / rate + hz) }.toFloat() + (rnd.nextFloat() - 0.5f) * noise }
        return Recording(axis(0f), axis(0f), axis(9.81f), LongArray(n) { (it * 1e9 / rate).toLong() })
    }

    private val healthyParts = arrayOf(20f to 0.3f, 40f to 0.03f, 60f to 0.015f)
    private val normal = summarize(recording(*healthyParts))!!

    @Test fun featuresMatchThePythonTrainingScript() {
        // Golden values from tools/train_defects.py analyze() for the same signal, so a trained model sees the
        // same numbers on the phone as it saw in training.
        val i = 0 until 512
        val x = FloatArray(512) { (sin(2 * PI * 20 * it / 200.0) + 0.3 * sin(2 * PI * 45 * it / 200.0)).toFloat() }
        val y = FloatArray(512) { (0.5 * cos(2 * PI * 12 * it / 200.0)).toFloat() }
        val z = FloatArray(512) { (9.81 + 0.1 * sin(2 * PI * 70 * it / 200.0)).toFloat() }
        val a = analyze(x, y, z, 200f)
        val python = floatArrayOf(-4.99992f, -1.63077f, -4.94669f, -1.02883f, -4.99992f, -2.07412f, -3.16716f, -3.56043f, -0.17166f)
        assertArrayEquals(python, a.features, 2e-3f)
        assertEquals(0.820573f, a.rms, 1e-4f)
        assertEquals(19.9219f, a.peakHz, 1e-3f)
        assertEquals(512, i.count())
    }

    @Test fun recordingRateIsMeasuredFromTimestamps() {
        assertEquals(200f, recording(seconds = 10).sampleRate, 0.1f)
    }

    @Test fun tooShortARecordingCannotBeJudged() {
        assertNull(summarize(recording(seconds = 2)))
    }

    @Test fun sameVibrationIsHealthy() {
        val r = summarize(recording(*healthyParts))!!
        val result = assess(r, normal, Reference.OWN_BASELINE, rate, 20f)
        assertEquals(Health.HEALTHY, result.health)
        assertTrue(result.score!! >= 75)
        assertNull(result.defect)
        assertNotNull(result.normalSpectrum)
    }

    @Test fun strongerRunningSpeedIsCriticalImbalance() {
        val r = summarize(recording(20f to 0.9f, 40f to 0.03f, 60f to 0.015f))!!
        val result = assess(r, normal, Reference.OWN_BASELINE, rate, 20f)
        assertEquals(Health.CRITICAL, result.health)
        assertEquals(Defect.IMBALANCE, result.defect)
        assertEquals(DefectSource.RULES, result.defectSource)
        assertTrue(result.defectConfidence!! in 0.5f..0.95f)
    }

    @Test fun secondHarmonicIsMisalignment() {
        val r = summarize(recording(20f to 0.3f, 40f to 0.25f, 60f to 0.015f))!!
        val result = assess(r, normal, Reference.OWN_BASELINE, rate, 20f)
        assertTrue(result.health == Health.WARNING || result.health == Health.CRITICAL)
        assertEquals(Defect.MISALIGNMENT, result.defect)
    }

    @Test fun withoutAReferenceThereIsNoVerdict() {
        val result = assess(normal, null, Reference.NONE, rate, 20f)
        assertEquals(Health.NO_REFERENCE, result.health)
        assertNull(result.score)
    }

    @Test fun aSilentMachineIsOff() {
        val r = summarize(recording(20f to 0.01f, noise = 0.002f))!!
        assertEquals(Health.NOT_RUNNING, assess(r, normal, Reference.OWN_BASELINE, rate, 20f).health)
    }

    @Test fun scoreBands() {
        assertEquals(100, healthScore(1f, 1f))
        // The live detector alerts at a change of 4; on a 20-second average that alone is still healthy.
        assertEquals(80, healthScore(4f, 1f))
        assertEquals(Health.HEALTHY, healthFor(healthScore(3f, 1.05f)))
        assertEquals(Health.WARNING, healthFor(healthScore(4f, 1.1f)))
        assertEquals(Health.CRITICAL, healthFor(healthScore(3f, 2.5f)))
        assertEquals(Health.WARNING, healthFor(60))
    }

    @Test fun aTrainedModelNamesTheDefectWhenPresent() {
        // Two classes, decided only by the first input: high means bearing.
        val json = """{"classes":["normal","bearing_fault"],"mean":${zeros(18)},"scale":${ones(18)},
            "weights":[${row(-1f)},${row(1f)}],"bias":[0,0],"test_accuracy":0.9,"dataset":"test"}"""
        val model = DefectModel.fromJson(json)
        assertEquals(0.9f, model.testAccuracy!!, 1e-6f)
        val live = FloatArray(9).also { it[0] = 3f }
        assertEquals("bearing_fault", model.predict(live, FloatArray(9)).first)
        val r = summarize(recording(20f to 0.9f))!!
        val result = assess(r, normal, Reference.OWN_BASELINE, rate, 20f, model = DefectModel.fromJson(json.replace("[${row(-1f)},${row(1f)}]", "[${row(1f)},${row(-1f)}]")))
        assertEquals(DefectSource.MODEL, result.defectSource)
    }

    private fun zeros(n: Int) = (0 until n).joinToString(",", "[", "]") { "0" }
    private fun ones(n: Int) = (0 until n).joinToString(",", "[", "]") { "1" }
    private fun row(first: Float) = (0 until 18).joinToString(",", "[", "]") { if (it == 0) "$first" else "0" }

    @Test fun trainedClassNamesMapToDefects() {
        assertNull(defectForClass("Normal"))
        assertEquals(Defect.BEARING, defectForClass("outer_race_fault"))
        assertEquals(Defect.IMBALANCE, defectForClass("Unbalance"))
        assertEquals(Defect.MISALIGNMENT, defectForClass("horizontal-misalignment"))
        assertEquals(Defect.UNUSUAL, defectForClass("something else"))
    }

    @Test fun checksSurviveSaving() {
        val r = assess(summarize(recording(20f to 0.9f))!!, normal, Reference.OWN_BASELINE, rate, 20f, taught = emptyList())
        val c = newCheck(Machine("m1"), "Pump", MachineType.WATER_PUMP, 0.7f, r, time = 42L)
        val back = checksFromJson(checksToJson(listOf(c))).single()
        assertEquals(c.id, back.id)
        assertEquals(MachineType.WATER_PUMP, back.type)
        assertEquals(r.health, back.result.health)
        assertEquals(r.score, back.result.score)
        assertEquals(r.defect, back.result.defect)
        assertArrayEquals(r.liveSpectrum, back.result.liveSpectrum, 1e-6f)
    }

    @Test fun tapsAreFoundAboveTheMachinesOwnShaking() {
        val taps = TapFinder()
        var found = 0
        for (i in 0 until 2000) {
            val shaking = 9.81f + 0.2f * sin(2 * PI * 20 * i / 400.0).toFloat()
            val tap = if (i == 800 || i == 1400) 4f else 0f
            if (taps.add(shaking + tap, i * 2_500_000L)) found++
        }
        assertEquals(2, found)
    }

    @Test fun everyResultHasWordsInEveryLanguage() {
        for (lang in Lang.entries) {
            for (h in Health.entries) for (d in listOf(null) + Defect.entries) {
                val r = HealthResult(h, 50, d, null, DefectSource.RULES, 1.5f, 5f, 20f, 20f, 200f, 20f, Reference.OWN_BASELINE, 1f, FloatArray(4), null)
                assertTrue(explanation(lang, r).isNotBlank())
                assertTrue(suggestedAction(lang, r).isNotBlank())
                assertTrue(checkWords(lang).health(h).isNotBlank())
            }
            for (d in Defect.entries) assertTrue(defectName(lang, d).isNotBlank())
            for (t in MachineType.entries) assertTrue(machineTypeName(lang, t).isNotBlank())
        }
    }
}
