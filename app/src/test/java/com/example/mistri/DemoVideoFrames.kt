package com.example.mistri

import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Looper
import androidx.compose.runtime.MutableState
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor
import java.io.File
import java.time.Duration
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Not a test: makes the frames of a demo video. It runs the real app with a simulated accelerometer and gyroscope
 * and saves a screenshot at each step, with a caption, into $MISTRI_DEMO_DIR (skipped when that is not set).
 * tools/make_demo_video.py turns the frames into a video.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w392dp-h830dp-xhdpi")
class DemoVideoFrames {
    @get:Rule val compose = createEmptyComposeRule()

    private val out = System.getenv("MISTRI_DEMO_DIR")?.let(::File)
    private val captions = JSONArray()
    private var frame = 0
    private var timeNs = 0L
    private val rate = 200
    private val rnd = Random(1)
    private lateinit var sensors: SensorManager
    private lateinit var accelerometer: Sensor
    private lateinit var gyroscope: Sensor
    private lateinit var scenario: ActivityScenario<MainActivity>

    /** A machine running at 24 Hz (1440 rpm), and the same machine out of balance. */
    private val healthy = listOf(24f to 0.25f, 48f to 0.03f, 72f to 0.015f)
    private val unbalanced = listOf(24f to 0.75f, 48f to 0.03f, 72f to 0.015f)

    @After fun reset() = Engine.resetForTests()

    private fun shot(caption: String, seconds: Double) {
        // The simulator has no text-to-speech engine; its "voice not ready" note would not appear on a phone.
        scenario.onActivity { if (Engine.note is Note.VoiceNotReady || Engine.note is Note.NoVoice) Engine.note = Note.None }
        compose.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
        lateinit var bitmap: Bitmap
        scenario.onActivity { activity ->
            val view = activity.window.decorView
            bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
        }
        val name = "f%04d.png".format(frame++)
        File(out, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        captions.put(JSONObject().put("file", name).put("caption", caption).put("seconds", seconds))
    }

    private fun send(sensor: Sensor, values: FloatArray) {
        shadowOf(sensors).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder().setSensor(sensor).setValues(values).setTimestamp(timeNs).build(),
            sensor,
        )
    }

    /** Feeds [seconds] of vibration at 200 Hz through the sensor system, taking a frame every [every] seconds. */
    private fun feed(seconds: Double, parts: List<Pair<Float, Float>>, taps: Set<Int> = emptySet(), every: Double? = null, caption: String = "") {
        val n = (seconds * rate).toInt()
        val shotEvery = every?.let { (it * rate).toInt() }
        for (i in 0 until n) {
            val t = timeNs / 1e9
            fun axis(phase: Double) = parts.sumOf { (hz, a) -> a * sin(2 * PI * hz * t + phase) }.toFloat() + (rnd.nextFloat() - 0.5f) * 0.02f
            send(accelerometer, floatArrayOf(axis(0.0), axis(1.0), 9.81f + axis(2.0) + if (i in taps) 5f else 0f))
            timeNs += 1_000_000_000L / rate
            if (i % 10 == 9) {
                send(gyroscope, floatArrayOf(0.002f, 0.001f, 0f))
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            }
            if (shotEvery != null && i % shotEvery == shotEvery - 1) shot(caption, every)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun click(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    private fun scrollTo(text: String) = compose.onNodeWithText(text, substring = true).performScrollTo()

    @Test fun makeFrames() {
        assumeTrue("Set MISTRI_DEMO_DIR to make the demo frames", out != null)
        out!!.mkdirs()
        val context = ApplicationProvider.getApplicationContext<Context>()
        sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER)
        gyroscope = ShadowSensor.newInstance(Sensor.TYPE_GYROSCOPE)
        shadowOf(sensors).addSensor(accelerometer)
        shadowOf(sensors).addSensor(gyroscope)
        scenario = ActivityScenario.launch(MainActivity::class.java)

        // Part 1: live watching (the 2.0 core).
        shot("Mistri home screen. Put the phone on the machine and switch the machine on.", 4.0)
        click("Check my machine")
        feed(12.0, healthy, every = 4.0, caption = "Learning: for 30 seconds Mistri learns how this healthy machine normally vibrates.")
        feed(18.5, healthy)
        shot("Learned. The machine feels normal.", 3.0)
        click("Show technical details")
        scrollTo("Sensor")
        shot("Technical details: live spectrum (yellow) over the healthy one (green), peak frequency 24 Hz, sensor rate 200 Hz.", 5.0)
        compose.onNodeWithText("Mistri").performScrollTo()
        feed(10.0, unbalanced, every = 2.5, caption = "Now the machine goes out of balance: the vibration at its running speed triples...")
        shot("Problem found. Mistri beeps, speaks a warning, and names the likely cause: out of balance.", 5.0)
        scrollTo("Name this problem")
        shot("Options during an alert: show Mistri a photo, get help, or name this problem so Mistri recognises it next time.", 4.5)
        scrollTo("Sensor")
        shot("The numbers show it: strength up from 0.31 to 0.92 with the peak still at 24 Hz (the running speed), so the extra shaking is at the running speed.", 5.0)

        // Part 2: the health check (feature A).
        click("Machine health check")
        shot("New in 3.0: Machine health check. Step 1: which machine is it?", 3.5)
        scrollTo("Pick from gallery")
        shot("On a phone, a photo goes to an on-device image model that suggests the type with a confidence. Here we pick it by hand.", 5.0)
        click("Fan")
        scrollTo("Next")
        shot("Machine type: Fan.", 2.5)
        click("Next")
        feed(3.0, unbalanced, every = 0.5, caption = "Step 2: mount check. The live waveform shows the vibration; the gyroscope checks the phone is lying still.")
        feed(1.6, unbalanced, taps = setOf(40, 200))
        shot("Two taps on the machine next to the phone are felt through it: the phone is touching the machine.", 4.5)
        click("Next")
        click("10 s")
        shot("Step 3: record. Choose 10, 20 or 30 seconds. The phone's real sampling rate is shown.", 4.0)
        click("Start recording")
        feed(10.5, unbalanced, every = 1.0, caption = "Recording the vibration. Don't touch the phone or the machine.")
        shot("Result: Critical, 0 out of 100. Possible problem: imbalance, from the vibration rules.", 5.0)
        scrollTo("Vibration: now vs normal")
        shot("Chart of the vibration now (yellow) against this machine's normal (green), from 0 to 100 Hz.", 4.5)
        scrollTo("What to do")
        shot("A plain-language explanation and what to do next. In English, Hindi or Tamil.", 5.0)
        scrollTo("Screening tool")
        shot("Every result states the sampling rate and that this is a screening tool, not a certified diagnosis.", 5.0)
        scrollTo("Export PDF report")
        shot("Each check is saved, and can be exported as a PDF report to share with a mechanic.", 4.0)

        // Part 3: get help (feature B).
        click("Get help")
        shot("New in 3.0: Get help. Location permission is asked only when you press Find near me.", 4.5)
        scenario.onActivity { activity ->
            @Suppress("UNCHECKED_CAST")
            val results = MainActivity::class.java.getDeclaredField("helpResults\$delegate").apply { isAccessible = true }
                .get(activity) as MutableState<Map<PlaceKind, List<Place>?>>
            results.value = mapOf(
                PlaceKind.MECHANIC to listOf(
                    Place("Example Motor Rewinding Works", PlaceKind.MECHANIC, 13.01, 80.20, "+91 00000 00001", "Sample address", 1.2),
                    Place("Example Electricals", PlaceKind.MECHANIC, 13.02, 80.21, "+91 00000 00002", null, 2.8),
                ),
                PlaceKind.PARTS to listOf(
                    Place("Example Motor & Pump Spares", PlaceKind.PARTS, 13.03, 80.22, "+91 00000 00003", null, 3.4, matchesDefect = true),
                    Place("Example Hardware", PlaceKind.PARTS, 13.00, 80.19, null, null, 0.9),
                ),
            )
        }
        scrollTo("Example Electricals")
        shot("Nearby mechanics from OpenStreetMap: distance, Call (opens the dialler) and Directions. (Sample results: no GPS in this demo.)", 6.0)
        click("Spare parts")
        scrollTo("Example Hardware")
        shot("Spare-parts dealers, with those matching the problem first (motor, fan, pump parts for imbalance).", 5.0)
        click("Mechanics")
        compose.onAllNodes(hasText("☆ Save"))[0].performScrollTo().performClick()
        click("My list")
        shot("Saved as a favourite in My list, which works without internet. You can also add your own trusted mechanics.", 5.0)
        click("Back")
        click("Done")
        click("Health checks (1)")
        shot("Every health check is kept in the history.", 3.5)

        File(out, "captions.json").writeText(captions.toString(1))
    }
}
