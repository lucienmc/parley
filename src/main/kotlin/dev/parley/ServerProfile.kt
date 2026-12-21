package dev.parley

import dev.parley.chat.ChatLine
import dev.parley.chat.PacketSenders
import dev.parley.chat.Players
import dev.parley.server.GenericChat

/**
 * What Parley needs to know about a server's chat: how a player's line, a DM received and a DM sent look, and how a
 * DM is sent. Another mod registers one for its server with [Parley.register]; anywhere else, [VanillaProfile].
 */
interface ServerProfile {
    /** Whether it is this server's, by the address connected to ("play.example.net"), lowercased. */
    fun matches(address: String): Boolean

    /** The line, formatting stripped, as player chat, a DM or a notice; null for the server's own lines. */
    fun parse(text: String): ChatLine?

    /** What a DM to [name] is sent behind, without the "/": [reply] when they are who the server replies to. */
    fun dmPrefix(name: String, reply: Boolean): String = "msg $name "

    /** A DM's message as it must be sent for the server to show [text] as typed. */
    fun dmMessage(text: String): String = text

    /** Which of the network's servers we are on ("economy", "skywars"), for channels there on some only. */
    fun subServer(): String? = null

    /** A player's chat-like line that is the server's ("Balance: $12"), by more than the senders marked by hand. */
    fun isServerLine(line: ChatLine): Boolean = false

    /** The command that ignores a player on this server, without the "/"; null where there is none. */
    fun ignoreCommand(name: String): String? = null

    /** Its chat's words a translation keeps as they are, with what they mean: "is = island", "tp = teleport". */
    fun glossary(): List<String> = emptyList()

    /** The longest command the server takes. */
    val maxCommand: Int get() = 256

    /** Whether a line, formatting stripped, is the server's answer to a channel switch. */
    fun isSwitchAnswer(text: String): Boolean = false

    /** The command a line, formatting stripped, says can't be used here, if it is a channel switch's refusal. */
    fun switchRefused(text: String): String? = null
}

/**
 * Vanilla's chat: "<Bob> hi", "Bob whispers to you: hi", "You whisper to Bob: hi"; then the sender the packet named
 * ([PacketSenders]), then the shapes most servers share ([GenericChat]) for a player we have seen.
 */
object VanillaProfile : ServerProfile {
    private val PUBLIC = Regex("""^<(\.?\w+)> (.*)$""", RegexOption.DOT_MATCHES_ALL)
    private val DM = Regex("""^(\.?\w+) whispers to you: (.*)$""", RegexOption.DOT_MATCHES_ALL)
    private val SENT = Regex("""^You whisper to (\.?\w+): (.*)$""", RegexOption.DOT_MATCHES_ALL)

    override fun matches(address: String): Boolean = true

    override fun parse(text: String): ChatLine? {
        SENT.matchEntire(text)?.let { return ChatLine(ChatLine.Type.SENT, it.groupValues[1], null, it.groupValues[2], false) }
        DM.matchEntire(text)?.let { return ChatLine(ChatLine.Type.CHAT, it.groupValues[1], null, it.groupValues[2], true) }
        PUBLIC.matchEntire(text)?.let { return ChatLine(ChatLine.Type.CHAT, it.groupValues[1], null, it.groupValues[2], false) }
        return PacketSenders.read(text) ?: GenericChat.parse(text, Players::everSeen)
    }
}
