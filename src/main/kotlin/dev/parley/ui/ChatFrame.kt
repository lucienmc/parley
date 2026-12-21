package dev.parley.ui

import dev.pane.Theme
import dev.parley.Parley
import dev.parley.ParleyConfig
import dev.parley.chat.DmTabs
import dev.parley.compat.Game
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.util.Mth

/**
 * Where the open chat app lies: the whole screen, a window in its middle with the game around it, or, in the game's
 * look, where the game's own chat is. Its columns
 * are laid out as if it were the screen: drawn translated by [x], [y], given the mouse less those.
 */
object ChatFrame {
    @JvmField var x = 0

    @JvmField var y = 0

    @JvmField var w = 0

    @JvmField var h = 0

    /** Whether it is a window now, not the whole screen. */
    @JvmStatic
    fun windowed(): Boolean = ChatApp.focused() && Parley.config.chatWindow && !gameLook()

    /** Whether the chat app is in the game's own look, open or not. */
    @JvmStatic
    fun gameLook(): Boolean = Parley.config.chatApp && Parley.config.chatLook == ParleyConfig.ChatLook.GAME

    /** Whether the chat is open in the game's own look: over the hotbar's left, tabs over the lines, the game's input. */
    @JvmStatic
    fun inGame(): Boolean = gameLook() && ChatApp.focused()

    /** Behind the game look's lines: black, as opaque as the game's options have its chat's, times [fade]. */
    fun gameBack(fade: Double = 1.0): Int =
        Theme.alpha(0, (255 * Minecraft.getInstance().options.textBackgroundOpacity().get() * fade).toInt().coerceIn(0, 255))

    /** The open chat's background: [Theme.PANEL] as opaque as the settings say. */
    @JvmStatic
    fun background(): Int = Theme.alpha(Theme.PANEL, 255 * Parley.config.chatOpacity.coerceIn(0, 100) / 100)

    /** Each frame, from the screen's size. */
    @JvmStatic
    fun update(width: Int, height: Int) {
        if (inGame()) {
            // the closed chat's lines, as wide and in the same place, up to the open chat's height
            val scale = ChatApp.feedScale()
            x = 0
            w = Mth.ceil(ChatApp.feedWidth() * scale).coerceIn(minOf(width, GAME_MIN_W), width)
            // a third taller than the game's, for the room its lines are given; Global's preview has its place over it
            h = ((Game.chatHeight() * scale * 4 / 3).toInt() + ChatApp.CHAT_BOTTOM + HEADER)
                .coerceAtMost(height - ChatApp.PEEK_ROOM).coerceIn(minOf(height, GAME_MIN_H), height)
            y = height - h
            return
        }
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

    /** The columns' shared header: as tall in each, the same line under it, their boxes at the same height. */
    const val HEADER = 18
    const val BOX_TOP = 3
    const val BOX_BOTTOM = HEADER - 3

    /** The line under a column's header, from [x0] to [x1]. */
    @JvmStatic
    fun headerLine(g: GuiGraphics, x0: Int, x1: Int) = g.fill(x0, HEADER - 1, x1, HEADER, Theme.TRACK)

    /** A scissor in the frame's coordinates: the game's own takes the screen's, whatever the pose. */
    fun scissor(g: GuiGraphics, x0: Int, y0: Int, x1: Int, y1: Int) = g.enableScissor(x0 + x, y0 + y, x1 + x, y1 + y)

    private const val GAME_MIN_W = 220
    private const val GAME_MIN_H = 130
    private const val MIN_W = 360
    private const val MIN_H = 200
}
