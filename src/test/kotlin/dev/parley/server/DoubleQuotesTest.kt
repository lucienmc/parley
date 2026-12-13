package dev.parley.server

import dev.parley.chat.Replacements
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DoubleQuotesTest {
    private fun doubled(text: String) = PresetProfile.doubleQuotes(text)

    @Test
    fun loneQuotesDoubled() {
        assertEquals("he said \"\"hi\"\"", doubled("he said \"hi\""))
        assertEquals("\"\"", doubled("\""))
    }

    @Test
    fun alreadyDoubledKept() {
        assertEquals("he said \"\"hi\"\"", doubled("he said \"\"hi\"\""))
        assertEquals("\"\"\"\"", doubled("\"\"\""))
        assertEquals("no quotes", doubled("no quotes"))
    }

    @Test
    fun onlyWithThePresetSaying() {
        assertEquals("\"hi\"", PresetProfile(ServerPreset()).dmMessage("\"hi\""))
        val preset = ServerPreset(commands = ServerPreset.Commands(doubleQuotes = true))
        assertEquals("\"\"hi\"\"", PresetProfile(preset).dmMessage("\"hi\""))
    }

    @Test
    fun dmCommandsCut() {
        assertEquals("/msg Bob " to "\"hi\"", Replacements.dmParts("/msg Bob \"hi\""))
        assertEquals("/r " to "ok", Replacements.dmParts("/r ok"))
        assertNull(Replacements.dmParts("/is warp \"a\""))
        assertNull(Replacements.dmParts("hello"))
    }
}
