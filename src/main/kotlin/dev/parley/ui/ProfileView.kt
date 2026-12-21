package dev.parley.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.pane.FlatArea
import dev.pane.FlatField
import dev.pane.Hits
import dev.pane.Input
import dev.pane.PixelIcon
import dev.pane.PopupMenu
import dev.pane.Slots
import dev.pane.TextBox
import dev.pane.Theme
import dev.parley.chat.DmAlerts
import dev.parley.chat.DmTabs
import dev.parley.chat.Notes
import dev.parley.chat.Vibes
import dev.parley.compat.Game
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence

/**
 * A player's profile, as the whole card ([Mode.CARD], docked by the chat) or a DM tab's side ([Mode.SIDE]): who
 * they are and your marks on them on top, then two boxes, what the server says and what you keep (your nick for
 * them, a note of two lines or more); the card ends with a box to message them, as Discord's.
 *
 * Drawn wherever the pose puts it: [ox], [oy] are the pose's shift from the screen, for the text boxes, which are
 * placed, clipped and clicked in screen coordinates.
 */
class ProfileView(val name: String, private val mode: Mode) {
    /** Each as wide as [width]. */
    enum class Mode(val width: Int) { CARD(220), SIDE(130) }

    private val mc = Minecraft.getInstance()
    private val card = mode == Mode.CARD
    private val me = name.equals(mc.user.name, ignoreCase = true)
    private val hits = Hits()

    private val nick = FlatField(mc.font, 0, 0, 100, 14, if (card) "Nickname, only you see it" else "Nickname").apply {
        setMaxLength(32)
        value = DmTabs.nick(name) ?: ""
    }
    private val note = FlatArea(mc.font, 0, 0, mode.width - 2 * (if (mode == Mode.CARD) 8 else 5) - 12, "A note for yourself", 2, if (card) 5 else 8).apply {
        setCharacterLimit(256)
        value = Notes.get(name) ?: ""
    }
    private val message: FlatField? = if (card && !me) FlatField(mc.font, 0, 0, 100, 16, "Message @$name").apply { setMaxLength(256) } else null

    /** The box that has the keys, if any. */
    private var focused: TextBox? = null
    private var copiedAt = 0L

    // where it was drawn, in the pose's coordinates, and the pose's shift
    private var ox = 0
    private var oy = 0
    private var rx = 0
    private var ry = 0
    private var rw = 0
    private var rh = 0

    /** Whether a screen point is on it, as last drawn. */
    fun contains(mx: Double, my: Double): Boolean = mx - ox >= rx && mx - ox < rx + rw && my - oy >= ry && my - oy < ry + rh

    fun typing(): Boolean = focused != null

    /** The wheel at a screen point: the note scrolls if it is under it. True if it did. */
    fun scroll(mx: Double, my: Double, delta: Double): Boolean {
        if (!note.isMouseOver(mx, my)) return false
        note.mouseScrolled(mx, my, delta)
        return true
    }

    private val pad get() = if (card) 8 else 5

    /** What the server box holds: tiles, rows, a faint line of the rest, the click's button. */
    private class Plan(val tiles: List<UserCards.Stat>, val rows: List<UserCards.Stat>, val meta: List<FormattedCharSequence>, val action: String?) {
        var header = 0
        var server = 0
        var yours = 0
        var footer = 0
        val total get() = header + server + yours + footer
    }

    private fun plan(font: Font, w: Int, f: UserCards.Facts): Plan {
        val inner = w - 2 * pad - 10
        val stats = f.server.stats
        val tiles = if (card) stats.take(3) else emptyList()
        val rows = if (card) emptyList() else stats
        val rest = (if (card) stats.drop(3).map { "${it.label} ${it.value}" } else emptyList()) + f.server.lines
        val meta = if (rest.isEmpty()) emptyList() else font.split(Component.literal(rest.joinToString(" · ")), (inner / META).toInt()).take(if (card) 3 else 4)
        val action = if (f.click != null) f.server.action ?: Game.clickValue(f.click) else null
        val p = Plan(tiles, rows, meta, action)
        p.header = pad + (if (card) 24 else 72) + GAP
        val blocks = listOfNotNull(
            if (tiles.isNotEmpty()) TILE else null,
            if (rows.isNotEmpty()) rows.size * ROW - 1 else null,
            if (meta.isNotEmpty()) meta.size * 8 else null,
            if (action != null) 14 else null,
        )
        p.server = if (blocks.isEmpty()) 0 else 5 + blocks.sum() + 4 * (blocks.size - 1) + 5 + GAP
        note.fit()
        p.yours = 5 + 14 + 4 + note.height + 5
        p.footer = if (card && (message != null || PlayerMenu.extras(name).isNotEmpty())) GAP + 16 + pad else pad
        return p
    }

    fun height(font: Font): Int = plan(font, mode.width, UserCards.Facts(name)).total

    /** At [x], [y], [Mode.width] wide; its height. */
    fun render(g: GuiGraphics, font: Font, x: Int, y: Int, mx: Int, my: Int, ox: Int, oy: Int): Int {
        val w = mode.width
        this.ox = ox
        this.oy = oy
        hits.clear()
        val f = UserCards.Facts(name)
        val p = plan(font, w, f)
        rx = x
        ry = y
        rw = w
        rh = p.total
        if (card) UserCards.background(g, x, y, w, p.total, f.color)
        var tip: String? = null
        val tips = ArrayList<Pair<IntArray, String>>()
        var cy = y + pad
        if (card) header(g, font, f, x, cy, w, mx, my, tips) else side(g, font, f, x, cy, w, mx, my, tips)
        cy = y + p.header
        if (p.server > 0) {
            server(g, font, f, p, x + pad, cy, w - 2 * pad, p.server - GAP, mx, my)
            cy += p.server
        }
        // what you keep: your own box, the note's color on its edge
        val bw = w - 2 * pad
        Theme.box(g, x + pad, cy, bw, p.yours)
        g.fill(x + pad, cy, x + pad + 2, cy + p.yours, Theme.alpha(Theme.YELLOW, 0x90))
        nick.place(x + pad + 7 + ox, cy + 5 + oy, bw - 12, 14)
        note.place(x + pad + 7 + ox, cy + 23 + oy)
        cy += p.yours
        if (card) footer(g, x + pad, cy + GAP, bw, mx, my, tips)

        // the boxes where they lie on screen
        g.pose().pushPose()
        g.pose().translate(-ox.toFloat(), -oy.toFloat(), 0f)
        nick.render(g, mx + ox, my + oy, 0f)
        note.render(g, mx + ox, my + oy, 0f)
        message?.render(g, mx + ox, my + oy, 0f)
        g.pose().popPose()

        if (!PopupMenu.isOpen()) tip = tips.lastOrNull { (r, _) -> mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3] }?.second
        tip?.let { g.renderTooltip(font, Component.literal(it), mx, my) }
        return p.total
    }

    /** The card's top: face, name (a copy button beside it on hover), rank, ping; your marks on the right. */
    private fun header(g: GuiGraphics, font: Font, f: UserCards.Facts, x: Int, y: Int, w: Int, mx: Int, my: Int, tips: MutableList<Pair<IntArray, String>>) {
        val fx = x + pad + 1
        Slots.face(g, name, fx, y, 24)
        UserCards.dot(g, fx, y, 24, f.online)
        val tx = x + w - pad - (4 * 14 + 3 * 2)
        toggles(g, f, tx, y, mx, my, tips, bell = false)
        val nx = fx + 31
        name(g, font, f, nx, y + 1, tx - 4 - nx, 1.25f, mx, my)
        status(g, font, f, nx, y + 16, tx - 4 - nx)
    }

    /** The side's top: a bigger face, the name and status under it, your marks and the tab's alerts in a row. */
    private fun side(g: GuiGraphics, font: Font, f: UserCards.Facts, x: Int, y: Int, w: Int, mx: Int, my: Int, tips: MutableList<Pair<IntArray, String>>) {
        val fx = x + pad + 1
        Slots.face(g, name, fx, y, 32)
        UserCards.dot(g, fx, y, 32, f.online)
        name(g, font, f, fx, y + 36, w - 2 * pad - 2, 1f, mx, my)
        status(g, font, f, fx, y + 47, w - 2 * pad - 2)
        toggles(g, f, fx, y + 58, mx, my, tips, bell = true)
    }

    /** Their name (or your nick for them) in their color; on hover a button that copies the real one. */
    private fun name(g: GuiGraphics, font: Font, f: UserCards.Facts, x: Int, y: Int, room: Int, scale: Float, mx: Int, my: Int) {
        val shown = Theme.fit(font, f.nick ?: name, ((room - 12) / scale).toInt())
        val nw = (font.width(shown) * scale).toInt()
        Theme.big(g, font, shown, x.toFloat(), y.toFloat(), f.color, scale, false)
        val h = (9 * scale).toInt() + 1
        val copied = System.currentTimeMillis() - copiedAt < COPIED_MS
        if (copied || mx in x until x + nw + 13 && my in y - 1 until y + h) {
            val ix = x + nw + 3
            val iy = y + (h - 9) / 2 - 1
            val over = mx in ix until ix + 9 && my in iy until iy + 9
            if (copied) PixelIcon.CHECK.draw(g, ix, iy) else PixelIcon.COPY.draw(g, ix, iy, 1, if (over) Theme.TEXT else Theme.FAINT)
            hits.add(ix - 1, iy - 1, 11, 11) {
                mc.keyboardHandler.clipboard = name
                copiedAt = System.currentTimeMillis()
            }
        }
    }

    /**
     * Small, in [room] wide: the real name under a nick, the rank as a pill, ping as bars and ms; or offline. Short
     * of room, the ms go first, then the real name and the rank are cut; the bars stay.
     */
    private fun status(g: GuiGraphics, font: Font, f: UserCards.Facts, x: Int, y: Int, room: Int) {
        fun w(text: String) = (font.width(text) * SMALL).toInt()
        fun cut(text: String, width: Int) = Theme.fit(font, text, (width / SMALL).toInt())
        val ms = f.ping?.let { "$it ms" }
        // what the bars, and the ms if they fit, take at the end
        val end = if (f.online) BARS else w("offline")
        val nameW = if (f.nick != null) w(name) + 4 else 0
        val rankW = f.rank?.let { w(it) + 6 + 4 } ?: 0
        val showMs = f.online && ms != null && nameW + rankW + end + w(ms) + 2 <= room
        var left = room - end - (if (showMs) w(ms!!) + 2 else 0)
        var lx = x
        if (f.nick != null) {
            // the rank keeps at least a few letters' room
            val shown = cut(name, minOf(w(name), left - minOf(rankW, MIN_RANK) - 4))
            Theme.big(g, font, shown, lx.toFloat(), y + 0.5f, Theme.FAINT, SMALL, false)
            lx += w(shown) + 4
            left -= w(shown) + 4
        }
        f.rank?.let { rank ->
            val shown = cut(rank, left - 6 - 4)
            if (shown.length > 1) {
                val pw = w(shown) + 6
                g.fill(lx, y - 1, lx + pw, y + 8, Theme.alpha(f.color, 0x30))
                Theme.big(g, font, shown, lx + 3f, y + 0.5f, f.color, SMALL, false)
                lx += pw + 4
            }
        }
        if (f.online) {
            UserCards.bars(g, lx, y, f.ping)
            if (showMs) Theme.big(g, font, ms!!, lx + BARS.toFloat(), y + 0.5f, Theme.FAINT, SMALL, false)
        } else {
            Theme.big(g, font, "offline", lx.toFloat(), y + 0.5f, Theme.FAINT, SMALL, false)
        }
    }

    /** Favorite, trusted, wary, muted: each an icon lit while on; in a DM tab also its alerts. */
    private fun toggles(g: GuiGraphics, f: UserCards.Facts, x: Int, y: Int, mx: Int, my: Int, tips: MutableList<Pair<IntArray, String>>, bell: Boolean) {
        var tx = x
        fun toggle(icon: PixelIcon, on: Boolean, color: Int, tip: String, click: () -> Unit) {
            hits.icon(g, icon, tx, y, mx, my, on, color, click = click)
            tips += intArrayOf(tx, y, 14, 14) to tip
            tx += 16
        }
        toggle(PixelIcon.STAR, f.favorite, Theme.GOLD, if (f.favorite) "Favorite" else "Add to favorites") { DmTabs.toggleFavorite(name) }
        toggle(PixelIcon.UP, f.vibe == Vibes.Vibe.TRUSTED, Theme.GREEN, "Trusted") { Vibes.toggle(name, Vibes.Vibe.TRUSTED) }
        toggle(PixelIcon.DOWN, f.vibe == Vibes.Vibe.WARY, Theme.ORANGE, "Wary") { Vibes.toggle(name, Vibes.Vibe.WARY) }
        toggle(PixelIcon.MUTE, f.muted, Theme.RED, if (f.muted) "Muted" else "Mute") { DmTabs.toggleMute(name) }
        if (bell) {
            val on = DmAlerts.toasts(name, f.favorite) || DmAlerts.desktop(name, f.favorite)
            val at = tx
            toggle(PixelIcon.ALERTS, on, Theme.YELLOW, "Notifications") { PopupMenu.open(null, PlayerMenu.alerts(name), at + ox, y + 16 + oy) }
        }
    }

    /** What the server says: stats as tiles (or rows on the side), the rest in a faint line, its click as a button. */
    private fun server(g: GuiGraphics, font: Font, f: UserCards.Facts, p: Plan, x: Int, y: Int, w: Int, h: Int, mx: Int, my: Int) {
        Theme.box(g, x, y, w, h)
        val cx = x + 5
        val cw = w - 10
        var cy = y + 5
        if (p.tiles.isNotEmpty()) {
            val n = p.tiles.size
            val tw = (cw - 3 * (n - 1)) / n
            for ((i, s) in p.tiles.withIndex()) {
                val tx = cx + i * (tw + 3)
                g.fill(tx, cy, tx + tw, cy + TILE, Theme.RAISED)
                g.drawString(font, Theme.fit(font, UserCards.short(s.value), tw - 8), tx + 4, cy + 3, s.color, false)
                Theme.big(g, font, Theme.fit(font, s.label.lowercase(), ((tw - 8) / SMALL).toInt()), tx + 4f, cy + 13f, Theme.FAINT, SMALL, false)
            }
            cy += TILE + 4
        }
        if (p.rows.isNotEmpty()) {
            for (s in p.rows) {
                val value = Theme.fit(font, s.value, cw * 2 / 3)
                g.drawString(font, Theme.fit(font, s.label, cw - font.width(value) - 4), cx, cy, Theme.MUTED, false)
                g.drawString(font, value, cx + cw - font.width(value), cy, s.color, false)
                cy += ROW
            }
            cy += 3
        }
        if (p.meta.isNotEmpty()) {
            for (line in p.meta) {
                g.pose().pushPose()
                g.pose().translate(cx.toFloat(), cy.toFloat(), 0f)
                g.pose().scale(META, META, 1f)
                g.drawString(font, line, 0, 0, Theme.FAINT, false)
                g.pose().popPose()
                cy += 8
            }
            cy += 4
        }
        val action = p.action ?: return
        val over = mx in cx until cx + cw && my in cy until cy + 14
        g.fill(cx, cy, cx + cw, cy + 14, if (over) Theme.RAISED_HOVER else Theme.RAISED)
        PixelIcon.SERVERS.draw(g, cx + 3, cy + 2)
        g.drawString(font, Theme.fit(font, action, cw - 28), cx + 15, cy + 3, Theme.CYAN, false)
        g.drawString(font, "›", cx + cw - 8, cy + 3, if (over) Theme.TEXT else Theme.MUTED, false)
        hits.add(cx, cy, cw, 14) {
            val click = f.click ?: return@add
            Game.click(Style.EMPTY.withClickEvent(click))
            if (card) UserCards.close()
        }
    }

    /** The card's end: a box to message them, Enter sends; a mention; what other mods add. */
    private fun footer(g: GuiGraphics, x: Int, y: Int, w: Int, mx: Int, my: Int, tips: MutableList<Pair<IntArray, String>>) {
        val extras = PlayerMenu.extras(name)
        var bx = x + w
        if (extras.isNotEmpty()) {
            bx -= 16
            val at = bx
            hits.icon(g, PixelIcon.MORE, bx, y, mx, my, size = 16) { PopupMenu.open(null, extras.toList(), at + ox, y + 18 + oy) }
            tips += intArrayOf(bx, y, 16, 16) to "More"
            bx -= 3
        }
        val box = message ?: return
        bx -= 16
        hits.icon(g, PixelIcon.MENTION, bx, y, mx, my, size = 16) {
            ChatApp.insert("$name ")
            UserCards.close()
        }
        tips += intArrayOf(bx, y, 16, 16) to "Mention"
        box.place(x + ox, y + oy, bx - 3 - x, 16)
    }

    /** A click in screen coordinates: a box takes the keys, else a button; true if it was on the view. */
    fun click(mx: Double, my: Double, button: Int): Boolean {
        for (box in listOfNotNull(nick, note, message)) {
            if (box.isMouseOver(mx, my)) {
                focus(box)
                box.mouseClicked(mx, my, button)
                return true
            }
        }
        blur()
        if (button == InputConstants.MOUSE_BUTTON_LEFT && hits.click(mx - ox, my - oy)) return true
        return contains(mx, my)
    }

    private fun focus(box: TextBox) {
        if (focused === box) return
        focused?.focus(false)
        focused = box
        box.focus(true)
        ChatApp.keysElsewhere(true)
    }

    /** The keys back to the chat; what was typed kept. */
    fun blur() {
        keep()
        val was = focused ?: return
        was.focus(false)
        focused = null
        ChatApp.keysElsewhere(false)
    }

    /** Your nick and note, kept as typed. */
    private fun keep() {
        if (nick.value.trim() != (DmTabs.nick(name) ?: "")) DmTabs.setNick(name, nick.value)
        if (note.value.trim() != (Notes.get(name) ?: "")) Notes.set(name, note.value.trim())
    }

    /** A key while a box has them: Esc or Tab leave it; Enter leaves the nick, sends the message, breaks a note's line. */
    fun key(key: Int, scan: Int, mods: Int): Boolean {
        val box = focused ?: return false
        val enter = key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER
        when {
            key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_TAB -> blur()
            enter && box === nick -> blur()
            enter && box === message -> send()
            else -> box.keyPressed(key, scan, mods)
        }
        return true
    }

    fun char(codePoint: Int, mods: Int): Boolean {
        val box = focused ?: return false
        for (c in Character.toChars(codePoint)) box.charTyped(c, mods)
        return true
    }

    /** What was typed, sent to them as a DM from their tab, which opens; the card closes. */
    private fun send() {
        val box = message ?: return
        val text = box.value.trim()
        if (text.isEmpty()) return
        blur()
        DmTabs.message(name)
        (Input.screen() as? ChatScreen)?.handleChatInput(text, true)
        box.value = ""
        UserCards.close()
    }

    private companion object {
        const val GAP = 6
        const val TILE = 22
        const val ROW = 10
        const val SMALL = 0.75f
        const val META = 0.75f
        const val COPIED_MS = 1500L

        /** The ping bars' width, and the gap after them. */
        const val BARS = 11

        /** Room kept for the rank when the real name is cut. */
        const val MIN_RANK = 30
    }
}
