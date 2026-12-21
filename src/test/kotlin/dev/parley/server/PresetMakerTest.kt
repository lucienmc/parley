package dev.parley.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PresetMakerTest {
    private fun profile(line: String, name: String, message: String): PresetProfile {
        val preset = PresetMaker.preset("test", listOf("example.net"), line, name, message)!!
        return PresetProfile(ServerPreset.read(ServerPreset.write(preset)))
    }

    @Test
    fun plainColon() {
        val p = profile("Bob: hello", "Bob", "hello")
        assertEquals("Alice", p.parse("Alice: hi there")!!.username)
        assertEquals("hi there", p.parse("Alice: hi there")!!.message)
    }

    @Test
    fun ranksBecomeAGroup() {
        val p = profile("[VIP] [Mod] Bob » gg", "Bob", "gg")
        val l = p.parse("[Owner] Carol » welcome")!!
        assertEquals("Carol", l.username)
        assertEquals("[Owner]", l.rank)
        assertEquals("welcome", l.message)
        assertNull(p.parse("Carol: welcome"))
    }

    @Test
    fun noRankStillTakesOne() {
        val p = profile("Bob » hi", "Bob", "hi")
        assertEquals("[VIP]", p.parse("[VIP] Dave » yo")!!.rank)
        assertNull(p.parse("[VIP] Dave: yo"))
    }

    @Test
    fun otherPrefixIsKeptLiterally() {
        val p = profile("(G) Bob: hi", "Bob", "hi")
        assertEquals("Eve", p.parse("(G) Eve: hello")!!.username)
        assertNull(p.parse("Eve: hello"))
    }

    @Test
    fun messageHasToEndTheLine() {
        assertNull(PresetMaker.lineRegex("Bob: hello", "Bob", "hell"))
        assertNull(PresetMaker.lineRegex("Bob: hello", "Alice", "hello"))
    }

    @Test
    fun guessesTheSenderAfterRanks() {
        assertEquals("Bob" to "gg", PresetMaker.guess("[VIP] Bob » gg", listOf("Alice", "Bob")))
        assertEquals("Bob" to "hi: there", PresetMaker.guess("Bob: hi: there", listOf("Bob")))
    }

    @Test
    fun guessNeedsAKnownNameAsAWord() {
        assertNull(PresetMaker.guess("Bobby: hi", listOf("Bob")))
        assertNull(PresetMaker.guess("Nobody: hi", listOf("Bob")))
    }
}
