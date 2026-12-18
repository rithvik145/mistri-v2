package com.example.mistri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class DetectorTest {
    private val rate = 400f
    private val rnd = Random(7)

    private fun window(hz: Float, amp: Float): Analysis {
        fun axis() = FloatArray(512) {
            (amp * sin(2 * PI * hz * it / rate)).toFloat() + (rnd.nextFloat() - 0.5f) * 0.1f
        }
        return analyze(axis(), axis(), axis(), rate)
    }

    private fun learned(): Detector {
        val d = Detector()
        d.startLearning()
        repeat(15) { d.add(window(15f, 1f)) }
        assertTrue(d.finishLearning())
        return d
    }

    @Test fun findsTheDominantFrequency() {
        assertEquals(15f, window(15f, 1f).peakHz, 1f)
    }

    @Test fun healthyMachineStaysNormal() {
        val d = learned()
        repeat(40) { assertEquals(Status.NORMAL, d.add(window(15f, 1f))) }
    }

    @Test fun strongImbalanceAlertsAfterThreeWindows() {
        val d = learned()
        assertEquals(Status.CHECKING, d.add(window(15f, 4f)))
        assertEquals(Status.CHECKING, d.add(window(15f, 4f)))
        assertEquals(Status.ALERT, d.add(window(15f, 4f)))
    }

    @Test fun newFrequencyAlerts() {
        val d = learned()
        repeat(2) { d.add(window(42f, 1f)) }
        assertEquals(Status.ALERT, d.add(window(42f, 1f)))
    }

    @Test fun singleBumpDoesNotAlert() {
        val d = learned()
        d.add(window(15f, 4f))
        assertEquals(Status.NORMAL, d.add(window(15f, 1f)))
    }

    @Test fun alertClearsAfterThreeGoodWindows() {
        val d = learned()
        repeat(3) { d.add(window(15f, 4f)) }
        repeat(2) { assertEquals(Status.ALERT, d.add(window(15f, 1f))) }
        assertEquals(Status.NORMAL, d.add(window(15f, 1f)))
    }

    @Test fun stoppedMachineIsNotAFault() {
        val d = learned()
        assertEquals(Status.STOPPED, d.add(window(15f, 0f)))
    }

    @Test fun cannotLearnFromTooFewWindows() {
        val d = Detector()
        d.startLearning()
        d.add(window(15f, 1f))
        assertTrue(!d.finishLearning())
    }
}
