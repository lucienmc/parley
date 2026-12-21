package dev.parley.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.pane.Input
import dev.pane.PixelIcon
import dev.pane.PopupMenu
import dev.pane.Slots
import dev.pane.Theme
import dev.parley.chat.DmTabs
import dev.parley.chat.Notes
import dev.parley.chat.Players
import dev.parley.chat.Profiles
import dev.parley.chat.Vibes
import dev.parley.compat.Game
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.world.scores.PlayerTeam
import java.util.Optional

/**
 * A player at a glance, as Discord's profile: what the server says of them (the text on their name, their rank,
 * their ping) and what you keep (your nick for them, a note, favorite, trusted or wary, muted). Three sizes: the
 * whole card, docked by the open chat ([open]); the same in a DM tab's side ([ProfileView] in [MembersPanel]); and
 * the small one on hovering a name ([hovering]).
 */
object UserCards {
    /** What there is to show of [name]. */
    class Facts(val name: String) {
        private val mc = Minecraft.getInstance()
        val info: PlayerInfo? = Game.listed()?.firstOrNull { it.profile.name.equals(name, ignoreCase = true) }
        val online = info != null
        val nick = DmTabs.nick(name)
        val color: Int = info?.let { NameColors.listColors(listed(it), name)?.first() } ?: Players.color(name) ?: Theme.TEXT
        val rank: String? = (Profiles.get(name)?.rank?.let { ChatFormatting.stripFormatting(it) } ?: info?.let { MembersPanel.rankOf(ChatFormatting.stripFormatting(listed(it).string) ?: "", name) })
            ?.replace("[", "")?.replace("]", "")?.trim()?.ifEmpty { null }
        val ping = info?.latency?.takeIf { it > 0 }
        val server = Server(Profiles.get(name)?.hover, rank)
        val click: ClickEvent? = Profiles.get(name)?.click
        val note = Notes.get(name)
        val vibe = Vibes.get(name)
        val favorite = DmTabs.isFavorite(name)
        val muted = DmTabs.isMuted(name)
        val me = name.equals(mc.user.name, ignoreCase = true)
    }

    /** A "Label: value" line of the server's, the value in the server's color for it. */
    class Stat(val label: String, val value: String, val color: Int)

    /**
     * The server's text on a name, read line by line: "Label: value" lines are [stats] (but the rank, shown
     * already), a "Click to visit island" line names what a click does ([action]), the rest are [lines].
     */
    class Server(hover: Component?, rank: String?) {
        val stats = ArrayList<Stat>()
        val lines = ArrayList<String>()
        var action: String? = null
            private set

        init {
            for (segments in lines(hover)) {
                val text = segments.joinToString("") { it.second }
                val plain = (ChatFormatting.stripFormatting(text) ?: text).trim()
                if (plain.isEmpty()) continue
                CLICK.matchEntire(plain)?.let { m ->
                    action = m.groupValues[1].replaceFirstChar { it.uppercase() }
                    continue
                }
                val stat = STAT.matchEntire(plain)
                if (stat == null) {
                    lines += plain
                    continue
                }
                val label = stat.groupValues[1].trim()
                val value = stat.groupValues[2].trim()
                if (label.equals("rank", ignoreCase = true) || value.replace("[", "").replace("]", "").equals(rank, ignoreCase = true)) continue
                stats += Stat(label, value, valueColor(segments, text.indexOf(':') + 1))
            }
        }

        /** The color of the first text after [from] in the line. */
        private fun valueColor(segments: List<Pair<Style, String>>, from: Int): Int {
            var at = 0
            for ((style, s) in segments) {
                val end = at + s.length
                if (end > from && s.substring(maxOf(0, from - at)).isNotBlank()) return style.color?.value?.let { it or (0xFF shl 24) } ?: Theme.TEXT
                at = end
            }
            return Theme.TEXT
        }

        private companion object {
            val STAT = Regex("""(\p{L}[\p{L} ]{0,19}):\s*(.+)""")
            val CLICK = Regex("""(?i)\W*click to (.+?)\W*""")

            /** The component's text in lines, each its styled pieces. */
            fun lines(c: Component?): List<List<Pair<Style, String>>> {
                if (c == null) return emptyList()
                val out = arrayListOf(ArrayList<Pair<Style, String>>())
                c.visit<Unit>({ style, s ->
                    for ((i, part) in s.split('\n').withIndex()) {
                        if (i > 0) out.add(ArrayList())
                        if (part.isNotEmpty()) out.last() += style to part
                    }
                    Optional.empty()
                }, Style.EMPTY)
                return out
            }
        }
    }

    /** "245d 3h 47m 25s" → "245d 3h": a stat short enough for a tile. */
    fun short(value: String): String {
        val units = value.split(' ')
        return if (units.size > 2 && units.all { DURATION.matches(it) }) units.take(2).joinToString(" ") else value
    }

    private val DURATION = Regex("""\d+[a-z]{1,3},?""")

    fun listed(info: PlayerInfo): Component =
        info.tabListDisplayName ?: PlayerTeam.formatNameForTeam(info.team, Component.literal(info.profile.name))

    /** Ping as three bars, 8 by 7: green, yellow or red, fewer the slower; all dark when unknown. */
    fun bars(g: GuiGraphics, x: Int, y: Int, ping: Int?) {
        val (lit, color) = when {
            ping == null -> 0 to Theme.TRACK
            ping < 100 -> 3 to Theme.GREEN
            ping < 250 -> 2 to Theme.YELLOW
            else -> 1 to Theme.RED
        }
        for (i in 0 until 3) {
            val h = 3 + i * 2
            g.fill(x + i * 3, y + 7 - h, x + i * 3 + 2, y + 7, if (i < lit) color else Theme.TRACK)
        }
    }

    /** A card's background: outlined and opaque, as it lies over the messages' text. */
    fun background(g: GuiGraphics, x: Int, y: Int, w: Int, h: Int, accent: Int) {
        if (ChatApp.focused()) {
            Theme.tooltip(g, x, y, w, h)
            return
        }
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, Theme.TRACK)
        g.fill(x, y, x + w, y + h, Theme.PANEL or (0xFF shl 24))
        g.fill(x, y, x + 2, y + h, accent)
    }

    /** The online dot on a face's corner. */
    fun dot(g: GuiGraphics, faceX: Int, faceY: Int, size: Int, online: Boolean) {
        val d = if (size >= 24) 5 else 4
        val x = faceX + size - d + 1
        val y = faceY + size - d + 1
        g.fill(x - 1, y - 1, x + d, y + d, Theme.PANEL or (0xFF shl 24))
        g.fill(x, y, x + d - 1, y + d - 1, if (online) Theme.GREEN else Theme.FAINT)
    }

    /** Your marks on them, as icons in their colors. */
    fun marks(f: Facts): List<Pair<PixelIcon, Int>> = listOfNotNull(
        if (f.favorite) PixelIcon.STAR to Theme.GOLD else null,
        when (f.vibe) {
            Vibes.Vibe.TRUSTED -> PixelIcon.UP to Theme.GREEN
            Vibes.Vibe.WARY -> PixelIcon.DOWN to Theme.ORANGE
            null -> null
        },
        if (f.muted) PixelIcon.MUTE to Theme.FAINT else null,
    )

    private const val COMPACT_MIN = 90
    private const val COMPACT_MAX = 160

    /** Which way from the name its small card opens: under a name in the chat, left of a row in the members list. */
    enum class Side { BELOW, LEFT }

    /** The small card shown, by [anchor] (the name, on screen); [rect] where it was last drawn, [seen] when the mouse was last on either. */
    private class Hover(val name: String, var anchor: IntArray, var side: Side) {
        var rect: IntArray? = null
        var seen = System.currentTimeMillis()
    }

    private var hover: Hover? = null

    /** How long the small card waits for the mouse to cross from its name onto it. */
    private const val HOVER_GRACE_MS = 200L

    private fun IntArray.has(mx: Double, my: Double) = mx >= this[0] && mx < this[2] && my >= this[1] && my < this[3]

    /**
     * The mouse is on [name], drawn at [x0], [y0] to [x1], [y1] on screen: their small card opens by it, on [side],
     * and stays while the mouse is on the name or the card. Called each frame the mouse is there.
     */
    @JvmStatic
    fun hovering(name: String, x0: Int, y0: Int, x1: Int, y1: Int, side: Side) {
        val anchor = intArrayOf(x0, y0, x1, y1)
        val h = hover
        if (h != null && h.name.equals(name, ignoreCase = true)) {
            h.anchor = anchor
            h.side = side
            h.seen = System.currentTimeMillis()
        } else {
            hover = Hover(name, anchor, side)
        }
    }

    private fun hoverRect(): IntArray? = hover?.rect

    /**
     * The small card, if a name is hovered: the face and its online dot, the name, your marks, ping as bars; under
     * it the real name when you gave them a nick, and your note. On screen, over everything but menus.
     */
    @JvmStatic
    fun renderCompact(g: GuiGraphics, font: Font, mx: Int, my: Int) {
        val h = hover ?: return
        val now = System.currentTimeMillis()
        val rect = h.rect
        if (h.anchor.has(mx.toDouble(), my.toDouble()) || (rect != null && rect.has(mx.toDouble(), my.toDouble()))) h.seen = now
        // gone once the mouse left both; not under a menu, nor beside the same player's whole card
        if (now - h.seen > HOVER_GRACE_MS || PopupMenu.isOpen() || card?.name.equals(h.name, ignoreCase = true)) {
            hover = null
            return
        }
        val f = Facts(h.name)
        val marks = marks(f)
        val label = f.nick ?: h.name
        val real = if (f.nick != null) 28 + font.width(h.name) * 3 / 4 + 8 else 0
        val w = maxOf(28 + font.width(label) + marks.size * 11 + 18, real).coerceIn(COMPACT_MIN, COMPACT_MAX)
        val note = f.note?.let { font.split(Component.literal(it), w - 14) }.orEmpty().take(2)
        val ch = 24 + note.size * 10 + (if (note.isNotEmpty()) 2 else 0)
        val win = Minecraft.getInstance().window
        val sw = win.guiScaledWidth
        val sh = win.guiScaledHeight
        val (ax0, ay0, ax1, ay1) = h.anchor
        // touching the name, so the mouse goes from one to the other without leaving both
        var x: Int
        var y: Int
        when (h.side) {
            Side.BELOW -> {
                x = ax0
                y = if (ay1 + ch <= sh - 2) ay1 else ay0 - ch
            }
            Side.LEFT -> {
                x = if (ax0 - w >= 2) ax0 - w else ax1
                y = ay0
            }
        }
        x = x.coerceIn(2, maxOf(2, sw - w - 2))
        y = y.coerceIn(2, maxOf(2, sh - ch - 2))
        h.rect = intArrayOf(x, y, x + w, y + ch)
        g.pose().pushPose()
        g.pose().translate(0f, 0f, 400f)
        background(g, x, y, w, ch, f.color)
        Slots.face(g, h.name, x + 6, y + 4, 16)
        dot(g, x + 6, y + 4, 16, f.online)
        val textX = x + 28
        val shown = Theme.fit(font, label, w - 28 - 14 - marks.size * 11)
        val nameY = if (f.nick != null) y + 5 else y + 8
        g.drawString(font, shown, textX, nameY, f.color, false)
        var ix = textX + font.width(shown) + 3
        for ((icon, color) in marks) {
            icon.draw(g, ix, nameY - 1, 1, color)
            ix += 11
        }
        bars(g, x + w - 13, nameY, f.ping)
        if (f.nick != null) Theme.big(g, font, h.name, textX.toFloat(), y + 15f, Theme.FAINT, 0.75f, false)
        var ny = y + 24
        for (line in note) {
            g.drawString(font, line, x + 8, ny, Theme.YELLOW, false)
            ny += 10
        }
        g.pose().popPose()
    }

    // ---- the whole card, docked by the open chat

    /** The card open over the chat, if any. */
    private var card: ProfileView? = null

    /** A DM tab's profile in the members list's place: kept while it is the same player's. */
    private var side: ProfileView? = null

    /** Opens [name]'s card by the chat, the chat opened first if it is not; the chat stays usable. */
    @JvmStatic
    fun open(name: String) {
        val mc = Minecraft.getInstance()
        if (Input.screen() !is ChatScreen) Input.open(Game.chatScreen())
        card?.blur()
        card = ProfileView(name, ProfileView.Mode.CARD)
    }

    fun close() {
        card?.blur()
        card = null
    }

    /** The DM tab's view of [name], made once per player. */
    fun side(name: String): ProfileView {
        val s = side
        if (s != null && s.name.equals(name, ignoreCase = true)) return s
        s?.blur()
        return ProfileView(name, ProfileView.Mode.SIDE).also { side = it }
    }

    /** The chat closed: what was typed kept, the card gone. */
    @JvmStatic
    fun closed() {
        close()
        hover = null
        side?.blur()
        side = null
    }

    private val CARD_W = ProfileView.Mode.CARD.width
    private const val GAP = 6

    /** The open card, docked above the chat; else beside it; else over its top right. Screen coordinates. */
    @JvmStatic
    fun render(g: GuiGraphics, font: Font, width: Int, height: Int, mx: Int, my: Int) {
        val c = card ?: return
        val h = c.height(font)
        var x = ChatFrame.x
        var y = ChatFrame.y - GAP - h
        // in the game's look Global's preview is over the chat: beside it
        if (y < 2 || ChatFrame.inGame()) {
            y = (ChatFrame.y + ChatFrame.h - h).coerceIn(2, maxOf(2, height - h - 2))
            x = when {
                // the lists are beside the window
                ChatFrame.snapped() -> {
                    y = ChatFrame.y + 20
                    ChatFrame.x + ChatFrame.w - CARD_W - GAP
                }
                ChatFrame.x + ChatFrame.w + GAP + CARD_W <= width - 2 -> ChatFrame.x + ChatFrame.w + GAP
                ChatFrame.x - GAP - CARD_W >= 2 -> ChatFrame.x - GAP - CARD_W
                else -> {
                    y = ChatFrame.y + 20
                    ChatFrame.x + ChatFrame.w - MembersPanel.width(ChatFrame.w) - CARD_W - GAP
                }
            }
        }
        g.pose().pushPose()
        g.pose().translate(0f, 0f, 400f)
        c.render(g, font, x, y, mx, my, 0, 0)
        g.pose().popPose()
    }

    /** A click, in screen coordinates: on the card, its own; elsewhere the card closes and the click goes on. */
    @JvmStatic
    fun click(mx: Double, my: Double, button: Int): Boolean {
        side?.let { if (!it.contains(mx, my)) it.blur() }
        // the small card: a click opens the whole one
        val small = hover
        if (small != null && hoverRect()?.has(mx, my) == true) {
            hover = null
            if (button == InputConstants.MOUSE_BUTTON_LEFT) open(small.name)
            return true
        }
        val c = card ?: return false
        if (c.contains(mx, my)) return c.click(mx, my, button)
        close()
        return false
    }

    /** Whether a card, the whole one or the small one, lies over a screen point: nothing under it hovered. */
    @JvmStatic
    fun covers(mx: Int, my: Int): Boolean = covers(mx.toDouble(), my.toDouble())

    private fun covers(mx: Double, my: Double): Boolean =
        card?.contains(mx, my) == true || (hover != null && hoverRect()?.has(mx, my) == true)

    /** The wheel over a card: its note scrolls if under it; nothing under a card scrolls. */
    @JvmStatic
    fun scroll(mx: Double, my: Double, delta: Double): Boolean {
        card?.scroll(mx, my, delta)
        return covers(mx, my)
    }

    private fun typing(): ProfileView? = listOfNotNull(card, side).firstOrNull { it.typing() }

    /** A key: the card's field's while one has them; Esc closes the card before the chat. */
    @JvmStatic
    fun key(key: Int, scan: Int, mods: Int): Boolean {
        typing()?.let { return it.key(key, scan, mods) }
        if (key == InputConstants.KEY_ESCAPE && card != null) {
            close()
            return true
        }
        return false
    }

    @JvmStatic
    fun charTyped(codePoint: Int, mods: Int): Boolean = typing()?.char(codePoint, mods) ?: false
}
