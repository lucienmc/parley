package dev.parley.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class MembersPanelTest {
    @Test
    fun rankBeforeTheName() {
        assertEquals("VIP", MembersPanel.rankOf("[VIP] Bob", "Bob"))
        assertEquals("Mod", MembersPanel.rankOf("Mod | bob", "Bob"))
        assertEquals("MVP+", MembersPanel.rankOf("[MVP+] .Steve_", ".Steve_"))
    }

    @Test
    fun noRank() {
        assertNull(MembersPanel.rankOf("Bob", "Bob"))
        assertNull(MembersPanel.rankOf("CoolNick", "Bob"))
    }

    @Test
    fun nickedKeepsItsRank() {
        assertEquals("Elite", MembersPanel.rankOf("[Elite] CoolNick", "Bob"))
    }

    @Test
    fun foldsByItselfWithoutRoom() {
        assertEquals(110, MembersPanel.width(110, 110, 110, false))
        assertEquals(14, MembersPanel.width(80, 80, 110, false))
        assertEquals(0, MembersPanel.width(5, 5, 110, false))
    }

    @Test
    fun unfoldedByHandTakesFromTheMessages() {
        assertEquals(110, MembersPanel.width(80, 200, 110, false))
        assertEquals(14, MembersPanel.width(80, 200, 110, true))
    }
}
