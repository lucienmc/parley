package dev.parley.chat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FilterSuggestTest {
    private fun regexes(s: List<FilterSuggest.Suggestion>) = s.map { it.regex }

    private fun finds(regex: String, line: String) = Regex(regex).containsMatchIn(line)

    @Test
    fun raffleFromHistory() {
        val line = "[SBRaffle] Kasinel just bought 5 tickets!"
        val s = FilterSuggest.suggest(line, emptySet(), listOf("[SBRaffle] Space just bought 10 tickets!", "Scaffus: hi"))
        assertEquals(
            listOf(
                """^\[SBRaffle\] \S+ just bought [\d,.]+ tickets!$""",
                """^\[SBRaffle\] Kasinel just bought 5 tickets!$""",
                """^\[SBRaffle\] """,
                "just bought",
            ),
            regexes(s),
        )
        val like = s[0].regex
        assertTrue(finds(like, "[SBRaffle] AmberVaal just bought 1,000 tickets!"))
        assertFalse(finds(like, "[SBRaffle] You have 5 tickets."))
        for (r in regexes(s)) assertTrue(finds(r, line), r)
    }

    @Test
    fun namesFromTheTabList() {
        val line = "============ Welcome to Scaffus's Island ============"
        val like = FilterSuggest.suggest(line, setOf("Scaffus", "Bob"), emptyList())[0].regex
        assertEquals("""^============ Welcome to \S+'s Island ============$""", like)
        assertTrue(finds(like, "============ Welcome to .TradesFTW's Island ============"))
    }

    @Test
    fun bedrockDot() {
        val like = FilterSuggest.suggest(
            "[Vote] .MelkinMan voted at vote.skyblock.net for $2000 Skybucks and 1x Voter Key! (/vote)",
            setOf(".MelkinMan"),
            emptyList(),
        )[0].regex
        assertEquals(
            """^\[Vote\] \S+ voted at vote\.skyblock\.net for \$[\d,.]+ Skybucks and [\d,.]+x Voter Key! \(/vote\)$""",
            like,
        )
        assertTrue(finds(like, "[Vote] RoyLamers_ voted at vote.skyblock.net for $3000 Skybucks and 2x Voter Key! (/vote)"))
    }

    @Test
    fun changingWordsOnly() {
        val line = "[MobArena] sb arena has begun! /mobarena"
        val like = FilterSuggest.suggest(
            line,
            emptySet(),
            listOf("[MobArena] Cataclysm arena has begun! /mobarena", "[MobArena] You are safe!"),
        )[0].regex
        assertEquals("""^\[MobArena\] \S+ arena has begun! /mobarena$""", like)
    }

    @Test
    fun plainLineHasExactOnly() {
        assertEquals(listOf("""^Welcome home\.$"""), regexes(FilterSuggest.suggest("Welcome home.", emptySet(), emptyList())))
    }

    @Test
    fun names() {
        assertEquals("SBRaffle", FilterSuggest.name("[SBRaffle] Kasinel just bought 5 tickets!"))
        assertEquals("Welcome to Scaffus's Island", FilterSuggest.name("============ Welcome to Scaffus's Island ============"))
    }
}
