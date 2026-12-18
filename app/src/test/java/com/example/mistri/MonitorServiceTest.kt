package com.example.mistri

import android.app.Application
import android.content.Intent
import android.os.BatteryManager
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.math.PI
import kotlin.math.sin

/** Runs the background service on the JVM. Real battery, heat and sleep behaviour still needs a phone. */
@RunWith(RobolectricTestRunner::class)
class MonitorServiceTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun battery(percent: Int, plugged: Boolean, tenthsC: Int) {
        @Suppress("DEPRECATION")
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            putExtra(BatteryManager.EXTRA_LEVEL, percent)
            putExtra(BatteryManager.EXTRA_SCALE, 100)
            putExtra(BatteryManager.EXTRA_PLUGGED, if (plugged) BatteryManager.BATTERY_PLUGGED_AC else 0)
            putExtra(BatteryManager.EXTRA_TEMPERATURE, tenthsC)
        })
    }

    @Before fun learnAMachine() {
        Engine.init(app)
        val a = FloatArray(512) { i -> sin(2 * PI * 15 * i / 400).toFloat() + (i % 7) * 0.01f }
        val d = Detector().apply { startLearning(); repeat(8) { add(analyze(a, a, a, 400f)) }; finishLearning() }
        Engine.addMachine("Pump")
        // Give the new machine a baseline as if it had been learned.
        val machines = Engine.machines
        Engine.resetForTests()
        val file = java.io.File(app.filesDir, "machines.json")
        MachineStore(file).save(machines.update(machines.selectedId) { it.copy(learned = d.learned()) })
        Engine.init(app)
        Engine.setBackground(true)
    }

    @After fun reset() = Engine.resetForTests()

    @Test fun onBatteryItListensAndShowsANotification() {
        battery(80, plugged = false, tenthsC = 300)
        val service = Robolectric.buildService(MonitorService::class.java).create().startCommand(0, 1).get()
        assertNotNull(shadowOf(service).lastForegroundNotification)
        assertEquals(Watch.ON_BATTERY, Engine.watch)
        assertTrue(Engine.isListening)
    }

    @Test fun aHotPhoneStopsListening() {
        battery(80, plugged = true, tenthsC = 470)
        Robolectric.buildService(MonitorService::class.java).create().startCommand(0, 1)
        assertEquals(Watch.HOT, Engine.watch)
        assertFalse(Engine.isListening)
    }

    @Test fun lowBatteryStopsListening() {
        battery(9, plugged = false, tenthsC = 300)
        Robolectric.buildService(MonitorService::class.java).create().startCommand(0, 1)
        assertEquals(Watch.LOW_BATTERY, Engine.watch)
        assertFalse(Engine.isListening)
    }

    @Test fun openScreenTakesOver() {
        battery(80, plugged = false, tenthsC = 300)
        Robolectric.buildService(MonitorService::class.java).create().startCommand(0, 1)
        Engine.uiVisible = true
        Engine.stopListening()
        MonitorService.poke()
        assertFalse("the service must not listen on its own while the screen is open", Engine.isListening)
    }

    @Test fun turnedOffMeansItStops() {
        Engine.setBackground(false)
        val controller = Robolectric.buildService(MonitorService::class.java).create().startCommand(0, 1)
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
    }
}
