package dev.parley.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ChannelIconTest {
    @Test
    fun keptAsAnId() {
        assertEquals("diamond_sword", ChannelIcon.clean(" Diamond Sword "))
        assertEquals("diamond", ChannelIcon.clean("minecraft:diamond"))
        assertEquals("create:cogwheel", ChannelIcon.clean("create:cogwheel"))
    }

    @Test
    fun shownAsWords() {
        assertEquals("Diamond sword", ChannelIcon.label("diamond_sword"))
        assertEquals("Cogwheel", ChannelIcon.label("create:cogwheel"))
    }

    @Test
    fun foundByPartOfTheName() {
        assertEquals(listOf("iron_sword", "diamond_sword"), ChannelIcon.search(listOf("iron_sword", "apple", "diamond_sword"), "Sword"))
        assertEquals(listOf("apple"), ChannelIcon.search(listOf("apple"), ""))
    }

    @Test
    fun paneIconsAndNoneAreKnown() {
        assertTrue(ChannelIcon.known(""))
        assertTrue(ChannelIcon.known("star"))
    }
}
