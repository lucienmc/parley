package dev.parley.ui

import dev.pane.Slots
import dev.pane.Theme
import dev.parley.compat.Game
import net.minecraft.client.gui.GuiGraphics

/** What the player list (Tab), the members list and the sidebar say about a player the same way: their ping, and that they are offline. */
object PlayerRows {
    /** The color of someone offline: [color], faded. */
    fun offline(color: Int): Int = Theme.alpha(color, 0x70)

    /** Someone's face, faded while they are offline. */
    fun face(g: GuiGraphics, name: String, x: Int, y: Int, size: Int, online: Boolean) {
        if (!online) {
            Game.blend(true)
            g.setColor(1f, 1f, 1f, 0.4f)
        }
        Slots.face(g, name, x, y, size)
        g.setColor(1f, 1f, 1f, 1f)
    }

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
