package com.example.mistri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriftTeachTest {
    private fun days(vararg ratios: Float, windows: Int = 100) = ratios.mapIndexed { i, r -> DayPoint(1000L + i, windows, r, 1f) }

    @Test fun dailyAverageIsARunningMean() {
        var points = emptyList<DayPoint>()
        points = addToDay(points, 5, 1f, 0f)
        points = addToDay(points, 5, 2f, 2f)
        points = addToDay(points, 5, 3f, 4f)
        assertEquals(1, points.size)
        assertEquals(3, points[0].windows)
        assertEquals(2f, points[0].strengthRatio, 1e-5f)
        assertEquals(2f, points[0].score, 1e-5f)
        points = addToDay(points, 6, 1f, 0f)
        assertEquals(2, points.size)
    }

    @Test fun oldDaysAreDropped() {
        var points = emptyList<DayPoint>()
        for (d in 0L until 100L) points = addToDay(points, d, 1f, 0f)
        assertEquals(60, points.size)
        assertEquals(99L, points.last().day)
    }

    @Test fun steadyMachineIsNotWorsening() {
        val drift = driftOf(days(1f, 1.01f, 0.99f, 1f, 1.02f, 0.98f))!!
        assertFalse(drift.worsening)
    }

    @Test fun slowClimbIsWorsening() {
        // 2% stronger every day is about 50% a month.
        val drift = driftOf(days(1f, 1.02f, 1.04f, 1.06f, 1.08f, 1.10f))!!
        assertTrue(drift.percentPer30Days > 40f)
        assertTrue(drift.worsening)
    }

    @Test fun tooFewDaysAreNotEnough() {
        assertFalse(driftOf(days(1f, 1.2f, 1.4f))!!.worsening)
        assertNull(driftOf(days(1f)))
        // Days with almost no running are left out.
        assertNull(driftOf(days(1f, 2f, windows = 3)))
    }

    @Test fun driftSurvivesSaving() {
        val m = Machine("a", drift = days(1f, 1.1f))
        val back = machinesFromJson(machinesToJson(Machines(listOf(m), "a")))!!.selected
        assertEquals(m.drift, back.drift)
    }

    private fun learned(): Learned {
        val mean = FloatArray(9) { -3f }
        val spread = FloatArray(9) { 0.5f }
        return Learned(mean, spread, 0.1f, Analysis(0.1f, 20f, FloatArray(4), 1f, mean))
    }

    private fun live(vararg bumps: Pair<Int, Float>): Analysis {
        val f = FloatArray(9) { -3f }
        for ((i, d) in bumps) f[i] += d
        return Analysis(0.2f, 20f, FloatArray(4), 1f, f)
    }

    @Test fun aNamedProblemIsRecognisedNextTime() {
        val sig = signature(live(3 to 2f, 4 to 1.5f), learned())
        val taught = listOf(TaughtFault("loose bolt", sig), TaughtFault("dry run", signature(live(0 to 3f), learned())))
        val again = signature(live(3 to 2.2f, 4 to 1.4f), learned())
        assertEquals("loose bolt", bestMatch(again, taught)?.first?.name)
    }

    @Test fun aDifferentProblemIsNotGivenTheName() {
        val taught = listOf(TaughtFault("loose bolt", signature(live(3 to 2f), learned())))
        assertNull(bestMatch(signature(live(7 to 2f), learned()), taught))
        // A tiny change is not named at all.
        assertNull(bestMatch(signature(live(3 to 0.2f), learned()), taught))
    }

    @Test fun namedProblemsSurviveSaving() {
        val m = Machine("a", taught = listOf(TaughtFault("loose bolt", floatArrayOf(1f, 2f, 3f))), type = MachineType.WATER_PUMP)
        val back = machinesFromJson(machinesToJson(Machines(listOf(m), "a")))!!.selected
        assertEquals("loose bolt", back.taught.single().name)
        assertEquals(3f, back.taught.single().signature[2], 1e-6f)
        assertEquals(MachineType.WATER_PUMP, back.type)
    }

    @Test fun everyLanguageHasDriftAndTeachWords() {
        for (lang in Lang.entries) {
            assertTrue(driftText(lang, Drift(30f, 6, 1.2f)).isNotBlank())
            assertNotNull(teachWords(lang).looksLike("x"))
        }
    }
}
