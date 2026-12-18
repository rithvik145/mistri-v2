package com.example.mistri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextsTest {
    private val notes = listOf(
        Note.NoAccelerometer, Note.VoiceNotReady, Note.NoVoice, Note.VoiceFailed(-5),
        Note.CameraFailed, Note.GalleryFailed, Note.PhotoFailed,
    )

    @Test fun everyNoteIsTranslated() {
        for (note in notes) {
            val english = noteText(Lang.ENGLISH, note)
            assertTrue(english.isNotBlank())
            for (lang in listOf(Lang.HINDI, Lang.TAMIL)) assertNotEquals("$lang $note", english, noteText(lang, note))
        }
        assertEquals("", noteText(Lang.TAMIL, Note.None))
    }

    @Test fun everyAiErrorIsTranslated() {
        for (problem in AiProblem.entries) {
            val english = aiErrorText(Lang.ENGLISH, problem, 500)
            for (lang in listOf(Lang.HINDI, Lang.TAMIL)) assertNotEquals("$lang $problem", english, aiErrorText(lang, problem, 500))
        }
    }

    @Test fun httpCodesMapToReasons() {
        assertEquals(AiProblem.DAILY_LIMIT, aiProblemFor(429))
        assertEquals(AiProblem.SERVER, aiProblemFor(500))
        assertTrue(friendlyError(500, Lang.HINDI).contains("500"))
    }

    @Test fun shareTextNamesTheMachineAndWhatWasNoticed() {
        val text = shareText(Lang.HINDI, "पंप", "  आवाज़  ", "जवाब")
        assertTrue(text.contains("मशीन: पंप"))
        assertTrue(text.contains("मैंने यह देखा: आवाज़"))
        assertTrue(text.endsWith("जवाब"))
        assertTrue(!shareText(Lang.ENGLISH, "Pump", " ", "x").contains("What I noticed"))
    }
}
