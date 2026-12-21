package dev.parley.server

import dev.parley.api.ServerProfile
import dev.parley.chat.ChatLine
import dev.parley.chat.PacketSenders
import dev.parley.chat.Players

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
