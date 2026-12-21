package dev.parley.server

import dev.parley.chat.ChatLine

/**
 * The chat shapes most servers share, tried where no preset knows the server: "[VIP] Bob: hi", "Bob » hi",
 * "[Bob -> me] hi", "From Bob: hi", "[me -> Bob] hi", "To Bob: hi". A line only counts when what stands for the
 * sender is a player we have seen, so "Balance: $12" and "Tip: use /help" stay the server's.
 */
object GenericChat {
    private const val NAME = """\.?\w{1,16}"""
    private const val RANKS = """(?<rank>(?:[\[(][^\])]{1,24}[\])]\s*)*)"""
    private const val SEP = """(?::|»|>>|›)"""
    private val OPTIONS = setOf(RegexOption.DOT_MATCHES_ALL)
    private val LOOSE = OPTIONS + RegexOption.IGNORE_CASE

    private val CHAT = Regex("""^$RANKS(?<name>$NAME)\s?$SEP\s(?<message>.*)$""", OPTIONS)
    private val DM = listOf(
        Regex("""^\[$RANKS(?<name>$NAME)\s*(?:->|→|»)\s*(?:me|you)\]\s(?<message>.*)$""", LOOSE),
        Regex("""^\[From\s+$RANKS(?<name>$NAME)\]\s(?<message>.*)$""", LOOSE),
        Regex("""^From\s+$RANKS(?<name>$NAME):\s(?<message>.*)$""", LOOSE),
        Regex("""^(?<name>$NAME) whispers:\s(?<message>.*)$""", OPTIONS),
    )
    private val SENT = listOf(
        Regex("""^\[(?:me|you)\s*(?:->|→|»)\s*$RANKS(?<name>$NAME)\]\s(?<message>.*)$""", LOOSE),
        Regex("""^\[To\s+$RANKS(?<name>$NAME)\]\s(?<message>.*)$""", LOOSE),
        Regex("""^To\s+$RANKS(?<name>$NAME):\s(?<message>.*)$""", LOOSE),
    )

    /** The line as a player's chat, a DM received or a DM sent when [known] says its sender is a player; else null. */
    fun parse(text: String, known: (String) -> Boolean): ChatLine? {
        for (r in SENT) read(r, text, known)?.let { return ChatLine(ChatLine.Type.SENT, it.name, null, it.message, false) }
        for (r in DM) read(r, text, known)?.let { return ChatLine(ChatLine.Type.CHAT, it.name, it.rank, it.message, true) }
        read(CHAT, text, known)?.let { return ChatLine(ChatLine.Type.CHAT, it.name, it.rank, it.message, false) }
        return null
    }

    private class Read(val name: String, val rank: String?, val message: String)

    private fun read(regex: Regex, text: String, known: (String) -> Boolean): Read? {
        val m = regex.matchEntire(text) ?: return null
        val groups = m.groups as MatchNamedGroupCollection
        val name = groups["name"]?.value ?: return null
        if (!known(name)) return null
        val rank = runCatching { groups["rank"]?.value }.getOrNull()?.trim()?.ifEmpty { null }
        return Read(name, rank, groups["message"]?.value ?: "")
    }
}
