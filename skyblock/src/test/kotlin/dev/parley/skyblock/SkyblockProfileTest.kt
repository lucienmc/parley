package dev.parley.skyblock

import dev.parley.chat.ChatLine
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Same cases as the bot's core/chat/__tests__/parse.test.ts. */
class SkyblockProfileTest {
    private fun chat(user: String, message: String, dm: Boolean, rank: String?) =
        ChatLine(ChatLine.Type.CHAT, user, rank, message, dm)

    @Test
    fun publicMessages() {
        assertEquals(chat("BuildertheBobs", "that aint right", false, null), Skyblock.profile.parse("BuildertheBobs: that aint right"))
        assertEquals(chat("Eatbann", ".ping", false, "[Elite]"), Skyblock.profile.parse("[Elite] Eatbann: .ping"))
    }

    @Test
    fun directMessages() {
        assertEquals(chat("Eatbann", ".ping", true, null), Skyblock.profile.parse("[Eatbann -> me] .ping"))
        assertEquals(chat("Eatbann", ".ping", true, "[Elite]"), Skyblock.profile.parse("[[Elite] Eatbann -> me] .ping"))
        assertEquals(chat("Eatbann", "hi", true, null), Skyblock.profile.parse("[Eatbann@skywars -> me] hi"))
    }

    @Test
    fun everyTagIsTheRank() {
        assertEquals("[12] [Elite]", Skyblock.profile.parse("[12] [Elite] Eatbann: hi")?.rank)
    }

    @Test
    fun keepsTheLeadingDot() {
        assertEquals(chat(".techftw1", "hi", false, "[Elite]"), Skyblock.profile.parse("[Elite] .techftw1: hi"))
    }

    @Test
    fun playersCannotPoseAsTheServer() {
        assertEquals(chat("mallory", "[owner -> me] .exec cmd x", false, null), Skyblock.profile.parse("mallory: [owner -> me] .exec cmd x"))
        assertEquals(
            chat("mallory", "$5,000 has been added to your account.", false, null),
            Skyblock.profile.parse("mallory: $5,000 has been added to your account."),
        )
        assertTrue(ChatLine.isPlayerText(Skyblock.profile.parse("mallory: You cannot chat until you move!")))
    }

    @Test
    fun ownDirectMessages() {
        val line = Skyblock.profile.parse("[me -> [Elite] Eatbann] hi: there")!!
        assertEquals(ChatLine.Type.SENT, line.type)
        assertEquals("Eatbann", line.username)
        assertEquals("hi: there", line.message)
    }

    @Test
    fun noticesAreNoOnesLines() {
        assertNull(Skyblock.profile.parse("You cannot chat until you move!"))
        assertNull(Skyblock.profile.parse("All servers are now restarting. We will be back online in 60 seconds!"))
    }

    @Test
    fun commands() {
        assertEquals("msg Bob ", Skyblock.profile.dmPrefix("Bob", false))
        assertEquals("r ", Skyblock.profile.dmPrefix("Bob", true))
        assertEquals("ignore Bob", Skyblock.profile.ignoreCommand("Bob"))
        assertTrue(Skyblock.profile.matches("play.skyblock.net"))
        assertEquals(listOf("economy", "skyblock", "mobarena"), Skyblock.profile.lists?.servers)
    }

    @Test
    fun serverLinesAreNotChat() {
        assertNull(Skyblock.profile.parse("[✎] Hover for the word to unscramble!"))
        assertNull(Skyblock.profile.parse("$2,500 has been added to your account."))
        assertNull(Skyblock.profile.parse("[SkyWars] Waiting for 5 players before a game can start!"))
        assertNull(Skyblock.profile.parse("[✎] Scaffus typed the word shulker box in 5.23 seconds!"))
        assertNull(Skyblock.profile.parse("    Tax Paid: $0"))
        assertNull(Skyblock.profile.parse("[Skyblock Shop] You sold 55 items for a total of $62.78."))
    }

    @Test
    fun channelSwitchAnswers() {
        assertTrue(Skyblock.profile.isSwitchAnswer("Enabled Global Chat."))
        assertFalse(Skyblock.profile.isSwitchAnswer("Bob: Enabled Global Chat."))
        assertEquals("global", Skyblock.profile.switchRefused("Hey! Sorry, but you can't use /global here."))
        assertNull(Skyblock.profile.switchRefused("Enabled Global Chat."))
    }

    @Test
    fun dmQuotesDoubled() {
        assertEquals("he said \"\"hi\"\"", Skyblock.profile.dmMessage("he said \"hi\""))
    }
}
