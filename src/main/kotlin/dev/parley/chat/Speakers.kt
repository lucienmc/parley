package dev.parley.chat

/**
 * Who speaks what, from what the local model said their messages were in: which of a player's messages are worth
 * translating as they come. Someone who writes the game's language is checked again now and then only; a short line
 * or one that plainly reads as English isn't sent at all. For this session.
 */
object Speakers {
    /** Per player (lowercased), how many of their messages were in each language. */
    private val heard = HashMap<String, HashMap<String, Int>>()

    /** Per player, their messages let through untranslated since the last one checked. */
    private val skipped = HashMap<String, Int>()

    /** How many messages before a player's language is taken as known, and how many in it. */
    private const val KNOWN_AFTER = 3
    private const val KNOWN_SHARE = 0.75

    /** A player known to write the game's language: one message in this many is checked still. */
    private const val CHECK_EVERY = 8

    fun heard(name: String, lang: String) {
        val counts = heard.getOrPut(name.lowercase()) { HashMap() }
        counts.merge(lang.lowercase(), 1, Int::plus)
    }

    /** Their language, once enough of their messages agree; null before. */
    fun language(name: String): String? {
        val counts = heard[name.lowercase()] ?: return null
        val total = counts.values.sum()
        if (total < KNOWN_AFTER) return null
        val (lang, n) = counts.maxBy { it.value }
        return lang.takeIf { n >= total * KNOWN_SHARE }
    }

    /** Whether [name]'s message [text] goes to the model, the game being in [target]. */
    fun wants(name: String, text: String, target: String): Boolean {
        if (text.count(Char::isLetter) < MIN_LETTERS) return false
        val words = WORD.findAll(text.lowercase()).map { it.value }.toList()
        val ascii = text.all { it.code < 128 }
        // "gg", "ty", "lol": nothing to translate
        if (ascii && words.size <= 2) return false
        if (target == "en" && ascii && reads(words)) {
            heard(name, "en")
            return false
        }
        if (language(name) == target) {
            val n = skipped.merge(name.lowercase(), 1, Int::plus)!!
            if (n % CHECK_EVERY != 0) return false
        }
        return true
    }

    /** Whether it plainly reads as English: a third of its words among the commonest. */
    internal fun reads(words: List<String>): Boolean = words.size >= 3 && words.count { it in COMMON } * 3 >= words.size

    private const val MIN_LETTERS = 4
    private val WORD = Regex("""[\p{L}']+""")

    private val COMMON = setOf(
        "the", "a", "an", "and", "or", "but", "is", "are", "was", "were", "be", "been", "it", "its", "it's", "i", "i'm", "you",
        "your", "you're", "he", "she", "we", "they", "them", "my", "me", "to", "of", "in", "on", "at", "for", "with", "from",
        "this", "that", "what", "who", "how", "why", "when", "where", "do", "does", "did", "don't", "can", "can't", "have",
        "has", "had", "not", "no", "yes", "yeah", "just", "so", "if", "then", "there", "here", "all", "some", "any", "get",
        "got", "go", "going", "want", "need", "know", "think", "like", "will", "would", "should", "could", "about", "up",
        "out", "now", "too", "lol", "anyone", "someone", "buy", "buying", "sell", "selling", "u", "im", "dont", "thanks",
    )
}
