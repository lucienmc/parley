package dev.parley.ui

import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ChannelPaletteTest {
    private fun score(q: String, label: String) = ChannelPalette.score(q, label)

    @Test
    fun wholeThenStartThenWordThenAnywhereThenInOrder() {
        val whole = score("local", "Local")!!
        val start = score("loc", "Local")!!
        val word = score("mod", "Steve_Mod")!!
        val inside = score("ca", "Local")!!
        val inOrder = score("lcl", "Local")!!
        assertTrue(whole > start)
        assertTrue(start > word)
        assertTrue(word > inside)
        assertTrue(inside > inOrder)
    }

    @Test
    fun caseAside() {
        assertTrue(score("GLOB", "Global")!! > 0)
    }

    @Test
    fun noMatch() {
        assertNull(score("xyz", "Global"))
        assertNull(score("lcoal", "Local"))
    }
}
