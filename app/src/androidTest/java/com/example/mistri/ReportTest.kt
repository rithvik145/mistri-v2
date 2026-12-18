package com.example.mistri

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File

/** Runs on a phone or emulator: Robolectric has no working PdfDocument. */
@RunWith(AndroidJUnit4::class)
class ReportTest {
    @Test fun reportIsAPdfInEveryLanguage() {
        val dir = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "reports")
        val r = HealthResult(Health.WARNING, 60, Defect.LOOSENESS, 0.6f, DefectSource.RULES, 1.4f, 5f, 20f, 20f, 200f, 20f, Reference.OWN_BASELINE, 0.39f, FloatArray(256) { 1e-3f }, FloatArray(256) { 1e-4f })
        for (lang in Lang.entries) {
            val file = writeReport(dir, lang, newCheck(Machine("m"), "Pump", MachineType.WATER_PUMP, 0.8f, r, time = lang.ordinal.toLong()))
            assertTrue(file.length() > 500)
            assertTrue(file.readBytes().copyOfRange(0, 4).decodeToString() == "%PDF")
        }
    }
}
