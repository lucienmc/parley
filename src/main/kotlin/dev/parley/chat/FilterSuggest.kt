package dev.parley.chat

import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Regexes to hide a chat line by, from exact to broad. A line is cut into words; a word is made general when
 * it is a number, a player's name, or a word that changes between the chat's other lines like this one.
 */
object FilterSuggest {
    data class Suggestion(val label: String, val regex: String)

    private val TAG = Pattern.compile("""^\[[^\]]+\]$""")
    private val NUMBER = Pattern.compile("""\d+(?:[,.]\d+)*""")

    // a word that is a number, maybe with a unit or sign: 5, $70000.0, 10x, 43m, 1/500, (x2)
    private val NUMERIC_WORD = Pattern.compile("""^[^A-Za-z]*\d[^A-Za-z]*[A-Za-z%]{0,2}[^A-Za-z]*$""")
    private const val ANY_WORD = """\S+"""
    private const val ANY_NUMBER = """[\d,.]+"""

    /**
     * @param line    the line, formatting stripped
     * @param names   players' names, made general where they are found
     * @param history the chat's other lines, to see which words change
     */
    fun suggest(line: String, names: Collection<String?>, history: List<String>): List<Suggestion> {
        val words = line.split(" ")
        val changes = changingWords(words, history)
        val nameMatchers = nameMatchers(names)

        val general = words.mapIndexed { i, w -> generalize(w, changes[i], nameMatchers) }
        val literal = words.mapIndexed { i, w -> general[i] == escape(w) }

        // regex to its label, in the order found
        val byRegex = LinkedHashMap<String, String>()
        val exact = "^" + escape(line) + "$"
        val like = "^" + general.joinToString(" ") + "$"
        if (like != exact) byRegex.putIfAbsent(like, "Lines like this (names and numbers can change)")
        // "You have successfully repaired your: diamond boots.": what follows the colon is what changes
        val colon = line.indexOf(": ")
        if (colon > 0 && colon + 2 < line.length) {
            val head = line.substring(0, colon + 1)
            val end = line.last().takeIf { it in ".!?" }?.let { escape(it.toString()) } ?: ""
            byRegex.putIfAbsent("^" + escape(head) + " .+" + end + "$", "“$head …”, anything after the colon")
        }
        byRegex.putIfAbsent(exact, "Exactly this line")

        if (words.size > 1 && TAG.matcher(words[0]).matches()) {
            byRegex.putIfAbsent("^" + escape(words[0]) + " ", "Everything starting with " + words[0])
        }
        // the words before the first that changes
        val fixed = literal.indexOfFirst { !it }.let { if (it < 0) words.size else it }
        if (fixed > 0 && fixed < words.size) {
            val start = words.subList(0, fixed).joinToString(" ")
            if (start.isNotBlank()) byRegex.putIfAbsent("^" + escape(start) + " ", "Starting with “$start”")
        }
        // the longest run of words that never change, anywhere in the line
        var bestFrom = 0
        var bestLength = 0
        var i = 0
        while (i < words.size) {
            if (!literal[i] || words[i].isEmpty()) {
                i++
                continue
            }
            var j = i
            while (j < words.size && literal[j]) j++
            if (j - i > bestLength) {
                bestFrom = i
                bestLength = j - i
            }
            i = j
        }
        if (bestLength >= 2 && bestLength < words.size) {
            val run = words.subList(bestFrom, bestFrom + bestLength).joinToString(" ")
            byRegex.putIfAbsent(escape(run), "Containing “$run”")
        }

        return byRegex.map { (regex, label) -> Suggestion(label, regex) }
    }

    /** A short name for the filter: the line's [Tag], or its first words. */
    fun name(line: String): String {
        val first = line.split(" ", limit = 2)[0]
        if (TAG.matcher(first).matches()) return first.substring(1, first.length - 1)
        val words = line.replace(Regex("""[^\p{L}\p{N} ']+"""), " ").trim().replace(Regex(" +"), " ")
        return if (words.length > 32) words.substring(0, 32).trim() + "…" else words
    }

    /** Which words differ in the chat's lines that look like this one: as many words, the same first, most others the same. */
    internal fun changingWords(words: List<String>, history: List<String>): BooleanArray {
        val changes = BooleanArray(words.size)
        for (other in history) {
            val o = other.split(" ")
            if (o.size != words.size || words.size < 2 || o[0] != words[0]) continue
            val same = words.indices.count { o[it] == words[it] }
            if (same == words.size || same * 2 < words.size) continue
            for (i in words.indices) if (o[i] != words[i]) changes[i] = true
        }
        return changes
    }

    private fun nameMatchers(names: Collection<String?>): List<Pattern> = names
        .filterNotNull()
        .filter { it.replace(".", "").length >= 3 }
        .distinct()
        // the longest first, so that a name holding another is found whole
        .sortedByDescending { it.length }
        // a name stands alone in the word: "Scaffus's" yes, "Scaffusing" no. Bedrock players' have a dot
        .map {
            Pattern.compile(
                """(?<![\w.])\.?""" + Pattern.quote(it.removePrefix(".")) + """(?!\w)""",
                Pattern.CASE_INSENSITIVE,
            )
        }

    private fun generalize(word: String, changes: Boolean, names: List<Pattern>): String {
        if (word.isEmpty()) return ""
        if (NUMERIC_WORD.matcher(word).matches()) return replaceAll(NUMBER.matcher(word), word, ANY_NUMBER)
        for (name in names) {
            val m = name.matcher(word)
            if (m.find()) return escape(word.substring(0, m.start())) + ANY_WORD + escape(word.substring(m.end()))
        }
        return if (changes) ANY_WORD else escape(word)
    }

    /** The word with what the matcher finds replaced by a regex, the rest escaped. */
    private fun replaceAll(m: Matcher, word: String, regex: String): String {
        val out = StringBuilder()
        var at = 0
        while (m.find()) {
            out.append(escape(word.substring(at, m.start()))).append(regex)
            at = m.end()
        }
        return out.append(escape(word.substring(at))).toString()
    }

    /** Text as a regex that finds it as it is: unlike Pattern.quote, still readable. */
    fun escape(text: String): String = buildString(text.length) {
        for (c in text) {
            if (c in """\^$.|?*+()[]{}""") append('\\')
            append(c)
        }
    }
}
