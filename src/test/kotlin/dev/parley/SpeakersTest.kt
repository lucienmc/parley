package dev.parley

import dev.parley.chat.Speakers
import dev.parley.chat.Translate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SpeakersTest {
    @Test
    fun plainEnglishAndSlangStayHome() {
        assertFalse(Speakers.wants("a1", "gg ty", "en"))
        assertFalse(Speakers.wants("a1", "anyone selling spawners at a good price", "en"))
        assertTrue(Speakers.wants("b1", "dus kelp onderop zorgt voor dat alles full block word", "en"))
        assertTrue(Speakers.wants("b1", "quelqu'un vend des spawners ?", "en"))
    }

    @Test
    fun aKnownEnglishSpeakerIsCheckedNowAndThen() {
        repeat(3) { Speakers.heard("c1", "en") }
        assertEquals("en", Speakers.language("c1"))
        val sent = (1..16).count { Speakers.wants("c1", "skygrid farm ruined everything here", "en") }
        assertEquals(2, sent)
    }

    @Test
    fun aMixedSpeakerHasNoLanguageYet() {
        Speakers.heard("d1", "en")
        Speakers.heard("d1", "nl")
        Speakers.heard("d1", "en")
        Speakers.heard("d1", "nl")
        assertNull(Speakers.language("d1"))
    }

    @Test
    fun readsTheModelsAnswer() {
        val r = Translate.Prompt.parse("salut", """{"lang":"FR","text":"hi"}""")
        assertEquals("fr", r.from)
        assertEquals("hi", r.text)
        assertEquals("empty answer", Translate.Prompt.parse("x", """{"lang":"fr"}""").error)
    }
}
