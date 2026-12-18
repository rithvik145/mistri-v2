package com.example.mistri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class EmbeddingTypeTest {
    private val rnd = Random(9)

    /** A fake 521-score embedding: mostly class [main], with a little noise. */
    private fun embedding(main: Int, other: Int? = null, mix: Float = 0f) = FloatArray(521) { i ->
        (if (i == main) 1f - mix else 0f) + (if (i == other) mix else 0f) + rnd.nextFloat() * 0.02f
    }

    private fun learned() = EmbeddingDetector().apply {
        startLearning()
        repeat(10) { add(embedding(5)) }
        assertTrue(finishLearning())
    }

    @Test fun sameSoundStaysNormal() {
        val d = learned()
        repeat(10) { assertEquals(Status.NORMAL, d.add(embedding(5))) }
    }

    @Test fun aNewKindOfSoundAlertsAfterThreeSeconds() {
        val d = learned()
        assertEquals(Status.CHECKING, d.add(embedding(5, 40, 0.8f)))
        assertEquals(Status.CHECKING, d.add(embedding(5, 40, 0.8f)))
        assertEquals(Status.ALERT, d.add(embedding(5, 40, 0.8f)))
    }

    @Test fun tooLittleSoundCannotBeLearned() {
        val d = EmbeddingDetector().apply { startLearning(); add(embedding(5)) }
        assertTrue(!d.finishLearning())
        assertEquals(Status.NO_BASELINE, d.status)
    }

    @Test fun embeddingBaselineSurvivesSaving() {
        val b = learned().learned()!!
        val m = Machine("a", soundEmbedding = b)
        val back = machinesFromJson(machinesToJson(Machines(listOf(m), "a")))!!.selected.soundEmbedding!!
        assertEquals(b.distMean, back.distMean, 1e-6f)
        assertEquals(b.mean[5], back.mean[5], 1e-6f)
    }

    @Test fun cosineDistanceBasics() {
        assertEquals(0f, cosineDistance(floatArrayOf(1f, 2f), floatArrayOf(2f, 4f)), 1e-6f)
        assertEquals(1f, cosineDistance(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)), 1e-6f)
    }

    private val imagenet = listOf("background", "tench", "electric fan", "power drill", "chain saw", "washer")

    @Test fun photoGuessAddsUpLabelsOfTheSameType() {
        val scores = floatArrayOf(0f, 0.3f, 0.1f, 0.35f, 0.25f, 0f)
        val g = guessType(imagenet, scores, { IMAGENET_TO_TYPE[it] }, TypeModel.GENERAL)!!
        assertEquals(MachineType.POWER_TOOL, g.type)
        assertEquals(0.6f, g.confidence, 1e-5f)
        assertEquals("power drill", g.label)
        assertTrue(g.confidence >= TYPE_CONFIDENT)
    }

    @Test fun aPhotoOfNoKnownMachineHasNoGuess() {
        assertNull(guessType(imagenet, floatArrayOf(0.1f, 0.9f, 0f, 0f, 0f, 0f).also { it[2] = 0f }, { IMAGENET_TO_TYPE[it] }, TypeModel.GENERAL)?.takeIf { it.confidence > 0f })
    }

    @Test fun aCustomModelsLabelsAreTypeNames() {
        val g = guessType(listOf("FAN", "water_pump", "MOTOR"), floatArrayOf(0.1f, 0.8f, 0.1f), { l -> MachineType.entries.firstOrNull { it.name.equals(l, true) } }, TypeModel.CUSTOM)!!
        assertEquals(MachineType.WATER_PUMP, g.type)
    }
}
