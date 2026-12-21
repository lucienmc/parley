package dev.parley.ui

import dev.pane.Theme
import dev.parley.Parley
import dev.parley.chat.DmTabs
import net.minecraft.client.gui.GuiGraphics

/**
 * Where the open chat app lies: the whole screen, or a window in its middle with the game around it. Its columns
 * are laid out as if it were the screen: drawn translated by [x], [y], given the mouse less those.
 */
object ChatFrame {
    @JvmField var x = 0

    @JvmField var y = 0

    @JvmField var w = 0

    @JvmField var h = 0

    /** Whether it is a window now, not the whole screen. */
    @JvmStatic
    fun windowed(): Boolean = ChatApp.focused() && Parley.config.chatWindow

    /** The open chat's background: [Theme.PANEL] as opaque as the settings say. */
    @JvmStatic
    fun background(): Int = Theme.alpha(Theme.PANEL, 255 * Parley.config.chatOpacity.coerceIn(0, 100) / 100)

    /** Each frame, from the screen's size. */
    @JvmStatic
    fun update(width: Int, height: Int) {
        if (!windowed()) {
            x = 0
            y = 0
            w = width
            h = height
            return
        }
        w = (width * Parley.config.chatWindowWidth.coerceIn(40, 100) / 100).coerceAtLeast(minOf(width, MIN_W))
        h = (height * Parley.config.chatWindowHeight.coerceIn(40, 100) / 100).coerceAtLeast(minOf(height, MIN_H))
        x = (width - w) / 2
        y = (height - h) / 2
    }

    /**
     * The channel open, as a color, to know it at a glance: a DM's purple, a channel's own color (Global's, Server's
     * and Spam's from the settings), else the accent.
     */
    @JvmStatic
    fun color(): Int {
        val tab = DmTabs.selected()
        return when {
            tab != null && !tab.isCustom -> Theme.PURPLE
            else -> DmTabs.color(tab) ?: Theme.ACCENT
        }
    }

    /** A window's edge, a line around it in the channel's color: inside is the columns', as see-through as the settings say. */
    @JvmStatic
    fun background(g: GuiGraphics) {
        if (!windowed()) return
        val c = color()
        g.renderOutline(x - 1, y - 1, w + 2, h + 2, c)
        g.renderOutline(x - 2, y - 2, w + 4, h + 4, c)
    }

    /** A scissor in the frame's coordinates: the game's own takes the screen's, whatever the pose. */
    fun scissor(g: GuiGraphics, x0: Int, y0: Int, x1: Int, y1: Int) = g.enableScissor(x0 + x, y0 + y, x1 + x, y1 + y)

    private const val MIN_W = 360
    private const val MIN_H = 200
}
