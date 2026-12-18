package com.example.mistri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NameplateTest {
    @Test fun readsATypicalIndianPumpPlate() {
        val n = parseNameplate(
            """
            CROMPTON GREAVES  3~ INDUCTION MOTOR
            kW 0.75   HP 1.0   V 415 ± 10%
            A 1.8   Hz 50   RPM 1440
            IP 55  INS. CL. F
            """.trimIndent(),
        )
        assertEquals(1440, n.rpm)
        assertEquals(0.75f, n.kw!!, 0.001f)
        assertEquals(1.0f, n.hp!!, 0.001f)
        assertEquals("415", n.volts)
        assertEquals(1.8f, n.amps!!, 0.001f)
        assertEquals(50, n.hz)
        assertEquals(3, n.phase)
        assertEquals(24f, n.runningHz!!, 0.01f)
    }

    @Test fun readsNumbersBeforeUnitsAndCommaDecimals() {
        val n = parseNameplate("Single phase 220-240V 50Hz 2,4A 0,37kW 2800 r/min")
        assertEquals(2800, n.rpm)
        assertEquals(0.37f, n.kw!!, 0.001f)
        assertEquals("220-240", n.volts)
        assertEquals(2.4f, n.amps!!, 0.001f)
        assertEquals(1, n.phase)
    }

    @Test fun fixesOcrLetterOInsideNumbers() {
        assertEquals(1440, parseNameplate("144O RPM").rpm)
        assertEquals(50, parseNameplate("5O Hz").hz)
    }

    @Test fun minusOneMeansPerMinute() = assertEquals(1450, parseNameplate("n = 1450 min-1").rpm)

    @Test fun nothingUsefulIsEmpty() {
        val n = parseNameplate("MADE IN INDIA  SERIAL NO. ABC")
        assertTrue(n.isEmpty)
        assertNull(n.runningHz)
    }

    @Test fun implausibleSpeedIsIgnored() = assertNull(parseNameplate("RPM 12").rpm)

    @Test fun savedWithTheMachine() {
        val plate = Nameplate(rpm = 1440, kw = 0.75f, volts = "230", phase = 1)
        assertEquals(plate, nameplateFromJson(nameplateToJson(plate)))
        assertEquals("1440 rpm · 0.75 kW · 230 V · 1~", nameplateSummary(plate))
    }

    @Test fun nameplateGoesToTheAiOnlyWhenItSaysSomething() {
        val body = org.json.JSONObject(requestBody(null, "x", Lang.ENGLISH, null, Nameplate(rpm = 1440)))
        assertEquals(1440, body.getJSONObject("nameplate").getInt("rpm"))
        assertTrue(!org.json.JSONObject(requestBody(null, "x", Lang.ENGLISH, null, Nameplate())).has("nameplate"))
    }
}
