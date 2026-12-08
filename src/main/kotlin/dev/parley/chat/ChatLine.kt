package dev.parley.chat

import dev.parley.Parley

/** A chat line read by the server's profile: a player's chat, a DM received or sent, or one of the server's notices. */
data class ChatLine(
    val type: Type,
    val username: String?,
    val rank: String?,
    val message: String?,
    val dm: Boolean,
) {
    /** [CHAT] a player's (a DM if [dm]), [SENT] a DM you sent; the others, notices a server's profile knows. */
    enum class Type { CHAT, SENT, RESTART, MOVE_REQUIRED }

    companion object {
        /** Null for anything that is neither player chat nor a known notice: the server's own lines. */
        @JvmStatic
        fun parse(line: String): ChatLine? = Parley.parse(line)

        /** Whether a line was written by a player, so handlers of server lines must ignore it. */
        fun isPlayerText(line: ChatLine?): Boolean = line != null && (line.type == Type.CHAT || line.type == Type.SENT)
    }
}
