package com.example.mistri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundTest {
    private val fine = PhoneState(batteryPercent = 80, charging = false, batteryCelsius = 30f, thermalSevere = false)

    @Test fun onBatteryChecksNowAndThen() = assertEquals(Watch.ON_BATTERY, watchFor(Status.NORMAL, fine))

    @Test fun chargingListensAllTheTime() = assertEquals(Watch.CHARGING, watchFor(Status.NORMAL, fine.copy(charging = true)))

    @Test fun hotPhonePauses() {
        assertEquals(Watch.HOT, watchFor(Status.NORMAL, fine.copy(thermalSevere = true)))
        assertEquals(Watch.HOT, watchFor(Status.NORMAL, fine.copy(batteryCelsius = 46f, charging = true)))
    }

    @Test fun lowBatteryPausesUnlessCharging() {
        assertEquals(Watch.LOW_BATTERY, watchFor(Status.NORMAL, fine.copy(batteryPercent = 10)))
        assertEquals(Watch.CHARGING, watchFor(Status.NORMAL, fine.copy(batteryPercent = 10, charging = true)))
    }

    @Test fun unknownBatteryLevelDoesNotPause() = assertEquals(Watch.ON_BATTERY, watchFor(Status.NORMAL, fine.copy(batteryPercent = -1)))

    @Test fun nothingToWatch() {
        assertEquals(Watch.MOVED, watchFor(Status.MOVED, fine))
        assertEquals(Watch.NOT_LEARNED, watchFor(Status.NO_BASELINE, fine))
    }

    @Test fun onlyWatchingStatesListen() {
        assertEquals(setOf(Watch.ON_BATTERY, Watch.CHARGING), Watch.entries.filter { it.listens }.toSet())
    }

    @Test fun everyStateHasWords() {
        for (lang in Lang.entries) for (w in Watch.entries) assertTrue(backgroundWords(lang).state(w).isNotBlank())
    }
}
