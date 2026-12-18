package com.example.mistri

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class SoundTest {
    private val rnd = Random(11)
    private val samples = SOUND_FRAME * SOUND_FRAMES

    /** About one second of a motor hum, with an optional extra tone (a squeal) and room noise. */
    private fun second(vararg tones: Pair<Float, Float>, noise: Float = 0.01f): Analysis = analyzeSound(
        FloatArray(samples) { i ->
            tones.sumOf { (hz, amp) -> amp * sin(2 * PI * hz * i / SOUND_RATE) }.toFloat() + (rnd.nextFloat() - 0.5f) * noise
        },
    )

    private val hum = arrayOf(300f to 0.2f, 600f to 0.05f)

    private fun learned(): Detector = soundDetector().apply {
        startLearning()
        repeat(10) { add(second(*hum)) }
        assertTrue(finishLearning())
    }

    @Test fun findsTheLoudestTone() = assertEquals(300f, second(*hum).peakHz, 10f)

    @Test fun steadyHumStaysNormal() {
        val d = learned()
        repeat(20) { assertEquals(Status.NORMAL, d.add(second(*hum))) }
    }

    @Test fun aNewSquealAlertsAfterThreeSeconds() {
        val d = learned()
        val squeal = arrayOf(*hum, 3200f to 0.1f)
        assertEquals(Status.CHECKING, d.add(second(*squeal)))
        assertEquals(Status.CHECKING, d.add(second(*squeal)))
        assertEquals(Status.ALERT, d.add(second(*squeal)))
    }

    @Test fun oneShortNoiseDoesNotAlert() {
        val d = learned()
        d.add(second(*hum, 3200f to 0.1f))
        assertEquals(Status.NORMAL, d.add(second(*hum)))
    }

    @Test fun soundBaselineIsSavedWithTheMachine() {
        val sound = learned().learned()!!
        val m = Machines.firstTime().let { it.update(it.selectedId) { x -> x.copy(sound = sound) } }
        val back = machinesFromJson(machinesToJson(m))!!
        assertEquals(sound.baseline.spectrum.size, back.selected.sound!!.baseline.spectrum.size)
    }

    @Test fun soundChangeGoesToTheAi() {
        val body = JSONObject(requestBody(null, "x", Lang.ENGLISH, Readings(1f, 20f, 20f, 1f, null, 7.5f)))
        assertEquals(7.5, body.getJSONObject("readings").getDouble("soundChange"), 0.01)
    }

    @Test fun soundWarningInEveryLanguage() {
        for (lang in Lang.entries) assertTrue(spoken(lang, Event.SOUND).isNotBlank())
        assertTrue(Event.SOUND in ALERT_EVENTS)
    }

    @Test fun aSoundTheMachineDoesNotFeelIsBackgroundNoise() {
        assertTrue(!soundIsMachine(0.5f, Status.NORMAL))
        assertTrue(soundIsMachine(2.5f, Status.NORMAL))
        assertTrue(soundIsMachine(0.5f, Status.CHECKING))
    }
}
