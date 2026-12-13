package dev.parley.skyblock

import dev.parley.ParleyConfig
import dev.parley.chat.ChatFilters
import dev.parley.chat.Replacements
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The default filters, against lines from skyblock.net's chat log. */
class ChatFiltersTest {
    // the preset's filters ship off: each turned on, as a player would
    private val filters = ChatFilters.compile(Skyblock.defaults().apply { chatFilters.forEach { it.enabled = true } })

    private fun hidden(line: String) = assertTrue(ChatFilters.matches(filters, line), line)

    private fun shown(line: String) = assertFalse(ChatFilters.matches(filters, line), line)

    @Test
    fun votes() {
        hidden("[Vote] .MelkinMan voted at vote.skyblock.net for $2000 Skybucks and 1x Voter Key! (/vote)")
        hidden("[Vote] RoyLamers_ was lucky and received an extra 500 Skybucks!")
        hidden("[Vote] Fribzy_ was super duper lucky and received a Mob Spawner! (1/500 chance)")
        shown("[VoteParty] Your vote rewards have been applied!")
    }

    @Test
    fun raffle() {
        hidden("[SBRaffle] Kasinel just bought 5 tickets!")
        hidden("[SBRaffle] 14 players bought 70 tickets this round.")
        hidden("[SBRaffle] Draw in: 7 minutes,  and 21 seconds")
        hidden("[SBRaffle] Congratulations to jajane37 for winning $70000.0 with 5 tickets!")
        hidden("[Skyblock] Enter the SB Raffle for 1 Grass Block by using /lottery buy")
        hidden("[Skyblock] Purchase 1x Raffle Ticket for 1000 Skybucks by using /raffle buy")
        // your own
        shown("[SBRaffle] You purchased 5 tickets for $5000.0.")
        shown("[SBRaffle] You have 5 tickets.")
        shown("[Skyblock] Set global preference Raffle Auto Claim to true")
    }

    @Test
    fun islandWelcome() {
        hidden("============ Welcome to .TradesFTW's Island ============")
        shown("Welcome to the Skyblock Economy spawn!")
    }

    @Test
    fun mobArena() {
        hidden("[MobArena] sb arena is starting in 5 mins! /mobarena")
        hidden("[MobArena] Cataclysm arena has begun! /mobarena")
        hidden("[MobArena] sb arena has now ended! /mobarena")
        shown("[MobArena] You are safe!")
    }

    @Test
    fun playerChatStays() {
        shown("Scaffus: can we disable the raffle messages >")
        shown("[Elite] .Stozyone: [Vote] Scaffus voted at vote.skyblock.net")
    }

    @Test
    fun skyWars() {
        hidden("[SkyWars] An arena is about to start! Fight to be the last player standing and earn Gems! (/skywars)")
        hidden("[SkyWars] Waiting for 5 players before a game can start! Join via /skywars to earn Gems!")
        hidden("[SkyWars] Waiting for 1 player before a game can start! Join via /skywars to earn Gems!")
        hidden("[SkyWars] Any other SkyWars broadcast")
        shown("Scaffus: [SkyWars] Waiting for 5 players before a game can start!")
    }

    @Test
    fun disabledAndInvalidAreSkipped() {
        val c = Skyblock.defaults()
        c.chatFilters.forEach { it.enabled = false }
        c.chatFilters += ParleyConfig.ChatFilter("Broken", true, "(unclosed")
        c.chatFilters += ParleyConfig.ChatFilter("Home", true, """^Welcome home\.$""")
        val custom = ChatFilters.compile(c)
        assertEquals(1, custom.size)
        assertTrue(ChatFilters.matches(custom, "Welcome home."))
    }

    @Test
    fun filtersShipOff() = assertTrue(Skyblock.defaults().chatFilters.none { it.enabled })

    @Test
    fun noReplacementsShipped() = assertTrue(Skyblock.defaults().replacements.isEmpty())

    @Test
    fun replacementsLeaveCommandsAlone() {
        // a player's own rule, with skyblock.net's commands
        val rules = Replacements.compile(listOf("""\b[Ll]ex\b => Lexi"""))
        assertEquals("hi Lexi", Replacements.outgoing(rules, "hi lex"))
        assertEquals("Lexi, Lexi's island", Replacements.outgoing(rules, "Lex, lex's island"))
        assertEquals("Lexi and alex lexicon", Replacements.outgoing(rules, "Lexi and alex lexicon"))
        assertEquals("/msg lex hey Lexi", Replacements.outgoing(rules, "/msg lex hey lex"))
        assertEquals("/r ty Lexi", Replacements.outgoing(rules, "/r ty lex"))
        assertEquals("/is visit lex", Replacements.outgoing(rules, "/is visit lex"))
    }
}
