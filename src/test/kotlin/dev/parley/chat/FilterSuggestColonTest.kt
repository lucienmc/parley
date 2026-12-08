package dev.parley.chat

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FilterSuggestColonTest {
    @Test
    fun anythingAfterTheColon() {
        val regexes = FilterSuggest.suggest("You have successfully repaired your: diamond boots.", emptyList(), emptyList()).map { it.regex }
        val colon = """^You have successfully repaired your: .+\.$"""
        assertTrue(colon in regexes, regexes.toString())
        assertTrue(Regex(colon).containsMatchIn("You have successfully repaired your: netherite pickaxe."))
    }
}
