package dev.parley.api

import dev.pane.PopupMenu
import dev.pane.Theme

/**
 * A channel another mod adds between the config's channels and Spam (a minigame's, say): the lines it [owns]
 * (formatting stripped) are in it, and out of the chat unless they are [news]. Shown while [shown].
 */
abstract class Channel(val name: String, val short: String) {
    /** Whether the line is the channel's. */
    abstract fun owns(text: String): Boolean

    /** One of its lines that stays in the chat too (a boss's drops, a summary). */
    open fun news(text: String): Boolean = false

    /** Whether the channel is there now: on in its settings, and of use where we are. */
    abstract fun shown(): Boolean

    /** Its color: the stripe of its lines in the compact chat, its # in the sidebar. A [Theme] token. */
    open fun color(): Int = Theme.ACCENT

    /** Its unread count as a red badge rather than a dim number. */
    open fun badge(): Boolean = false

    /** The command, without its /, that what is typed while it is open goes behind; null to send it as chat. */
    open fun prefix(): String? = null

    /** What its right-click menu offers. */
    open fun menu(): List<PopupMenu.Item> = emptyList()
}
