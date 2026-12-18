package com.example.mistri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HistoryTest {
    private val readings = Readings(2f, 20f, 20f, 7f, Fault.IMBALANCE)

    @Test fun savesAndLoadsAlerts() {
        val a = newAlert("m1", AlertSource.VIBRATION, readings, time = 1_000L).copy(verdict = Verdict.REAL)
        val b = newAlert("m1", AlertSource.SOUND, readings.copy(fault = null), time = 2_000L)
        val file = File.createTempFile("history", ".json").apply { deleteOnExit() }
        HistoryStore(file).save(listOf(a, b))
        assertEquals(listOf(a, b), HistoryStore(file).load())
    }

    @Test fun keepsOnlyTheNewest500() {
        val many = (1..520).map { newAlert("m", AlertSource.VIBRATION, readings, time = it.toLong()) }
        val file = File.createTempFile("history", ".json").apply { deleteOnExit() }
        HistoryStore(file).save(many)
        val back = HistoryStore(file).load()
        assertEquals(500, back.size)
        assertEquals(21L, back.first().time)
    }

    @Test fun countsRealAndFalseAlarms() {
        val r = newAlert("m", AlertSource.VIBRATION, readings)
        val t = tally(listOf(r.copy(verdict = Verdict.REAL), r.copy(verdict = Verdict.FALSE_ALARM), r.copy(verdict = Verdict.FALSE_ALARM), r))
        assertEquals(Tally(4, 1, 2, 1), t)
    }

    @Test fun sharedTextListsEveryAlert() {
        val r = newAlert("m", AlertSource.VIBRATION, readings, time = 0L).copy(verdict = Verdict.FALSE_ALARM)
        val text = historyText(Lang.ENGLISH, "Pump", listOf(r))
        assertTrue(text, text.contains("Pump"))
        assertTrue(text, text.contains("1 alerts · 0 real · 1 false alarms · 0 not marked"))
        assertTrue(text, text.contains("Likely cause: out of balance — False alarm"))
    }

    @Test fun missingFileIsEmpty() {
        assertEquals(emptyList<AlertRecord>(), HistoryStore(File("/nonexistent/h.json")).load())
    }
}
