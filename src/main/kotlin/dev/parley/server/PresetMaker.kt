package dev.parley.server

/**
 * A preset made from a real line: the player says which part of it is the sender's name and which is the message, and
 * the regex for the server's chat lines follows, with the ranks before the name taken as a group.
 */
object PresetMaker {
    /** What a run of "[Rank] " groups before a name is read as: the preset's `rank` group. */
    private const val RANKS = """(?<rank>(?:\[[^\]]*\] )*)"""
    private val RANK_RUN = Regex("""(?:\[[^\]]*\] )*""")
    private const val NAME = """(?<name>\.?\w+)"""

    /**
     * The regex for [line] with [name] its sender and [message] what they said, which is the line's end; null when
     * the name isn't in the line or the message isn't its end. Whatever is between name and message (": ", " » ")
     * is kept as it is, and what is before the name is a rank group when it is "[Rank] " groups, else kept as is.
     */
    fun lineRegex(line: String, name: String, message: String): String? {
        if (name.isEmpty() || !line.endsWith(message)) return null
        val at = line.indexOf(name)
        val messageAt = line.length - message.length
        if (at < 0 || at + name.length > messageAt) return null
        val before = line.substring(0, at)
        val between = line.substring(at + name.length, messageAt)
        val prefix = if (RANK_RUN.matches(before)) RANKS else escape(before)
        return "^$prefix$NAME${escape(between)}(?<message>.*)$"
    }

    /** A preset for [addresses], its chat line the one [lineRegex] makes; null when that is. */
    fun preset(name: String, addresses: List<String>, line: String, sender: String, message: String): ServerPreset? {
        val regex = lineRegex(line, sender, message) ?: return null
        return ServerPreset(name = name, addresses = addresses, chat = ServerPreset.Chat(line = regex))
    }

    /** [text] as regex that matches it literally. */
    internal fun escape(text: String): String = buildString {
        for (c in text) {
            if (c in "\\^$.|?*+()[]{}") append('\\')
            append(c)
        }
    }

    private val LEAD = Regex("""^\s*(?:->|[:»›>\-])*\s*""")

    /**
     * The sender and the message a line most likely has, to start from: the first of [names] (players we know) that
     * stands as a word, and what follows it past a separator. Null when none of them is in the line.
     */
    fun guess(line: String, names: Collection<String>): Pair<String, String>? {
        var best: Pair<Int, String>? = null
        for (name in names) {
            if (name.isEmpty()) continue
            val at = Regex("""(?<![\w.])${escape(name)}(?!\w)""", RegexOption.IGNORE_CASE).find(line)?.range?.first ?: continue
            if (best == null || at < best.first) best = at to line.substring(at, at + name.length)
        }
        val (at, name) = best ?: return null
        val rest = line.substring(at + name.length)
        val message = rest.removeRange(0, LEAD.find(rest)!!.value.length)
        return if (message.isEmpty()) null else name to message
    }
}
