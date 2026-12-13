package dev.parley.ui

import com.mojang.blaze3d.systems.RenderSystem
import dev.pane.FlatField
import dev.pane.PopupMenu
import dev.pane.Slots
import dev.pane.Theme
import dev.parley.Parley
import dev.parley.chat.DmTabs
import dev.parley.chat.Players
import dev.parley.chat.Vibes
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.network.chat.Component
import net.minecraft.util.Mth
import net.minecraft.world.scores.PlayerTeam
import org.lwjgl.glfw.GLFW

/**
 * While chatting, the players on the chat's right, as Discord's members list: favorites, then each rank as its
 * own group, in the order the server sorts its player list (by team), then who is offline, dimmed: favorites,
 * players with a tab open, and whoever left lately. Names in the player list's colors, faces, ping. A box at
 * the top finds a player. Hover one for their card in small, click for the whole card, right-click for more. Each
 * group folds by its heading, and is tinted in its rank's color; the list folds to faces by its corner button, or
 * where the screen is too narrow for names. A bar on its right edge scrolls it. In a DM tab, the other player's
 * profile takes its place ([ProfileView]), as Discord's.
 */
object MembersPanel {
    private const val WIDE = 110

    /** A DM tab's profile, where there is room. */
    private val PROFILE = ProfileView.Mode.SIDE.width
    private const val NARROW = 14
    private const val ROW = 12
    private const val SECTION = 13
    private const val FACE = 8

    /** The find box over the list, while wide. */
    private const val TOP = 18

    /** Room left at the screen's bottom for the input line, without the chat app. */
    private const val INPUT = 16
    private const val FAVORITES = "FAVORITES"
    private const val NO_RANK = "PLAYERS"
    private const val OFFLINE = "OFFLINE"

    /** [info] null while offline; [group] is its heading; [order] sorts the groups. */
    private class Member(val info: PlayerInfo?, val name: String, val favorite: Boolean, val group: String, val order: String) {
        val online get() = info != null
    }

    private sealed class Entry(val y: Int, val h: Int)

    /** A group's heading; [bottom] where its rows end, [color] its rank's. */
    private class Section(y: Int, val group: String, val count: Int, val color: Int?) : Entry(y, SECTION) {
        var bottom = y + SECTION
        val folded get() = group in Parley.config.membersFolded
    }

    private class Row(y: Int, val member: Member) : Entry(y, ROW)

    private var scroll = 0

    /** The find box: made with the chat, its keys given by the chat app. */
    private var find: FlatField? = null

    private fun shown(): Boolean =
        Parley.config.membersList && Parley.active() && Minecraft.getInstance().connection != null

    /** As wide as the room right of the chat allows: names, faces only, or nothing. */
    @JvmStatic
    fun width(screen: Int): Int {
        if (!shown()) return 0
        val chat = Minecraft.getInstance().gui.chat
        // the chat app's pane keeps a readable width; the game's chat its own
        val chatRight = if (ChatApp.focused()) ChatTabBar.sideWidth() + 240 else ChatTabBar.chatShift() + 8 + Mth.ceil(chat.width * chat.scale)
        val room = screen - chatRight - 4
        return when {
            dmTab() != null && room >= PROFILE && !Parley.config.membersNarrow -> PROFILE
            room >= WIDE && !Parley.config.membersNarrow -> WIDE
            room >= NARROW -> NARROW
            else -> 0
        }
    }

    /** The DM tab open, whose player's profile is shown in the list's place; null in a channel. */
    private fun dmTab(): DmTabs.Tab? = DmTabs.selected()?.takeIf { !it.isCustom && it.channel == null }

    /** The chat opened: an empty find box. */
    fun opened() {
        val box = FlatField(Minecraft.getInstance().font, 0, 0, WIDE, 12, "Find player")
        box.clearable = true
        box.setMaxLength(32)
        box.setResponder { scroll = 0 }
        find = box
    }

    fun closed() {
        find = null
        scroll = 0
        dragging = false
    }

    // ---- the scroll bar on the right edge: dragged, or clicked to jump

    /** Where the bar was drawn: the column's top and bottom, and how tall the content is. */
    private var barTop = 0
    private var barBottom = 0
    private var content = 0
    private var dragging = false

    /** The thumb's top and height, or null when it all fits. */
    private fun thumb(): IntArray? {
        val visible = barBottom - barTop
        if (content <= visible || visible <= 0) return null
        val h = maxOf(10, visible * visible / content)
        val at = barTop + ((visible - h).toLong() * scroll / (content - visible)).toInt().coerceIn(0, visible - h)
        return intArrayOf(at, h)
    }

    private fun scrollTo(my: Double) {
        val (_, h) = thumb() ?: return
        val visible = barBottom - barTop
        scroll = ((my - barTop - h / 2.0) * (content - visible) / (visible - h)).toInt().coerceIn(0, content - visible)
    }

    private fun bar(g: GuiGraphics, x1: Int, mx: Int, my: Int) {
        // still held: the drag goes on
        if (dragging) {
            val win = Minecraft.getInstance().window.window
            if (GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS) scrollTo(my.toDouble()) else dragging = false
        }
        val (at, h) = thumb() ?: return
        val over = dragging || mx in x1 - BAR_HIT until x1 && my in barTop until barBottom
        g.fill(x1 - 3, at, x1 - 1, at + h, if (over) Theme.MUTED else Theme.alpha(Theme.FAINT, 0x90))
    }

    /** A press on the bar: the thumb follows the mouse while held. */
    private fun barClick(x1: Int, mx: Double, my: Double): Boolean {
        if (thumb() == null || mx < x1 - BAR_HIT || mx >= x1 || my < barTop || my >= barBottom) return false
        dragging = true
        scrollTo(my)
        return true
    }

    private const val BAR_HIT = 5

    private fun members(): List<Member> {
        val mc = Minecraft.getInstance()
        val me = mc.user.name
        val players = mc.connection?.listedOnlinePlayers ?: return emptyList()
        val online = players.filter { !it.profile.name.equals(me, ignoreCase = true) }
            .map { info ->
                val name = info.profile.name
                val favorite = DmTabs.isFavorite(name)
                val rank = rankOf(ChatFormatting.stripFormatting(shown(info).string) ?: "", name)
                val group = if (favorite) FAVORITES else rank?.uppercase() ?: NO_RANK
                val order = when {
                    favorite -> "0"
                    rank == null -> "2"
                    else -> "1" + (info.team?.name ?: "") + "\u0000" + group
                }
                Member(info, name, favorite, group, order)
            }
        val offline = Players.offline().map { Member(null, it, DmTabs.isFavorite(it), OFFLINE, "3") }
        val q = find?.value?.trim().orEmpty()
        return (online + offline)
            .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) || DmTabs.nick(it.name)?.contains(q, ignoreCase = true) == true }
            .sortedWith(compareBy({ it.order }, { !it.favorite }, { it.name.lowercase() }))
    }

    /** The name as the player list shows it, the team's prefix and all. */
    private fun shown(info: PlayerInfo): Component =
        info.tabListDisplayName ?: PlayerTeam.formatNameForTeam(info.team, Component.literal(info.profile.name))

    private val SEPARATORS = Regex("""[\[\]()|»>:\-]""")
    private val SPACES = Regex("""\s+""")

    /** "[VIP] Bob" → VIP: what comes before the name, without brackets or separators; null for none. */
    internal fun rankOf(shown: String, name: String): String? {
        val at = shown.indexOf(name, ignoreCase = true)
        val before = when {
            at >= 0 -> shown.substring(0, at)
            // a nick hides the name: all but its last word
            ' ' in shown.trim() -> shown.trim().substringBeforeLast(' ')
            else -> ""
        }
        return before.replace(SEPARATORS, " ").trim().replace(SPACES, " ").ifEmpty { null }
    }

    /** Narrow, a button to widen it sits at the top. */
    private fun top(wide: Boolean) = if (wide) TOP else 12

    private fun layout(wide: Boolean): List<Entry> {
        val out = ArrayList<Entry>()
        var y = top(wide) + 2 - scroll
        var group: String? = null
        var section: Section? = null
        val members = members()
        val counts = members.groupingBy { it.group }.eachCount()
        for (m in members) {
            if (m.group != group) {
                section?.bottom = y
                if (group != null) y += 3
                group = m.group
                if (wide) {
                    section = Section(y, m.group, counts[m.group] ?: 0, groupColor(m))
                    out += section
                    y += SECTION
                }
            }
            if (section?.folded == true) continue
            out += Row(y, m)
            y += ROW
        }
        section?.bottom = y
        return out
    }

    /** A group's color: favorites' gold, a rank's as its first member's name shows it; none offline. */
    private fun groupColor(m: Member): Int? = when {
        m.favorite -> Theme.SKYNET
        m.info == null -> null
        else -> NameColors.listColors(shown(m.info), m.name)?.first()
    }

    private fun bottom(height: Int) = if (ChatApp.focused()) height else height - INPUT

    private fun placed(wide: Boolean, height: Int): List<Entry> {
        val all = layout(wide)
        val end = (all.lastOrNull()?.let { it.y + it.h } ?: 0) + scroll + 4
        val max = maxOf(0, end - bottom(height))
        if (scroll > max) {
            scroll = max
            return layout(wide)
        }
        return all
    }

    private fun at(entries: List<Entry>, x: Int, wide: Boolean, height: Int, mx: Double, my: Double): Row? {
        if (mx < x || my < top(wide) || my >= bottom(height)) return null
        return entries.firstOrNull { it is Row && my >= it.y && my < it.y + it.h } as Row?
    }

    private fun sectionAt(entries: List<Entry>, x: Int, wide: Boolean, height: Int, mx: Double, my: Double): Section? {
        if (mx < x || my < top(wide) || my >= bottom(height)) return null
        return entries.firstOrNull { it is Section && my >= it.y && my < it.y + it.h } as Section?
    }

    /** The corner button that folds the list to faces, or back. */
    private fun foldButton(x: Int, w: Int, wide: Boolean): IntArray = if (wide) intArrayOf(x + w - 13, 3, x + w - 3, TOP - 3) else intArrayOf(x + 1, 1, x + w - 1, 11)

    /** Who the mouse is on, and since when: their small card after a moment. */
    private var hoverName: String? = null
    private var hoverSince = 0L
    private const val CARD_MS = 250L

    /** The find box's place, at the list's top. */
    private fun findBox(x: Int, w: Int): IntArray = intArrayOf(x + 4, 3, x + w - 16, TOP - 3)

    @JvmStatic
    fun render(g: GuiGraphics, font: Font, width: Int, height: Int, mx: Int, my: Int) {
        val w = width(width)
        if (w == 0) return
        val wide = w == WIDE
        val x = width - w
        val bottom = bottom(height)
        val dm = dmTab()
        if (dm != null) {
            profile(g, font, dm, x, w, width, bottom, mx, my)
            return
        }
        val entries = placed(wide, height)
        val hovered = if (PopupMenu.isOpen() || UserCards.covers(mx + ChatFrame.x, my + ChatFrame.y)) null else at(entries, x, wide, height, mx.toDouble(), my.toDouble())
        g.pose().pushPose()
        if (!ChatApp.focused()) g.pose().translate(0f, 0f, 100f)
        g.fill(x, 0, width, bottom, ChatFrame.background())
        g.fill(x, 0, width, bottom, ChatTabBar.SIDE_SHADE)
        foldButton(g, font, x, w, wide, mx, my)
        val box = find
        if (wide && box != null) {
            val (bx0, by0, bx1, by1) = findBox(x, w)
            box.place(bx0, by0, bx1 - bx0, by1 - by0)
            box.render(g, mx, my, 0f)
        }
        ChatFrame.scissor(g, x, top(wide), width, bottom)
        // each group tinted in its rank's color
        if (Parley.config.membersTint) {
            for (e in entries) if (e is Section && e.color != null) g.fill(x, e.y, width, e.bottom, Theme.alpha(e.color, 0x16))
        }
        for (e in entries) {
            when (e) {
                is Section -> {
                    val over = !PopupMenu.isOpen() && mx >= x && my >= e.y && my < e.y + e.h
                    val text = (if (e.folded) "▸ " else "▾ ") + "${e.group} · ${e.count}"
                    Theme.big(g, font, text, x + 5f, e.y + 5f, if (over) Theme.MUTED else Theme.FAINT, 0.75f, false)
                }
                is Row -> row(g, font, e, x, w, e === hovered)
            }
        }
        if (entries.isEmpty() && box?.value?.isNotEmpty() == true) g.drawString(font, "Nobody", x + 6, top(wide) + 4, Theme.FAINT, false)
        g.disableScissor()
        barTop = top(wide)
        barBottom = bottom
        content = (entries.lastOrNull()?.let { it.y + it.h } ?: 0) + scroll + 4 - barTop
        bar(g, width, mx, my)
        g.pose().popPose()
        // their small card, once the mouse stays on them
        val name = hovered?.member?.name
        if (name != hoverName) {
            hoverName = name
            hoverSince = System.currentTimeMillis()
        }
        if (name != null && System.currentTimeMillis() - hoverSince >= CARD_MS) UserCards.compact(g, font, name, x, my)
    }

    /** A DM tab: the player's profile from the top, scrolled as the list is; folded, their face. */
    private fun profile(g: GuiGraphics, font: Font, tab: DmTabs.Tab, x: Int, w: Int, width: Int, bottom: Int, mx: Int, my: Int) {
        g.pose().pushPose()
        if (!ChatApp.focused()) g.pose().translate(0f, 0f, 100f)
        g.fill(x, 0, width, bottom, ChatFrame.background())
        g.fill(x, 0, width, bottom, ChatTabBar.SIDE_SHADE)
        if (w == PROFILE) {
            val view = UserCards.side(tab.name)
            val h = view.height(font)
            barTop = 0
            barBottom = bottom
            content = h
            scroll = scroll.coerceIn(0, maxOf(0, h - bottom))
            ChatFrame.scissor(g, x, 0, width, bottom)
            view.render(g, font, x, -scroll, mx, my, ChatFrame.x, ChatFrame.y)
            g.disableScissor()
            bar(g, width, mx, my)
        } else {
            Slots.face(g, tab.name, x + 3, 14, FACE)
        }
        foldButton(g, font, x, w, w == PROFILE, mx, my)
        g.pose().popPose()
    }

    /** The corner button: » folds the column, « opens it again. */
    private fun foldButton(g: GuiGraphics, font: Font, x: Int, w: Int, wide: Boolean, mx: Int, my: Int) {
        val (fx0, fy0, fx1, fy1) = foldButton(x, w, wide)
        val over = mx in fx0 until fx1 && my in fy0 until fy1
        if (over) g.fill(fx0, fy0, fx1, fy1, Theme.HOVER)
        val mark = if (wide) "»" else "«"
        g.drawString(font, mark, (fx0 + fx1 - font.width(mark)) / 2 + 1, (fy0 + fy1 - 8) / 2, if (over) Theme.TEXT else Theme.FAINT, false)
    }

    private fun row(g: GuiGraphics, font: Font, row: Row, x: Int, w: Int, hovered: Boolean) {
        val m = row.member
        val y = row.y
        if (hovered) g.fill(x, y, x + w, y + ROW, Theme.HOVER)
        // offline: dimmed, as Discord's
        if (!m.online) {
            RenderSystem.enableBlend()
            g.setColor(1f, 1f, 1f, 0.4f)
        }
        Slots.face(g, m.name, x + 3, y + 2, FACE)
        g.setColor(1f, 1f, 1f, 1f)
        if (w < WIDE) return
        val tab = DmTabs.playerTab(m.name)
        val unread = tab != null && tab.unread > 0
        // as the player list colors them, or did last
        // as the player list colors them, or did last: a gradient letter by letter; dimmed while offline
        val colors = m.info?.let { NameColors.listColors(shown(it), m.name) } ?: Players.colors(m.name)
        val ping = if (m.online) ping(m.info!!.latency) else null
        val pingW = (ping?.let { font.width(it.first) * PING_SCALE }?.toInt() ?: 0) + if (unread) 6 else 0
        if (unread) g.fill(x + w - 5 - pingW, y + 4, x + w - 2 - pingW, y + 7, Theme.TIME)
        val textX = x + 3 + FACE + 4
        val label = DmTabs.nick(m.name) ?: m.name
        val vibe = Vibes.get(m.name)
        val vibeW = vibe?.let { font.width(it.mark) + 3 } ?: 0
        val fitted = Theme.fit(font, label, x + w - 5 - pingW - 3 - textX - vibeW)
        if (vibe != null) {
            g.drawString(font, vibe.mark, textX + font.width(fitted) + 3, y + 2, if (m.online) vibe.color else Theme.alpha(vibe.color, 0x70), false)
        }
        if (m.online) {
            g.drawString(font, NameColors.text(m.name, fitted, null, colors?.first() ?: Theme.TEXT), textX, y + 2, Theme.TEXT, false)
        } else {
            g.drawString(font, fitted, textX, y + 2, Theme.alpha(colors?.first() ?: Theme.TEXT, 0x70), false)
        }
        if (ping != null) {
            g.pose().pushPose()
            g.pose().translate(x + w - 5f - pingW + (if (unread) 6 else 0), y + 4f, 0f)
            g.pose().scale(PING_SCALE, PING_SCALE, 1f)
            g.drawString(font, ping.first, 0, 0, ping.second, false)
            g.pose().popPose()
        }
    }

    private const val PING_SCALE = 0.5f

    private fun ping(ms: Int): Pair<String, Int> = when {
        ms <= 0 -> "?" to Theme.FAINT
        ms < 80 -> "$ms" to Theme.MONEY
        ms < 150 -> "$ms" to Theme.TIME
        ms < 300 -> "$ms" to Theme.WARN
        else -> "${minOf(ms, 9999)}" to Theme.ARENA
    }

    /** A click on a member opens their card; on a heading folds its group; on the find box, it takes the keys. True if it was on the list. */
    @JvmStatic
    fun click(width: Int, height: Int, mx: Double, my: Double, button: Int): Boolean {
        val w = width(width)
        if (w == 0 || mx < width - w || my >= bottom(height)) return false
        val wide = w >= WIDE
        val (fx0, fy0, fx1, fy1) = foldButton(width - w, w, wide)
        if (mx >= fx0 && mx < fx1 && my >= fy0 && my < fy1) {
            Parley.config.membersNarrow = wide
            Parley.config.save()
            return true
        }
        if (barClick(width, mx, my)) return true
        dmTab()?.let { tab ->
            if (w == PROFILE) UserCards.side(tab.name).click(mx + ChatFrame.x, my + ChatFrame.y, button)
            return true
        }
        val box = find
        if (wide && box != null && my < TOP) {
            val (bx0, by0, bx1, by1) = findBox(width - w, w)
            if (mx >= bx0 && mx < bx1 && my >= by0 && my < by1) {
                ChatApp.focusBox(box)
                box.mouseClicked(mx, my, button)
            }
            return true
        }
        val entries = placed(wide, height)
        sectionAt(entries, width - w, wide, height, mx, my)?.let { s ->
            val folded = Parley.config.membersFolded
            if (!folded.remove(s.group)) folded += s.group
            Parley.config.save()
            return true
        }
        val row = at(entries, width - w, wide, height, mx, my) ?: return true
        val name = row.member.name
        when (button) {
            GLFW.GLFW_MOUSE_BUTTON_LEFT -> UserCards.open(name)
            GLFW.GLFW_MOUSE_BUTTON_RIGHT -> PopupMenu.open(DmTabs.nick(name) ?: name, menu(name), mx.toInt() + ChatFrame.x, my.toInt() + ChatFrame.y)
        }
        return true
    }

    private fun menu(name: String): List<PopupMenu.Item> = listOf(
        PlayerMenu.profile(name),
        PlayerMenu.dm(name),
        PlayerMenu.copyName(name),
        PopupMenu.separator(),
        PlayerMenu.favorite(name),
        PlayerMenu.mute(name),
        *PlayerMenu.extras(name),
    )

    @JvmStatic
    fun scroll(width: Int, height: Int, mx: Double, my: Double, delta: Double): Boolean {
        val w = width(width)
        if (w == 0 || mx < width - w || my >= bottom(height)) return false
        scroll = maxOf(0, scroll - (delta * ROW * 2).toInt())
        return true
    }
}
