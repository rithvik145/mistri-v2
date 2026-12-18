package com.example.mistri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class MovedTest {
    private val rate = 400f

    /** A phone vibrating at 15 Hz, with gravity tilted [tilt] degrees away from lying flat. */
    private fun window(tilt: Double, amp: Float = 1f): Analysis {
        val g = 9.81
        val gy = (g * sin(Math.toRadians(tilt))).toFloat()
        val gz = (g * cos(Math.toRadians(tilt))).toFloat()
        fun wave(i: Int) = (amp * sin(2 * PI * 15 * i / rate)).toFloat() + (i % 5) * 0.01f
        val x = FloatArray(512) { wave(it) }
        val y = FloatArray(512) { gy + wave(it) }
        val z = FloatArray(512) { gz + wave(it) }
        return analyze(x, y, z, rate)
    }

    private fun learnedFlat(): Detector = Detector().apply {
        startLearning()
        repeat(10) { add(window(0.0)) }
        finishLearning()
    }

    @Test fun measuresGravity() {
        assertEquals(9.81f, window(0.0).gravity[2], 0.05f)
    }

    @Test fun smallWobbleIsFine() {
        val d = learnedFlat()
        repeat(10) { assertEquals(Status.NORMAL, d.add(window(10.0))) }
    }

    @Test fun pickingUpThePhoneSaysMovedNotProblem() {
        val d = learnedFlat()
        // Handled roughly: strong shaking AND tilted. It must not raise a machine alert.
        assertEquals(Status.NORMAL, d.add(window(60.0, amp = 5f)))
        assertEquals(Status.NORMAL, d.add(window(70.0, amp = 5f)))
        assertEquals(Status.MOVED, d.add(window(80.0, amp = 5f)))
    }

    @Test fun movedStaysUntilLearnedAgain() {
        val d = learnedFlat()
        repeat(3) { d.add(window(90.0)) }
        repeat(5) { assertEquals(Status.MOVED, d.add(window(0.0))) }
        d.startLearning()
        repeat(10) { d.add(window(90.0)) }
        d.finishLearning()
        assertEquals(Status.NORMAL, d.add(window(90.0)))
    }

    @Test fun movedIsAnnouncedOnce() {
        assertEquals(Event.MOVED, eventFor(Status.NORMAL, Status.MOVED, 1f))
        assertNull(eventFor(Status.MOVED, Status.MOVED, 1f))
    }

    @Test fun noGravityMeansNoOpinion() {
        assertNull(angleBetween(FloatArray(3), floatArrayOf(0f, 0f, 9.8f)))
        assertEquals(90f, angleBetween(floatArrayOf(9.8f, 0f, 0f), floatArrayOf(0f, 0f, 9.8f))!!, 0.01f)
    }
}
