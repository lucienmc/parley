package dev.parley.chat

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dev.parley.Parley
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Who speaks what, from what the local model said their messages were in: which of a player's messages are worth
 * translating as they come. Someone who writes the game's language is checked again now and then only; a short line
 * or one that plainly reads as English isn't sent at all. Kept between sessions, for every account (speakers.json).
 */
object Speakers {
    /** Per player (lowercased), how many of their messages were in each language; read on first use. */
    private val heard: HashMap<String, HashMap<String, Int>> by lazy(::load)

    private var dirty = false
    private var savedAt = 0L
    private const val SAVE_MS = 30_000L

    /** A player's counts stop at this: halved past it, so someone who changes language is followed. */
    private const val MAX_COUNT = 40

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
        if (counts.values.sum() > MAX_COUNT) {
            counts.replaceAll { _, n -> n / 2 }
            counts.values.removeIf { it == 0 }
        }
        dirty = true
    }

    private fun path(): Path? = runCatching { Parley.dataRoot.resolve(FILE) }.getOrNull()

    private fun load(): HashMap<String, HashMap<String, Int>> {
        val path = path()
        if (path == null || !Files.exists(path)) return HashMap()
        return try {
            Gson().fromJson(Files.readString(path), object : TypeToken<HashMap<String, HashMap<String, Int>>>() {}.type) ?: HashMap()
        } catch (e: Exception) {
            Parley.LOG.warn("Could not read {}: {}", path, e.toString())
            HashMap()
        }
    }

    fun tick(now: Long) {
        if (dirty && now - savedAt > SAVE_MS) save()
    }

    /** Written if anything changed since. */
    fun save() {
        if (!dirty) return
        val path = path() ?: return
        dirty = false
        savedAt = System.currentTimeMillis()
        try {
            Files.createDirectories(path.parent)
            val tmp = path.resolveSibling("$FILE.tmp")
            Files.writeString(tmp, Gson().toJson(heard))
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: Exception) {
            Parley.LOG.warn("Could not save {}: {}", path, e.toString())
        }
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

    private const val FILE = "speakers.json"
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
