package dev.parley.ui

import dev.pane.ScrollBar
import dev.pane.Slots
import dev.pane.Theme
import dev.parley.chat.DmTabs
import dev.parley.chat.Vibes
import dev.parley.compat.Game
import dev.parley.mixin.PlayerTabOverlayAccess
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.PlayerTabOverlay
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.locale.Language
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.level.GameType
import net.minecraft.world.scores.Objective
import net.minecraft.world.scores.Scoreboard

/**
 * The player list (Tab) in Pane's look, in place of the game's: a flat panel, the server's header and footer, then
 * the players in sections (favorites, whom you DM, everyone else), each a face, the name as the server colors it,
 * your nick and notes for them, and the ping in ms in a column of its own. Shrunk to fit when the server is full,
 * then scrolled with the wheel while Tab is held; a click while it shows opens it as a screen ([TabListScreen]).
 */
object TabList {
    /** Favorites first, then whom you have a tab open with; the server's order otherwise. */
    @JvmStatic
    fun sort(players: List<PlayerInfo>): List<PlayerInfo> {
        return players.sortedBy { rank(it.profile.name) }
    }

    /** The players [overlay] lists, in the server's order and then [sort]'s. */
    @JvmStatic
    fun players(overlay: PlayerTabOverlay): List<PlayerInfo> {
        //? if <1.20 {
        /*return sort(PlayerTabOverlayAccess.`parley$ordering`().sortedCopy(Game.listed().orEmpty()))
        *///?} else {
        return (overlay as PlayerTabOverlayAccess).`parley$players`()
        //?}
    }

    /** 0 for a favorite, 1 for whom you have a tab open with, 2 for anyone else. */
    fun rank(name: String): Int {
        val tab = DmTabs.playerTab(name) ?: return 2
        return if (DmTabs.isFavorite(tab)) 0 else 1
    }

    /**
     * The name as the server gives it ([shown]), with a star for a favorite, a vibe, your nick for them, their
     * account's name under a server nick, DMs unread.
     */
    fun name(info: PlayerInfo, shown: Component): Component {
        val name = info.profile.name
        val tab = DmTabs.playerTab(name)
        val nick = DmTabs.nick(name)
        // a server nick hides who it is: their account's name, when the shown one doesn't have it
        val hidden = !(ChatFormatting.stripFormatting(shown.string) ?: "").contains(name, ignoreCase = true)
        val vibe = Vibes.get(name)
        val out = Component.empty()
        if (tab != null && DmTabs.isFavorite(tab)) out.append(colored("★ ", Theme.GOLD))
        out.append(shown)
        if (vibe != null) out.append(colored(" ${vibe.mark}", vibe.color))
        if (nick != null) out.append(colored(" “$nick”", Theme.PURPLE))
        if (hidden) out.append(colored(" $name", Theme.FAINT))
        if (tab != null && tab.unread > 0) out.append(colored(" ✉${tab.unread}", Theme.YELLOW))
        return out
    }

    private fun colored(text: String, color: Int): Component = Component.literal(text).withStyle(Style.EMPTY.withColor(color and 0xFFFFFF))

    private class Group(val title: String, val players: List<PlayerInfo>)

    private class Cell(val info: PlayerInfo, val name: Component, val width: Int)

    // ---- scrolled, and clicked once opened as a screen ([TabListScreen])

    /** How far down the list is scrolled, in its own (scaled) pixels, and its bar. */
    private val bar = ScrollBar()
    private var lastFrame = 0L

    /** The scale and the panel's right edge, as last drawn: where the bar is, in the list's own pixels. */
    private var lastScale = 1f
    private var barX = 0

    /** The players drawn this frame, where they are on screen. */
    private val cells = ArrayList<Pair<IntArray, String>>()

    /** The panel as drawn this frame, on screen: a click outside it closes the screen. */
    internal var panel = IntArray(4)
        private set

    /** Whether the list was drawn just now: Tab is held, or its screen is open. */
    @JvmStatic
    fun showing(): Boolean = System.currentTimeMillis() - lastFrame < 150

    /** The wheel, or a key, moves the list by [rows] (down for more than 0). */
    @JvmStatic
    fun scrollBy(rows: Double) = bar.by((rows * ROW * 3).toInt())

    internal fun scrollTo(top: Boolean) {
        bar.scroll = if (top) 0 else bar.max
    }

    /** A press on the bar, on screen: dragged from there. */
    internal fun pressBar(mx: Double, my: Double): Boolean = bar.press(barX, mx / lastScale, my / lastScale)

    /** The player drawn at a screen point. */
    internal fun playerAt(mx: Double, my: Double): String? =
        cells.lastOrNull { (r, _) -> mx >= r[0] && mx < r[2] && my >= r[1] && my < r[3] }?.second

    /**
     * Draws the list, the screen [width] wide: [players] in the server's order (sorted already), [gameName] the
     * game's name for a player, [header] and [footer] the server's, [objective] a score shown by each name, if any.
     * Shrunk to fit, down to a size still read; past that it scrolls in the panel. [mx], [my] the mouse on screen
     * when the list is a screen ([interactive]): the player under it lit.
     */
    @JvmStatic
    @JvmOverloads
    fun render(
        g: GuiGraphics,
        font: Font,
        width: Int,
        players: List<PlayerInfo>,
        gameName: (PlayerInfo) -> Component,
        header: Component?,
        footer: Component?,
        board: Scoreboard,
        objective: Objective?,
        interactive: Boolean = false,
        mx: Int = -1,
        my: Int = -1,
    ) {
        val now = System.currentTimeMillis()
        // Tab let go and pressed again: from the top
        if (now - lastFrame > 300) bar.reset()
        lastFrame = now
        this.cells.clear()
        val height = g.guiHeight()
        val cells = players.associateWith { info ->
            val n = name(info, gameName(info))
            Cell(info, n, font.width(n))
        }
        val groups = listOf(
            Group("Favorites", players.filter { rank(it.profile.name) == 0 }),
            Group("Direct messages", players.filter { rank(it.profile.name) == 1 }),
            Group("Online", players.filter { rank(it.profile.name) == 2 }),
        ).filter { it.players.isNotEmpty() }
        // one section alone needs no heading of its own: the panel's says it
        val headed = groups.size > 1

        val pingW = PING_W + if (objective != null) SCORE_W else 0
        val natural = (cells.values.maxOfOrNull { it.width } ?: 60) + FACE + 4 + pingW
        val cellW = natural.coerceIn(MIN_CELL, MAX_CELL)
        val most = groups.maxOfOrNull { it.players.size } ?: 1

        // the largest scale it fits at, the server's header and footer included
        var scale = 1f
        var cols = 1
        var layoutH = 0
        var innerW = 0
        var vh = 0
        var headerLines = emptyList<FormattedCharSequence>()
        var footerLines = emptyList<FormattedCharSequence>()
        for (s in SCALES) {
            scale = s
            val vw = (width / s).toInt() - MARGIN * 2
            vh = (height / s).toInt() - MARGIN * 2
            cols = ((vw - PAD * 2 + GAP) / (cellW + GAP)).coerceIn(1, maxOf(1, most))
            innerW = maxOf(cols * (cellW + GAP) - GAP, minOf(vw - PAD * 2, 200))
            headerLines = header?.let { font.split(it, innerW) }.orEmpty()
            footerLines = footer?.let { font.split(it, innerW) }.orEmpty()
            val rows = groups.sumOf { (it.players.size + cols - 1) / cols }
            layoutH = PAD + headerLines.size * 9 + (if (headerLines.isNotEmpty()) 4 else 0) + HEAD +
                (if (headed) groups.size * SECTION else 0) + rows * ROW + groups.size * 3 +
                (if (footerLines.isNotEmpty()) 5 + footerLines.size * 9 else 0) + PAD
            if (layoutH <= vh) break
        }

        // too many even at the smallest: the panel as tall as the screen, its rows scrolled; the way to it said
        val overflow = layoutH > vh
        val hint = when {
            interactive -> "Click: profile · Right-click: menu · Esc: close"
            overflow -> "Scroll for more · click to browse"
            else -> null
        }
        val hintH = if (hint != null) HINT else 0
        val panelH = minOf(layoutH + hintH, vh)
        val viewH = panelH - hintH
        bar.place(MARGIN, MARGIN + viewH, layoutH)

        val panelW = innerW + PAD * 2
        val px = ((width / scale).toInt() - panelW) / 2
        panel = intArrayOf((px * scale).toInt(), (MARGIN * scale).toInt(), ((px + panelW) * scale).toInt(), ((MARGIN + panelH) * scale).toInt())
        val smx = mx / scale
        val smy = my / scale
        lastScale = scale
        barX = px + panelW

        g.pose().pushPose()
        // over the rest of the HUD (the scoreboard, other mods'), whatever is drawn after it
        g.pose().translate(0f, 0f, Z)
        g.pose().scale(scale, scale, 1f)
        Theme.panel(g, px, MARGIN, panelW, panelH, Theme.ACCENT)
        val x = px + PAD
        val top = MARGIN
        val bottom = MARGIN + viewH
        g.enableScissor(panel[0], panel[1], panel[2], (bottom * scale).toInt())
        var y = MARGIN + PAD - bar.scroll

        // the server's header, as it colors it
        for (line in headerLines) {
            g.drawString(font, line, x + (innerW - font.width(line)) / 2, y, Theme.TEXT, false)
            y += 9
        }
        if (headerLines.isNotEmpty()) y += 4

        // how many, and their ping
        Theme.heading(g, font, "Players · ${players.size}", x, y)
        val pings = players.map { it.latency }.filter { it > 0 }
        if (pings.isNotEmpty()) {
            val avg = "avg ${pings.average().toInt()} ms"
            g.drawString(font, avg, x + innerW - font.width(avg), y, Theme.FAINT, false)
        }
        y += HEAD

        for (group in groups) {
            if (headed) {
                Theme.heading(g, font, "${group.title} · ${group.players.size}", x, y + 2)
                y += SECTION
            }
            for ((i, info) in group.players.withIndex()) {
                val cx = x + (i % cols) * (cellW + GAP)
                val cy = y + (i / cols) * ROW
                if (cy + ROW <= top || cy >= bottom) continue
                if (interactive && smx >= cx - 2 && smx < cx + cellW + 2 && smy >= cy && smy < cy + ROW && smy < bottom) {
                    g.fill(cx - 2, cy, cx + cellW + 2, cy + ROW, Theme.HOVER)
                }
                val score = objective?.let { Game.score(board, info.profile.name, it) }
                drawCell(g, font, cells.getValue(info), cx, cy, cellW, pingW, score)
                val r = intArrayOf(((cx - 2) * scale).toInt(), (maxOf(cy, top) * scale).toInt(), ((cx + cellW + 2) * scale).toInt(), (minOf(cy + ROW, bottom) * scale).toInt())
                this.cells += r to info.profile.name
            }
            y += ((group.players.size + cols - 1) / cols) * ROW + 3
        }

        // the server's footer, under a line
        if (footerLines.isNotEmpty()) {
            g.fill(x, y + 1, x + innerW, y + 2, Theme.TRACK)
            y += 5
            for (line in footerLines) {
                g.drawString(font, line, x + (innerW - font.width(line)) / 2, y, Theme.TEXT, false)
                y += 9
            }
        }
        g.disableScissor()

        bar.render(g, barX, smx.toInt(), smy.toInt())
        if (hint != null) {
            g.fill(px, bottom, px + panelW, bottom + 1, Theme.TRACK)
            Theme.big(g, font, hint, x.toFloat(), bottom + 3.5f, Theme.FAINT, 0.75f, false)
        }
        g.pose().popPose()
    }

    /** One player: their face, name and notes cut to fit, their score if any, their ping on the right. */
    private fun drawCell(g: GuiGraphics, font: Font, cell: Cell, x: Int, y: Int, w: Int, pingW: Int, score: Int?) {
        val info = cell.info
        Slots.face(g, info.profile.name, x, y + 1, FACE)
        val nameW = w - FACE - 4 - pingW
        val text: FormattedText = if (cell.width <= nameW) cell.name else cut(font, cell.name, nameW)
        val color = if (info.gameMode == GameType.SPECTATOR) Theme.FAINT else Theme.TEXT
        g.drawString(font, Language.getInstance().getVisualOrder(text), x + FACE + 3, y + 1, color, false)
        if (score != null) g.drawString(font, score.toString(), x + w - pingW + 2, y + 1, Theme.MUTED, false)
        ping(g, font, x + w, y + 1, info.latency)
    }

    private fun cut(font: Font, text: Component, width: Int): FormattedText =
        FormattedText.composite(font.substrByWidth(text, maxOf(0, width - font.width("…"))), FormattedText.of("…"))

    /** The ping in ms, its right edge at [right]. */
    private fun ping(g: GuiGraphics, font: Font, right: Int, y: Int, ms: Int) {
        val text = PlayerRows.pingText(ms)
        g.drawString(font, text, right - font.width(text), y, PlayerRows.pingColor(ms), false)
    }

    private val SCALES = floatArrayOf(1f, 0.9f, 0.8f, 0.7f, 0.6f, 0.5f)
    private const val MARGIN = 8
    private const val PAD = 8
    private const val GAP = 10
    private const val FACE = 8
    private const val ROW = 11
    private const val HEAD = 13
    private const val SECTION = 13
    private const val PING_W = 24
    private const val SCORE_W = 20
    private const val HINT = 12
    private const val Z = 500f
    private const val MIN_CELL = 90
    private const val MAX_CELL = 170
}
