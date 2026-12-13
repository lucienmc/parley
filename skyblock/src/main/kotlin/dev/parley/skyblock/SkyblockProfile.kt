package dev.parley.skyblock

import dev.parley.ServerProfile
import dev.parley.chat.ChatLine
import dev.parley.chat.Players

/** skyblock.net's chat: "[Rank] Bob: hi", "[Bob -> me] hi", "[me -> Bob] hi", and two notices. Port of the bot's parse.ts. */
object SkyblockProfile : ServerProfile {
    const val RESTART_MESSAGE = "All servers are now restarting. We will be back online in 60 seconds!"
    const val MOVE_REQUIRED_MESSAGE = "You cannot chat until you move!"

    // The leading dot is part of the name: ".bob" and "bob" are different players
    private const val NAME = """((?:\[[^\]]*\] )*)(\.?\w+)"""
    private val PUBLIC = Regex("^$NAME: (.*)$", RegexOption.DOT_MATCHES_ALL)

    // the sender of a DM from another server is followed by it: "bob@skywars"
    private val DM = Regex("""^\[$NAME(?:@[\w-]+)? -> me\] (.*)$""", RegexOption.DOT_MATCHES_ALL)
    private val SENT = Regex("""^\[me -> $NAME(?:@[\w-]+)?\] (.*)$""", RegexOption.DOT_MATCHES_ALL)

    override fun matches(address: String): Boolean = "skyblock.net" in address

    override fun parse(text: String): ChatLine? {
        // system notices must match the whole line, so players can't fake them
        if (text == RESTART_MESSAGE) return ChatLine(ChatLine.Type.RESTART, null, null, null, false)
        if (text == MOVE_REQUIRED_MESSAGE) return ChatLine(ChatLine.Type.MOVE_REQUIRED, null, null, null, false)

        // first, as its text could pass for a public message
        SENT.matchEntire(text)?.let { return ChatLine(ChatLine.Type.SENT, it.groupValues[2], null, it.groupValues[3], false) }

        val dm = DM.matchEntire(text)
        val m = dm ?: PUBLIC.matchEntire(text) ?: return null
        val rank = m.groupValues[1].trim()
        return ChatLine(ChatLine.Type.CHAT, m.groupValues[2], rank.ifEmpty { null }, m.groupValues[3], dm != null)
    }

    /** /r while they are who the server replies to: it answers it faster. */
    override fun dmPrefix(name: String, reply: Boolean): String = if (reply) "r " else "msg $name "

    override fun subServer(): String? = SkyblockNet.subServer()

    /**
     * A figure ("Average: $26,529/hr", "Balance: $11,772,570.31") from no one ever in the player list: chat is
     * network wide, so many players who talk were never in this server's list, but they don't write only a figure.
     */
    override fun isServerLine(line: ChatLine): Boolean {
        if (line.message?.startsWith("$") != true) return false
        val name = line.username ?: return false
        return !Players.everSeen(name)
    }

    override fun ignoreCommand(name: String): String = "ignore $name"

    /** skyblock.net's words, kept as they are by a translation. */
    override fun glossary(): List<String> = listOf(
        "is = island (your skyblock island); /is, /visit name: commands",
        "ah = auction house",
        "afk, afk chamber = a mob spawner room players pay to idle in",
        "tp, tpa = teleport (request)",
        "ma, mob arena = the mob arena minigame; gems = its currency",
        "skybucks, \$ = the server's money; k = thousand, m = million",
        "croppers = crop hoppers",
        "cata, cataclysm = a mob arena difficulty",
        "gg, ty, np, ngl, idk, lmao, lol = chat slang, unchanged",
    )
}
