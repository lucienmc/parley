package dev.parley.ui

import dev.pane.Theme

/** What the player list (Tab) and the members list both say about a player the same way: their ping. */
object PlayerRows {
    /** The ping as shown: "?" while unknown, capped at "9999+". */
    fun pingText(ms: Int): String = if (ms <= 0) "?" else if (ms > 9999) "9999+" else ms.toString()

    /** The ping's color, by how bad it is; grey while unknown. A [Theme] token. */
    fun pingColor(ms: Int): Int = when {
        ms <= 0 -> Theme.FAINT
        ms < 80 -> Theme.GREEN
        ms < 150 -> Theme.YELLOW
        ms < 300 -> Theme.ORANGE
        else -> Theme.RED
    }
}
