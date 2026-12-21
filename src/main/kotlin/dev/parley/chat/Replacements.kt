package dev.parley.chat

import dev.parley.Parley
import dev.parley.ParleyConfig
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * Corrections to what you send, by the config's "regex => replacement" lines: in chat, and in the message
 * of a DM command. Other commands are sent as typed. The replacement may use $1 for a group. A DM command typed
 * (/msg, /r...) also gets what the server needs ([dev.parley.api.ServerProfile.dmMessage]), as a DM tab's do.
 */
object Replacements {
    const val ARROW = " => "

    data class Rule(val pattern: Pattern, val replacement: String)

    private var rules: List<Rule> = emptyList()

    // the message is all that follows the player's name, or the command itself for a reply
    private val DM_COMMAND = Pattern.compile(
        """^(/(?:msg|tell|w|whisper|m|pm|t|message) \S+ )(.+)$""",
        Pattern.CASE_INSENSITIVE or Pattern.DOTALL,
    )
    private val REPLY_COMMAND = Pattern.compile("""^(/(?:r|reply) )(.+)$""", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)

    fun reload(config: ParleyConfig) {
        rules = compile(config.replacements)
    }

    fun compile(lines: List<String?>): List<Rule> = lines.mapNotNull { line ->
        val at = line?.indexOf(ARROW) ?: -1
        if (at <= 0) {
            if (!line.isNullOrBlank()) Parley.LOG.warn("Replacement {} has no \"{}\", skipped", line, ARROW.trim())
            return@mapNotNull null
        }
        try {
            Rule(Pattern.compile(line!!.substring(0, at)), line.substring(at + ARROW.length))
        } catch (e: PatternSyntaxException) {
            Parley.LOG.warn("Replacement {} is not a valid regex, skipped: {}", line, e.description)
            null
        }
    }

    /** What is sent for what was typed. */
    @JvmStatic
    fun outgoing(typed: String): String {
        val corrected = outgoing(rules, typed)
        val (command, message) = dmParts(corrected) ?: return corrected
        return command + Parley.profile().dmMessage(message)
    }

    /** A typed DM command cut into its command (with the name and the space) and its message; null for anything else. */
    internal fun dmParts(typed: String): Pair<String, String>? {
        if (!typed.startsWith("/")) return null
        for (command in listOf(DM_COMMAND, REPLY_COMMAND)) {
            val m = command.matcher(typed)
            if (m.matches()) return m.group(1) to m.group(2)
        }
        return null
    }

    fun outgoing(rules: List<Rule>, typed: String): String {
        if (rules.isEmpty()) return typed
        if (!typed.startsWith("/")) return apply(rules, typed)
        val (command, message) = dmParts(typed) ?: return typed
        return command + apply(rules, message)
    }

    internal fun apply(rules: List<Rule>, text: String): String = rules.fold(text) { acc, rule ->
        try {
            rule.pattern.matcher(acc).replaceAll(rule.replacement)
        } catch (e: RuntimeException) {
            // a replacement naming a group its regex lacks
            Parley.LOG.warn("Replacement {} failed: {}", rule.pattern, e.message)
            acc
        }
    }

    /** For the settings screen: why a line is refused, if it is. */
    fun invalid(line: String): String? {
        val at = line.indexOf(ARROW)
        if (at <= 0) return "Write it as: regex${ARROW}replacement"
        return ChatFilters.invalid(line.substring(0, at))
    }
}
