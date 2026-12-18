package com.example.mistri

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosisTest {
    @Test fun requestCarriesPhotoLanguageAndMeasurements() {
        val body = JSONObject(requestBody("abc123", "", Lang.TAMIL, Readings(3.2f, 14f, 12f, 8.5f)))
        assertEquals("abc123", body.getString("image"))
        assertEquals("TAMIL", body.getString("lang"))
        assertEquals(14.0, body.getJSONObject("readings").getDouble("peakHz"), 0.01)
    }

    @Test fun requestWithoutAProblemHasNoMeasurements() {
        assertFalse(JSONObject(requestBody("abc123", "", Lang.ENGLISH, null)).has("readings"))
    }

    @Test fun requestCanBeTextOnly() {
        val body = JSONObject(requestBody(null, "  loud noise  ", Lang.ENGLISH, null))
        assertFalse(body.has("image"))
        assertEquals("loud noise", body.getString("text"))
    }

    @Test fun blankTextIsLeftOut() {
        assertFalse(JSONObject(requestBody("abc123", "   ", Lang.ENGLISH, null)).has("text"))
    }

    @Test fun readsTextOutOfAReply() {
        assertEquals("Spread the clothes.", replyText("""{"text":" Spread the clothes. "}"""))
    }

    @Test(expected = IllegalStateException::class) fun emptyReplyIsAnError() {
        replyText("{}")
    }

    @Test fun explainsLimits() {
        assertTrue(friendlyError(429).contains("limit"))
        assertTrue(friendlyError(402).contains("credits"))
    }
}
