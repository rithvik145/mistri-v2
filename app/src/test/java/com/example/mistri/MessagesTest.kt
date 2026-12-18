package com.example.mistri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagesTest {
    @Test fun strongerVibrationSaysShaking() {
        assertEquals(Event.SHAKING, eventFor(Status.CHECKING, Status.ALERT, 2.5f))
    }

    @Test fun sameStrengthSaysDifferent() {
        assertEquals(Event.DIFFERENT, eventFor(Status.CHECKING, Status.ALERT, 1.05f))
    }

    @Test fun doesNotRepeatWhileAlertContinues() {
        assertNull(eventFor(Status.ALERT, Status.ALERT, 2.5f))
    }

    @Test fun announcesRecovery() {
        assertEquals(Event.RECOVERED, eventFor(Status.ALERT, Status.NORMAL, 1f))
    }

    @Test fun staysQuietForBriefBumps() {
        assertNull(eventFor(Status.NORMAL, Status.CHECKING, 3f))
        assertNull(eventFor(Status.CHECKING, Status.NORMAL, 1f))
    }

    @Test fun everyLanguageHasEveryMessage() {
        for (lang in Lang.entries) for (event in Event.entries) {
            assertTrue("$lang $event", spoken(lang, event).isNotBlank())
        }
    }
}
