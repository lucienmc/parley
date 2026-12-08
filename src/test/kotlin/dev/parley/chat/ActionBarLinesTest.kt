package dev.parley.chat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ActionBarLinesTest {
    @Test
    fun readableRegexes() {
        assertEquals("Welcome home.", ActionBarLines.readable("""^Welcome home\.$"""))
        assertEquals("… is now visiting your island.", ActionBarLines.readable("""^\S+ is now visiting your island\.$"""))
        assertEquals("[✎] … … the word … in # seconds!", ActionBarLines.readable("""^\[✎\] \S+ \S+ the word \S+ in [\d,.]+ seconds!$"""))
    }
}
