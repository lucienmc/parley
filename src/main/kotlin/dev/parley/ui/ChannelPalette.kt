package dev.parley.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.pane.FlatField
import dev.pane.Hits
import dev.pane.Input
import dev.pane.Slots
import dev.pane.Theme
import dev.parley.chat.DmTabs
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics

/**
 * Ctrl+Space in the open chat: a box over it to go anywhere by typing, as Discord's Ctrl+K. Global, the channels,
 * the DMs open and, once something is typed, whoever is online, a DM with them a pick away. "#" first keeps to
 * the channels, "@" to the players. Arrows or Tab move, Enter opens, Esc or a click outside closes.
 */
object ChannelPalette {
    /** A place to go: [tab] for one there is (null with no [player] is Global), [player] for a DM not open yet. */
    private class Entry(val label: String, val tab: DmTabs.Tab?, val player: String?, val unread: Int) {
        val isPlayer get() = player != null || (tab != null && !tab.isCustom)

        fun open() = if (player != null) DmTabs.message(player) else DmTabs.select(tab)
    }

    private var field: FlatField? = null
    private var picked = 0
    private var entries: List<Entry> = emptyList()
    private var entriesFor: String? = null
    private val hits = Hits()

    /** Where the box was last drawn: a click outside it closes it. */
    private var box = IntArray(4)

    @JvmStatic
    fun isOpen(): Boolean = field != null

    @JvmStatic
    fun toggle() = if (isOpen()) close() else open()

    private fun open() {
        if (!ChatApp.focused()) return
        val f = FlatField(Minecraft.getInstance().font, 0, 0, W, FIELD_H, "Where to? # channels, @ players")
        f.setMaxLength(40)
        f.focus(true)
        f.setResponder { picked = 0 }
        field = f
        entriesFor = null
        picked = 0
        ChatApp.keysElsewhere(true)
    }

    @JvmStatic
    fun close() {
        if (field == null) return
        field = null
        entries = emptyList()
        ChatApp.keysElsewhere(false)
    }

    // ---- what it lists

    /** Everywhere to go, for what is typed: best first. */
    private fun entries(): List<Entry> {
        val q = field?.value ?: ""
        if (q == entriesFor) return entries
        entriesFor = q
        val (kind, text) = when {
            q.startsWith("#") -> '#' to q.drop(1)
            q.startsWith("@") -> '@' to q.drop(1)
            else -> ' ' to q
        }.let { (k, t) -> k to t.trim() }
        val open = DmTabs.selected()
        val all = ArrayList<Entry>()
        for (tab in DmTabs.order()) {
            val label = if (tab == null) "Global" else if (tab.isCustom) tab.name else DmTabs.label(tab)
            all += Entry(label, tab, null, tab?.unread ?: 0)
        }
        // whoever is online and has no tab: only when looked for, there may be hundreds
        if (text.isNotEmpty()) {
            val me = Minecraft.getInstance().user.name
            val names = Minecraft.getInstance().connection?.onlinePlayers?.map { it.profile.name }.orEmpty()
            for (name in names.sortedBy { it.lowercase() }) {
                if (name.equals(me, ignoreCase = true) || DmTabs.playerTab(name) != null) continue
                all += Entry(DmTabs.nick(name) ?: name, null, name, 0)
            }
        }
        val kept = all.filter { kind == ' ' || (kind == '@') == it.isPlayer }
        entries = if (text.isEmpty()) {
            // nothing typed: what is unread first, then the channels, then the DMs, the one open last of its group
            kept.sortedWith(compareBy({ group(it) }, { it.tab === open && it.player == null }))
        } else {
            kept.mapNotNull { e ->
                val alias = e.player ?: e.tab?.takeIf { !it.isCustom }?.name
                val score = listOfNotNull(score(text, e.label), alias?.let { score(text, it) }).maxOrNull() ?: return@mapNotNull null
                e to score
            }.sortedWith(compareByDescending<Pair<Entry, Int>> { it.second }.thenBy { it.first.player != null }.thenByDescending { it.first.unread })
                .map { it.first }
        }
        return entries
    }

    /** Nothing typed, the list's groups in order: 0 unread, 1 channels, 2 DMs. */
    private fun group(e: Entry): Int = when {
        e.unread > 0 -> 0
        !e.isPlayer -> 1
        else -> 2
    }

    private val GROUPS = listOf("UNREAD", "CHANNELS", "DIRECT MESSAGES")

    /** Which of [label]'s characters [query] matched, as [score] finds them, case aside; empty for none. */
    internal fun matched(query: String, label: String): Set<Int> {
        val q = query.lowercase()
        val l = label.lowercase()
        if (q.isEmpty()) return emptySet()
        val at = l.indexOf(q)
        if (at >= 0) return (at until at + q.length).toSet()
        val out = HashSet<Int>()
        var i = 0
        for (c in q) {
            val found = l.indexOf(c, i)
            if (found < 0) return emptySet()
            out += found
            i = found + 1
        }
        return out
    }

    /**
     * How well [label] answers [query], case aside: null for not at all, else higher for better. The whole of it,
     * then its start, then a word's start, then anywhere in it, then its letters in order ("lcl" for Local).
     */
    internal fun score(query: String, label: String): Int? {
        val q = query.lowercase()
        val l = label.lowercase()
        if (q.isEmpty()) return 0
        if (l == q) return 1000
        if (l.startsWith(q)) return 900 - l.length
        val at = l.indexOf(q)
        if (at > 0) {
            val wordStart = !l[at - 1].isLetterOrDigit() || (label[at].isUpperCase() && label[at - 1].isLowerCase())
            return (if (wordStart) 700 else 500) - at
        }
        // in order, with gaps: fewer gaps better
        var i = 0
        var gaps = 0
        var last = -1
        for (c in q) {
            val found = l.indexOf(c, i)
            if (found < 0) return null
            if (last >= 0 && found != last + 1) gaps++
            last = found
            i = found + 1
        }
        return 300 - gaps * 10 - l.length
    }

    // ---- drawn over the open chat, on the screen

    private const val W = 260
    private const val FIELD_H = 18
    private const val ROW = 16
    private const val ROWS = 8
    private const val PAD = 6

    /** A group's heading, over its first row, while nothing is typed. */
    private const val HEAD = 11

    @JvmStatic
    fun render(g: GuiGraphics, font: Font, mx: Int, my: Int) {
        hits.clear()
        val f = field ?: return
        if (!ChatApp.focused()) {
            close()
            return
        }
        val list = entries()
        picked = if (list.isEmpty()) 0 else picked.coerceIn(0, list.size - 1)
        // over the chat app; in the game's look, whose chat is small, over the screen
        val game = ChatFrame.inGame()
        val fx = if (game) 0 else ChatFrame.x
        val fy = if (game) 0 else ChatFrame.y
        val fw = if (game) g.guiWidth() else ChatFrame.w
        val fh = if (game) g.guiHeight() else ChatFrame.h
        val w = minOf(W, fw - 24)
        val grouped = query().isEmpty()
        val first = (picked - ROWS + 1).coerceAtLeast(0).coerceAtMost((list.size - ROWS).coerceAtLeast(0))
        val visible = (first until minOf(list.size, first + ROWS)).toList()
        // a heading over a group's first row, and over the top row of the list scrolled into a group
        fun heading(i: Int): String? = if (!grouped || (i > first && group(list[i]) == group(list[i - 1]))) null else GROUPS[group(list[i])]
        val heads = visible.count { heading(it) != null }
        val shown = visible.size.coerceAtLeast(1)
        val h = PAD + FIELD_H + 4 + shown * ROW + heads * HEAD + 4 + 10 + PAD
        val x = fx + (fw - w) / 2
        val y = fy + maxOf(24, (fh - h) / 4)
        box = intArrayOf(x, y, x + w, y + h)

        g.pose().pushPose()
        g.pose().translate(0f, 0f, 400f)
        // the chat dimmed behind it
        if (game) {
            Theme.tooltip(g, x, y, w, h)
        } else {
            g.fill(fx, fy, fx + fw, fy + fh, 0x80000000.toInt())
            g.fill(x, y, x + w, y + h, Theme.CARD)
            g.fill(x, y, x + 2, y + h, Theme.ACCENT)
        }

        f.place(x + PAD, y + PAD, w - PAD * 2, FIELD_H)
        f.render(g, mx, my, 0f)

        // the rows, the picked one kept in view
        var ry = y + PAD + FIELD_H + 4
        if (list.isEmpty()) {
            g.drawString(font, "Nowhere by that name", x + PAD + 4, ry + 4, Theme.FAINT, false)
        }
        for (i in visible) {
            val e = list[i]
            heading(i)?.let {
                Theme.big(g, font, it, x + PAD + 4f, ry + 3.5f, Theme.FAINT, 0.75f, false)
                ry += HEAD
            }
            val rx0 = x + PAD
            val rx1 = x + w - PAD
            val over = mx in rx0 until rx1 && my in ry until ry + ROW
            if (i == picked) {
                g.fill(rx0, ry, rx1, ry + ROW, Theme.RAISED)
            } else if (over) {
                g.fill(rx0, ry, rx1, ry + ROW, Theme.HOVER)
            }
            row(g, font, e, rx0, rx1, ry, i == picked)
            val index = i
            hits.add(rx0, ry, rx1 - rx0, ROW) { pick(list, index) }
            ry += ROW
        }
        ry += 4
        Theme.big(g, font, "↑↓ move · Enter open · Esc close", x + PAD + 2f, ry + 1f, Theme.FAINT, 0.75f, false)
        g.pose().popPose()
    }

    private fun row(g: GuiGraphics, font: Font, e: Entry, x0: Int, x1: Int, y: Int, picked: Boolean) {
        var tx = x0 + 5
        if (e.isPlayer) {
            val name = e.player ?: e.tab!!.name
            Slots.face(g, name, tx, y + 3, 10)
            ChatTabBar.onlineDot(g, tx + 8, y + 10, DmTabs.isOnline(name))
            tx += 15
        } else {
            g.drawString(font, "#", tx + 1, y + 4, DmTabs.color(e.tab) ?: Theme.FAINT, false)
            tx += 12
        }
        val right = x1 - 5
        var room = right - tx
        // on the right: unread, or that a DM opens
        if (e.unread > 0 && e.tab != null) {
            val bw = ChatTabBar.badgeWidth(font, e.unread)
            ChatTabBar.badge(g, font, e.unread, right - bw, y + 4)
            room -= bw + 4
        } else if (e.player != null) {
            val hint = "New DM"
            Theme.big(g, font, hint, right - font.width(hint) * 0.75f, y + 5f, Theme.FAINT, 0.75f, false)
            room -= (font.width(hint) * 0.75f).toInt() + 4
        } else if (e.tab === DmTabs.selected()) {
            val hint = "Open"
            Theme.big(g, font, hint, right - font.width(hint) * 0.75f, y + 5f, Theme.FAINT, 0.75f, false)
            room -= (font.width(hint) * 0.75f).toInt() + 4
        }
        val color = if (picked || e.unread > 0) Theme.TEXT else Theme.MUTED
        val label = Theme.fit(font, e.label, room)
        g.drawString(font, label, tx, y + 4, color, false)
        // what was typed, under the letters it matched
        val hit = matched(query().removePrefix("#").removePrefix("@").trim(), label)
        for (c in hit) {
            if (c >= label.length) continue
            val cx = tx + font.width(label.substring(0, c))
            g.fill(cx, y + 13, cx + font.width(label[c].toString()) - 1, y + 14, Theme.ACCENT)
        }
    }

    private fun query(): String = field?.value ?: ""

    private fun pick(list: List<Entry>, index: Int) {
        val e = list.getOrNull(index) ?: return
        close()
        e.open()
    }

    // ---- input, while open: every key and click is its own

    @JvmStatic
    fun key(key: Int, scan: Int, mods: Int): Boolean {
        val f = field ?: return false
        val list = entries()
        val shift = mods and Input.MOD_SHIFT != 0
        when (key) {
            InputConstants.KEY_ESCAPE -> if (f.value.isNotEmpty()) f.value = "" else close()
            InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> pick(list, picked)
            InputConstants.KEY_DOWN -> move(1, list.size)
            InputConstants.KEY_UP -> move(-1, list.size)
            InputConstants.KEY_TAB -> move(if (shift) -1 else 1, list.size)
            InputConstants.KEY_PAGEDOWN -> move(ROWS, list.size, wrap = false)
            InputConstants.KEY_PAGEUP -> move(-ROWS, list.size, wrap = false)
            else -> f.keyPressed(key, scan, mods)
        }
        return true
    }

    private fun move(by: Int, size: Int, wrap: Boolean = true) {
        if (size == 0) return
        picked = if (wrap) Math.floorMod(picked + by, size) else (picked + by).coerceIn(0, size - 1)
    }

    @JvmStatic
    fun charTyped(codePoint: Int, mods: Int): Boolean {
        val f = field ?: return false
        for (c in Character.toChars(codePoint)) f.charTyped(c, mods)
        return true
    }

    /** A click while open: on a row, it opens; in the box, the field's; outside it, closes. Always taken. */
    @JvmStatic
    fun click(mx: Double, my: Double, button: Int): Boolean {
        val f = field ?: return false
        if (button == InputConstants.MOUSE_BUTTON_LEFT && hits.click(mx, my)) return true
        val (x0, y0, x1, y1) = box
        if (mx < x0 || mx >= x1 || my < y0 || my >= y1) {
            close()
        } else {
            f.mouseClicked(mx, my, button)
            f.focus(true)
        }
        return true
    }

    /** The wheel while open: through the list. */
    @JvmStatic
    fun scroll(delta: Double): Boolean {
        if (field == null) return false
        move(if (delta > 0) -1 else 1, entries().size, wrap = false)
        return true
    }
}
