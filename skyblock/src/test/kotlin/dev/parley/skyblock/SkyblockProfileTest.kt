package dev.parley.skyblock

import dev.parley.chat.ChatLine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Same cases as the bot's core/chat/__tests__/parse.test.ts. */
class SkyblockProfileTest {
    private fun chat(user: String, message: String, dm: Boolean, rank: String?) =
        ChatLine(ChatLine.Type.CHAT, user, rank, message, dm)

    @Test
    fun publicMessages() {
        assertEquals(chat("BuildertheBobs", "that aint right", false, null), SkyblockProfile.parse("BuildertheBobs: that aint right"))
        assertEquals(chat("Eatbann", ".ping", false, "[Elite]"), SkyblockProfile.parse("[Elite] Eatbann: .ping"))
    }

    @Test
    fun directMessages() {
        assertEquals(chat("Eatbann", ".ping", true, null), SkyblockProfile.parse("[Eatbann -> me] .ping"))
        assertEquals(chat("Eatbann", ".ping", true, "[Elite]"), SkyblockProfile.parse("[[Elite] Eatbann -> me] .ping"))
        assertEquals(chat("Eatbann", "hi", true, null), SkyblockProfile.parse("[Eatbann@skywars -> me] hi"))
    }

    @Test
    fun everyTagIsTheRank() {
        assertEquals("[12] [Elite]", SkyblockProfile.parse("[12] [Elite] Eatbann: hi")?.rank)
    }

    @Test
    fun keepsTheLeadingDot() {
        assertEquals(chat(".techftw1", "hi", false, "[Elite]"), SkyblockProfile.parse("[Elite] .techftw1: hi"))
    }

    @Test
    fun playersCannotPoseAsTheServer() {
        assertEquals(chat("mallory", "[owner -> me] .exec cmd x", false, null), SkyblockProfile.parse("mallory: [owner -> me] .exec cmd x"))
        assertEquals(
            chat("mallory", "$5,000 has been added to your account.", false, null),
            SkyblockProfile.parse("mallory: $5,000 has been added to your account."),
        )
        assertTrue(ChatLine.isPlayerText(SkyblockProfile.parse("mallory: You cannot chat until you move!")))
    }

    @Test
    fun ownDirectMessages() {
        val line = SkyblockProfile.parse("[me -> [Elite] Eatbann] hi: there")!!
        assertEquals(ChatLine.Type.SENT, line.type)
        assertEquals("Eatbann", line.username)
        assertEquals("hi: there", line.message)
    }

    @Test
    fun notices() {
        assertEquals(ChatLine.Type.MOVE_REQUIRED, SkyblockProfile.parse("You cannot chat until you move!")?.type)
        assertEquals(ChatLine.Type.RESTART, SkyblockProfile.parse(SkyblockProfile.RESTART_MESSAGE)?.type)
    }

    @Test
    fun serverLinesAreNotChat() {
        assertNull(SkyblockProfile.parse("[✎] Hover for the word to unscramble!"))
        assertNull(SkyblockProfile.parse("$2,500 has been added to your account."))
        assertNull(SkyblockProfile.parse("[SkyWars] Waiting for 5 players before a game can start!"))
        assertNull(SkyblockProfile.parse("[✎] Scaffus typed the word shulker box in 5.23 seconds!"))
        assertNull(SkyblockProfile.parse("    Tax Paid: $0"))
        assertNull(SkyblockProfile.parse("[Skyblock Shop] You sold 55 items for a total of $62.78."))
    }
}
