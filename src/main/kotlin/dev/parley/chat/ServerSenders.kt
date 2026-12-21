package dev.parley.chat

import dev.parley.Parley

/**
 * Server lines that look like a player's chat: as the server's profile tells ([dev.parley.api.ServerProfile.isServerLine]),
 * or ("[Info] Tip: use /help") marked so by hand
 * (right-click a message › Mark as server message): by what stands for their sender, rank and name, "[Info] Tip",
 * kept in the config. The server's lines are in # Server, with no face, and never an ad.
 */
object ServerSenders {
    /** What stands for the line's sender: its rank and name. */
    fun key(line: ChatLine): String = listOfNotNull(line.rank?.trim()?.ifEmpty { null }, line.username).joinToString(" ")

    /** Marked from the menu, so it can be unmarked there. */
    fun markedByHand(line: ChatLine): Boolean {
        val key = key(line)
        return Parley.config.serverSenders.any { it.equals(key, ignoreCase = true) }
    }

    fun marked(line: ChatLine?): Boolean {
        if (line == null || line.type != ChatLine.Type.CHAT || line.dm) return false
        if (markedByHand(line)) return true
        return Parley.profile().isServerLine(line)
    }

    /** A player's chat: not a DM, not the server's own line, not a sender marked as the server. */
    fun isPlayer(line: ChatLine?): Boolean = line != null && line.type == ChatLine.Type.CHAT && !line.dm && !marked(line)

    fun mark(line: ChatLine) {
        if (marked(line)) return
        Parley.config.serverSenders += key(line)
        Parley.config.save()
    }

    fun unmark(line: ChatLine) {
        val key = key(line)
        Parley.config.serverSenders.removeIf { it.equals(key, ignoreCase = true) }
        Parley.config.save()
    }
}
