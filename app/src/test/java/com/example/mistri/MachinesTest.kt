package com.example.mistri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

class MachinesTest {
    private fun learnedDetector(): Detector {
        val d = Detector()
        d.startLearning()
        repeat(10) {
            val a = FloatArray(512) { i -> sin(2 * PI * 15 * i / 400).toFloat() + (i % 7) * 0.01f }
            d.add(analyze(a, a, a, 400f))
        }
        d.finishLearning()
        return d
    }

    @Test fun firstTimeHasOneUnnamedMachine() {
        val m = Machines.firstTime()
        assertEquals(1, m.list.size)
        assertEquals("", m.selected.name)
        assertNull(m.selected.learned)
    }

    @Test fun addingSelectsTheNewMachine() {
        val m = Machines.firstTime().add("  Water pump ")
        assertEquals(2, m.list.size)
        assertEquals("Water pump", m.selected.name)
    }

    @Test fun theLastMachineCannotBeDeleted() {
        val m = Machines.firstTime()
        assertEquals(m, m.delete(m.selectedId))
    }

    @Test fun deletingTheWatchedMachineWatchesAnother() {
        val m = Machines.firstTime().add("Fan")
        val after = m.delete(m.selectedId)
        assertEquals(1, after.list.size)
        assertEquals(after.list.first().id, after.selectedId)
    }

    @Test fun savedBaselineComesBackAndStillWorks() {
        val learned = learnedDetector().learned()!!
        val m = Machines.firstTime().let { it.update(it.selectedId) { x -> x.copy(name = "Pump", learned = learned) } }
        val file = File.createTempFile("machines", ".json").apply { deleteOnExit() }
        MachineStore(file).save(m)
        val back = MachineStore(file).load()
        assertEquals("Pump", back.selected.name)
        val restored = back.selected.learned
        assertNotNull(restored)
        assertEquals(learned.rms, restored!!.rms, 1e-6f)
        assertEquals(learned.baseline.spectrum.size, restored.baseline.spectrum.size)

        val d = Detector()
        d.restore(restored)
        assertEquals(Status.NORMAL, d.status)
        val a = FloatArray(512) { i -> 4 * sin(2 * PI * 15 * i / 400).toFloat() }
        repeat(3) { d.add(analyze(a, a, a, 400f)) }
        assertEquals(Status.ALERT, d.status)
    }

    @Test fun brokenFileStartsFresh() {
        val file = File.createTempFile("machines", ".json").apply { writeText("not json"); deleteOnExit() }
        assertEquals(1, MachineStore(file).load().list.size)
    }
}
