package com.example.mistri

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Starts the real app on the JVM and walks through its screens. No phone needed, but no real sensors either. */
@RunWith(RobolectricTestRunner::class)
class AppSmokeTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    @After fun reset() = Engine.resetForTests()

    @Test fun homeScreenShowsTheFirstSteps() {
        app.onNodeWithText("Let's begin").assertExists()
        app.onNodeWithText("Check my machine").assertExists()
    }

    @Test fun askScreenOpensAndCloses() {
        app.onNodeWithText("Show Mistri the problem").performScrollTo().performClick()
        app.onNodeWithText("Tell Mistri").assertExists()
        app.onNodeWithText("Back").performScrollTo().performClick()
        app.onNodeWithText("Check my machine").assertExists()
    }

    @Test fun languageButtonsChangeTheWholeScreen() {
        app.onNodeWithText("हिंदी").performClick()
        app.onNodeWithText("मेरी मशीन जाँचो").assertExists()
        app.onNodeWithText("தமிழ்").performClick()
        app.onNodeWithText("என் மெஷினை check பண்ணு").assertExists()
        app.onNodeWithText("English").performClick()
    }

    @Test fun addAndSwitchMachines() {
        app.onNodeWithText("My machine").assertExists()
        app.onNodeWithText("Change ›").performClick()
        app.onNodeWithText("My machines").assertExists()
        app.onNodeWithText("Add a machine").performScrollTo().performClick()
        app.onNodeWithText("Name, for example: Water pump").performTextInput("Water pump")
        app.onNodeWithText("Save").performClick()
        // Back on the home screen, now watching the new, unlearned machine.
        app.onNodeWithText("Water pump").assertExists()
        app.onNodeWithText("Let's begin").assertExists()
        assertEquals(2, Engine.machines.list.size)
        app.onNodeWithText("Change ›").performClick()
        app.onNodeWithText("My machine").performClick()
        app.onNodeWithText("My machine").assertExists()
    }

    @Test fun limitsCardOpens() {
        app.onNodeWithText("What Mistri can't do ▼").performScrollTo().performClick()
        app.onNodeWithText("•  It cannot measure temperature.").performScrollTo().assertExists()
    }

    @Test fun markAnAlertInTheHistory() {
        app.runOnUiThread {
            Engine.addAlert(newAlert(Engine.machines.selectedId, AlertSource.VIBRATION, Readings(2f, 20f, 20f, 7f, Fault.LOOSENESS)))
        }
        app.onNodeWithText("Alert history (1)").performScrollTo().performClick()
        app.onNodeWithText("Likely cause: something is loose").assertExists()
        app.onNodeWithText("1 alerts · 0 real · 0 false alarms · 1 not marked").assertExists()
        app.onNodeWithText("False alarm").performClick()
        app.onNodeWithText("1 alerts · 0 real · 1 false alarms · 0 not marked").assertExists()
        assertEquals(Verdict.FALSE_ALARM, Engine.history.single().verdict)
    }

    @Test fun nameplateScreenShowsASavedPlate() {
        app.runOnUiThread { Engine.setNameplate(Engine.machines.selectedId, Nameplate(rpm = 1440, kw = 0.75f)) }
        app.onNodeWithText("Change ›").performClick()
        app.onNodeWithText("1440 rpm · 0.75 kW").assertExists()
        app.onNodeWithText("Nameplate").performClick()
        app.onNodeWithText("Motor nameplate").assertExists()
        app.onNodeWithText("1440 rpm (about 24 turns a second)").assertExists()
        app.onNodeWithText("Remove nameplate").performScrollTo().performClick()
        assertEquals(null, Engine.machines.selected.nameplate)
    }

    @Test fun healthCheckWalksToTheMountCheck() {
        app.onNodeWithText("Machine health check").performScrollTo().performClick()
        app.onNodeWithText("1. Which machine is it?").assertExists()
        app.onNodeWithText("Water pump").performScrollTo().performClick()
        app.onNodeWithText("Next").performScrollTo().performClick()
        assertEquals(MachineType.WATER_PUMP, Engine.machines.selected.type)
        app.onNodeWithText("2. Put the phone on the machine").assertExists()
        app.onNodeWithText("Skip this check").performScrollTo().performClick()
        app.onNodeWithText("3. Record the vibration").assertExists()
        app.onNodeWithText("Start recording").performScrollTo().assertExists()
        app.onNodeWithText("Back").performScrollTo().performClick()
        app.onNodeWithText("Check my machine").assertExists()
    }

    @Test fun savedCheckOpensWithItsResult() {
        app.runOnUiThread {
            val r = HealthResult(Health.CRITICAL, 30, Defect.IMBALANCE, 0.7f, DefectSource.RULES, 2.2f, 9f, 20f, 20f, 198f, 20f, Reference.OWN_BASELINE, 0.4f, FloatArray(256) { 1e-3f }, FloatArray(256) { 1e-4f })
            Engine.addCheck(newCheck(Engine.machines.selected, "My machine", MachineType.FAN, null, r))
        }
        app.onNodeWithText("Health checks (1)").performScrollTo().performClick()
        app.onNodeWithText("Critical · 30 / 100").performClick()
        app.onNodeWithText("Possible problem: Imbalance").assertExists()
        app.onNodeWithText("This phone sampled at 198 Hz, so it can see vibration only up to 99 Hz.").performScrollTo().assertExists()
        app.onNodeWithText("Get help").performScrollTo().performClick()
        app.onNodeWithText("For: Imbalance").assertExists()
    }

    @Test fun addAMechanicToMyList() {
        app.onNodeWithText("Get help · Mechanics / Spare parts").performScrollTo().performClick()
        app.onNodeWithText("My list").performClick()
        app.onNodeWithText("+ Add to my list").performScrollTo().performClick()
        app.onNodeWithText("Name").performTextInput("Ravi Motors")
        app.onNodeWithText("Phone").performTextInput("9840000000")
        app.onNodeWithText("Save").performScrollTo().performClick()
        app.onNodeWithText("Ravi Motors").assertExists()
        assertEquals("9840000000", Engine.contacts.single().phone)
        app.onNodeWithText("☆").performClick()
        assertEquals(true, Engine.contacts.single().favourite)
        // A favourite mechanic shows on the Mechanics tab too, without any search.
        app.onNodeWithText("Mechanics").performClick()
        app.onNodeWithText("Ravi Motors").assertExists()
    }
}
