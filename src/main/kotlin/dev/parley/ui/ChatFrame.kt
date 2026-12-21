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
 * Where the open chat app lies: most of the screen, a window in its middle with the game around it, or, in the game's
 * look, where the game's own chat is. Its columns
 * are laid out as if it were the screen: drawn translated by [x], [y], given the mouse less those.
 */
object ChatFrame {
    @JvmField var x = 0

    @JvmField var y = 0

    @JvmField var w = 0

    @JvmField var h = 0

    /** Whether it is a window now, not most of the screen. */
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

    /** Between the app's columns, and over its input: the game shows there. */
    const val GAP = 4

    /** One of the app's columns: black, as opaque as the settings say, in a faint line, as the game's lists over the world. */
    fun panel(g: GuiGraphics, x0: Int, y0: Int, x1: Int, y1: Int) {
        g.fill(x0, y0, x1, y1, Theme.alpha(0, 255 * Parley.config.chatOpacity.coerceIn(0, 100) * 4 / 500))
        if (!ChatApp.focused()) return
        // the whole of it in the open channel's color, to know it at a glance
        tint()?.let { g.fill(x0, y0, x1, y1, Theme.alpha(it, 0x18)) }
        g.renderOutline(x0, y0, x1 - x0, y1 - y0, line())
    }

    /** The open channel's color, a DM's purple; null for one that has none (Global, unless the settings give it one). */
    private fun tint(): Int? = DmTabs.selected().let { if (it != null && !it.isCustom) Theme.PURPLE else DmTabs.color(it) }

    /** The columns' edges and lines, in the open channel's color. */
    private fun line(): Int = tint()?.let { Theme.alpha(it, 0x70) } ?: Theme.alpha(Theme.TEXT, 0x30)

    /** Whether the channels and the members are at the screen's sides, the window between them only the messages. */
    @JvmStatic
    fun snapped(): Boolean = windowed() && Parley.config.chatWindowSnap

    /** The window's place while [lists] has the screen's; null outside it. */
    private var pane: IntArray? = null

    /** Snapped, the frame is the whole screen, for the channels and the members, until [messages]. */
    @JvmStatic
    fun lists() {
        if (!snapped() || pane != null) return
        pane = intArrayOf(x, y, w, h)
        x = 0
        y = 0
        w = screenW
        h = screenH
    }

    /** The frame back to the messages' window, after [lists]. */
    @JvmStatic
    fun messages() {
        val (px, py, pw, ph) = pane ?: return
        pane = null
        x = px
        y = py
        w = pw
        h = ph
    }

    private var screenW = 0
    private var screenH = 0

    /** Each frame, from the screen's size. */
    @JvmStatic
    fun update(width: Int, height: Int) {
        pane = null
        screenW = width
        screenH = height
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
            // a margin all round, so it lies over the game as its menus do; without the app, the screen
            val m = if (!ChatApp.focused()) 0 else if (width < 420 || height < 240) 3 else 8
            x = m
            y = m
            w = width - 2 * m
            h = height - 2 * m
            return
        }
        w = Parley.config.windowWidth.coerceAtLeast(MIN_W).coerceAtMost(width - 2 * GAP)
        h = Parley.config.windowHeight.coerceAtLeast(MIN_H).coerceAtMost(height - 2 * GAP)
        x = (width - w) / 2
        y = (height - h) / 2
        if (!snapped()) return
        // between the lists
        val left = ChatTabBar.sideWidth() + GAP
        val right = width - MembersPanel.width(width).let { if (it > 0) it + GAP else 0 }
        w = minOf(w, right - left)
        x = x.coerceIn(left, right - w)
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
            else -> DmTabs.color(tab) ?: Theme.TEXT
        }
    }

    /** The game dimmed behind the app, as behind the game's menus; not behind a window or in the game's look. */
    @JvmStatic
    fun background(g: GuiGraphics) {
        if (ChatApp.focused() && !windowed() && !inGame()) g.fill(0, 0, g.guiWidth(), g.guiHeight(), Theme.alpha(0, 0x70))
    }

    /** The columns' shared header: as tall in each, the same line under it, their boxes at the same height. */
    const val HEADER = 18
    const val BOX_TOP = 3
    const val BOX_BOTTOM = HEADER - 3

    /** The line under a column's header, from [x0] to [x1]. */
    @JvmStatic
    fun headerLine(g: GuiGraphics, x0: Int, x1: Int) = g.fill(x0 + 1, HEADER - 1, x1 - 1, HEADER, line())

    /** A scissor in the frame's coordinates: the game's own takes the screen's, whatever the pose. */
    fun scissor(g: GuiGraphics, x0: Int, y0: Int, x1: Int, y1: Int) = g.enableScissor(x0 + x, y0 + y, x1 + x, y1 + y)

    private const val GAME_MIN_W = 220
    private const val GAME_MIN_H = 130
    private const val MIN_W = 360
    private const val MIN_H = 200
}
