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
}
