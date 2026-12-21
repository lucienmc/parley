package dev.parley.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.pane.Ask
import dev.pane.Input
import dev.pane.PixelIcon
import dev.pane.PopupMenu
import dev.pane.Slots
import dev.pane.Theme
import dev.parley.Parley
import dev.parley.ParleyConfig
import dev.parley.api.Plugins
import dev.parley.chat.ActionBarLines
import dev.parley.chat.Ads
import dev.parley.chat.DmTabs
import dev.parley.chat.Prompts
import dev.parley.compat.Game
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.ChatVisiblity

/**
 * The chat as an app. While playing it stays out of the way: no column beside it, only the faces of who sent
 * DMs you haven't read, just over it. While chatting, a sidebar on its left as Discord's: the server, its
 * channels (Global, the config's tabs, Ads), then the DMs, with faces, online dots and unread counts; the chat
 * moves over for it. Click opens, middle-click closes a player's tab, right-click has the player's settings.
 */
object ChatTabBar {
    private const val ROW = 12
    private const val SECTION = 13

    /** The settings gear's width, at the title's right. */
    private const val GEAR = 16
    private const val FACE = 8
    private const val STAR = "★"
    private const val GLOBAL = "Global"

    /** The sidebar's width while chatting. */
    private const val SIDE = 96

    /** Room left at the screen's bottom for the input line. */
    private const val INPUT = 16

    private fun shown(): Boolean =
        Parley.active() && Minecraft.getInstance().options.chatVisibility().get() != ChatVisiblity.HIDDEN

    /** The sidebar's width, for what goes right of it. */
    fun sideWidth(): Int = if (ChatFrame.inGame()) 0 else SIDE

    private fun chatting(): Boolean = Input.screen() is ChatScreen

    /** How far the chat moves right to make room for the sidebar: only while chatting. */
    @JvmStatic
    fun chatShift(): Int = if (shown() && chatting()) SIDE + 2 else 0

    /** The chat's left edge, and how far its bottom and top are from the screen's bottom. */
    private var chatLeft = 0
    private var chatBottomGap = 40
    private var chatTopGap = 40

    /** Where the chat last drew its lines, which other mods may have moved. */
    @JvmStatic
    fun chatDrawnAt(left: Int, bottomGap: Int, topGap: Int) {
        chatLeft = left
        chatBottomGap = bottomGap
        chatTopGap = topGap
    }

    /** No line drawn: the chat's bottom stays where it was. */
    @JvmStatic
    fun chatEmpty() {
        chatTopGap = chatBottomGap
    }

    /** Where the chat's lines start, as last drawn. */
    fun chatTop(height: Int): Int = height - chatTopGap

    fun chatLeft(): Int = chatLeft

    // ---- while playing: a widget in the screen's bottom left corner

    /**
     * Who wrote you what you haven't read, each with their face, name and how many; then the favorites online, a
     * face each with its green dot; then a teleport request waiting in # Server. Offline favorites are left out: the
     * widget says what is new or who is here. In the bottom left corner, left of the hotbar; see-through while
     * there is nothing new, brighter for a while when a favorite comes or goes.
     */
    fun renderHud(g: GuiGraphics) {
        val mc = Minecraft.getInstance()
        if (Game.hudHidden() || mc.player == null || chatting() || !shown() || !Parley.config.dmWidget) return
        // muted players quietly: not here
        val unread = DmTabs.tabs().filter { it.unread > 0 && !it.isCustom && !DmTabs.isMuted(it.name) }
        val favorites = Parley.config.favorites.filter { f -> unread.none { it.name.equals(f, ignoreCase = true) } }
        val now = System.currentTimeMillis()
        for (name in favorites) {
            val online = DmTabs.isOnline(name)
            val was = lastOnline.put(name, online)
            if (was != null && was != online) changedAt = now
        }
        val here = favorites.filter { DmTabs.isOnline(it) }
        val prompt = Prompts.live().firstOrNull()
        val tp = prompt != null || (DmTabs.server.urgent && DmTabs.server.unread > 0)
        if (unread.isEmpty() && here.isEmpty() && !tp) return
        val font = mc.font
        // left of the hotbar and its offhand slot
        val room = g.guiWidth() / 2 - 91 - 30 - 6
        val y = g.guiHeight() - FACE - 5
        val active = unread.isNotEmpty() || tp || now - changedAt < ACTIVE_MS
        val target = if (active) 1f else IDLE_ALPHA
        fade += (target - fade) * 0.15f
        if (kotlin.math.abs(target - fade) < 0.01f) fade = target

        // what goes in, left to right, as far as there is room: unread first, then the request, then faces
        class Part(val w: Int, val draw: (Int) -> Unit)
        val parts = ArrayList<Part>()
        for (tab in unread) {
            val label = Theme.fit(font, DmTabs.label(tab), 70)
            val bw = badgeWidth(font, tab.unread)
            parts += Part(FACE + 4 + font.width(label) + 3 + bw + 6) { x ->
                Slots.face(g, tab.name, x, y, FACE)
                g.drawString(font, NameColors.text(tab.name, label, null, Theme.TEXT), x + FACE + 4, y, Theme.TEXT, false)
                badge(g, font, tab.unread, x + FACE + 4 + font.width(label) + 3, y)
            }
        }
        if (tp) {
            val text = "⚑ ${prompt?.title ?: "Server"}"
            parts += Part(font.width(text) + 6) { x -> g.drawString(font, text, x, y, prompt?.color ?: Theme.YELLOW, false) }
        }
        for (name in here) {
            parts += Part(FACE + 5) { x ->
                Slots.face(g, name, x, y, FACE)
                onlineDot(g, x + FACE - 2, y + FACE - 2, true)
            }
        }
        var used = 4
        val shown = parts.takeWhile { p -> (used + p.w <= room).also { if (it) used += p.w } }
        if (shown.isEmpty()) return
        val w = used - 2

        Game.blend(true)
        g.setColor(1f, 1f, 1f, fade)
        // the box's edge red while something is unread, yellow for a request
        if (unread.isNotEmpty() || tp) {
            val pulse = (0.5 + 0.5 * kotlin.math.sin(now / 250.0)).toFloat()
            val ring = ((0x50 + 0x90 * pulse).toInt() shl 24) or ((if (unread.isNotEmpty()) Theme.RED else Theme.YELLOW) and 0xFFFFFF)
            g.fill(1, y - 4, 3 + w, y + FACE + 4, ring)
        }
        g.fill(2, y - 3, 2 + w, y + FACE + 3, if (ChatFrame.gameLook()) ChatFrame.gameBack() else Theme.PANEL)
        var x = 6
        for (p in shown) {
            p.draw(x)
            x += p.w
        }
        g.flush()
        g.setColor(1f, 1f, 1f, 1f)
    }

    /** The favorites' last online state, to see one come or go. */
    private val lastOnline = HashMap<String, Boolean>()
    private var changedAt = 0L
    private var fade = 1f

    /** How long a favorite coming or going keeps the widget bright. */
    private const val ACTIVE_MS = 8_000L

    /** The widget's opacity with nothing to tell. */
    private const val IDLE_ALPHA = 0.4f

    // ---- while chatting: the sidebar

    private sealed class Entry(val y: Int, val h: Int)

    /** A heading; with [add], a + at its end that makes a new channel. */
    private class Section(y: Int, val text: String, val add: Boolean = false) : Entry(y, SECTION)

    /** A channel or a player: [tab] null for Global. */
    private class Row(y: Int, val tab: DmTabs.Tab?, val label: String) : Entry(y, ROW)

    private var scroll = 0

    private fun server(): String = Parley.profile().subServer()?.replaceFirstChar { it.uppercase() } ?: (Minecraft.getInstance().currentServer?.ip ?: "Server")

    private fun layout(): List<Entry> {
        val out = ArrayList<Entry>()
        var y = ChatFrame.HEADER + 1 - scroll
        out += Section(y, "CHANNELS", add = true)
        y += SECTION
        out += Row(y, null, GLOBAL)
        y += ROW
        for (tab in DmTabs.channels()) {
            out += Row(y, tab, tab.name)
            y += ROW
        }
        val players = DmTabs.tabs()
        y += 4
        out += Section(y, "DIRECT MESSAGES · ${players.size}")
        y += SECTION
        for (tab in players) {
            out += Row(y, tab, DmTabs.label(tab))
            y += ROW
        }
        return out
    }

    private fun bottom(height: Int) = if (ChatApp.focused()) height else height - INPUT

    /** The layout, scrolled no further than its end. */
    private fun placed(height: Int): List<Entry> {
        val all = layout()
        val end = (all.lastOrNull()?.let { it.y + it.h } ?: 0) + scroll + 4
        val max = maxOf(0, end - bottom(height))
        if (scroll > max) {
            scroll = max
            return layout()
        }
        return all
    }

    private fun at(entries: List<Entry>, height: Int, mx: Double, my: Double): Row? {
        if (mx < 0 || mx >= SIDE || my < ChatFrame.HEADER || my >= bottom(height)) return null
        return entries.firstOrNull { it is Row && my >= it.y && my < it.y + it.h } as Row?
    }

    /** While chatting: the sidebar, a player's name and state on hovering them, and the menu. */
    @JvmStatic
    fun render(g: GuiGraphics, font: Font, height: Int, mx: Int, my: Int) {
        if (!shown()) return
        if (ChatFrame.inGame()) {
            strip(g, font, mx, my)
            return
        }
        val entries = placed(height)
        val bottom = bottom(height)
        val selected = DmTabs.selected()
        val hovered = if (!PopupMenu.isOpen()) at(entries, height, mx.toDouble(), my.toDouble()) else null
        g.pose().pushPose()
        // over the game's chat lines; with the app there are none, and what the chat draws later goes over it
        if (!ChatApp.focused()) g.pose().translate(0f, 0f, 100f)
        g.fill(0, 0, SIDE, bottom, ChatFrame.background())
        g.fill(0, 0, SIDE, bottom, SIDE_SHADE)
        // the stripe in the open channel's color
        g.fill(0, 0, 2, bottom, ChatFrame.color())
        // the server's name and Parley's settings, in the header the columns share; the list scrolls under it
        g.drawString(font, Theme.fit(font, server(), SIDE - 24), 8, 5, Theme.TEXT, false)
        val overGear = mx >= SIDE - GEAR && mx < SIDE && my >= 0 && my < ChatFrame.HEADER - 1
        PixelIcon.SETTINGS.draw(g, SIDE - 13, 4, 1, if (overGear) Theme.TEXT else Theme.FAINT)
        ChatFrame.headerLine(g, 0, SIDE)
        ChatFrame.scissor(g, 0, ChatFrame.HEADER, SIDE, bottom)
        for (e in entries) {
            when (e) {
                is Section -> {
                    Theme.big(g, font, e.text, 6f, e.y + 5f, Theme.FAINT, 0.75f, false)
                    if (e.add) {
                        val over = mx >= SIDE - 14 && mx < SIDE - 2 && my >= e.y + 2 && my < e.y + SECTION
                        g.drawString(font, "+", SIDE - 11, e.y + 3, if (over) Theme.TEXT else Theme.FAINT, false)
                    }
                }
                is Row -> row(g, font, e, e.tab === selected, e === hovered)
            }
        }
        g.disableScissor()
        g.pose().popPose()
        if (hovered != null) tooltip(hovered)?.let { g.renderComponentTooltip(font, it, mx, my) }
    }

    private fun row(g: GuiGraphics, font: Font, row: Row, open: Boolean, hovered: Boolean) {
        val tab = row.tab
        val y = row.y
        // the open tab as Pane's picked row: raised, an edge in the accent
        if (open) {
            g.fill(2, y, SIDE, y + ROW, Theme.RAISED)
            g.fill(2, y, 4, y + ROW, ChatFrame.color())
        } else if (hovered) {
            g.fill(2, y, SIDE, y + ROW, Theme.HOVER)
        }
        val unread = tab != null && tab.unread > 0
        val player = tab != null && !tab.isCustom
        val color = when {
            // a player in the player list's color, open or not: the badge says what is unread
            player -> NameColors.tab(tab!!.name) ?: Theme.MUTED
            open -> Theme.TEXT
            unread && tab !== DmTabs.ads && !DmTabs.isChannel(tab) && (tab !== DmTabs.server || tab.urgent) -> Theme.TEXT
            else -> Theme.MUTED
        }
        // the count on the right: a red badge, or for Spam and Server, which are rarely news, a dim number
        var right = SIDE - 6
        if (tab != null && unread) {
            if (DmTabs.badge(tab)) {
                val w = badgeWidth(font, tab.unread)
                right -= w
                badge(g, font, tab.unread, right, y + 2)
            } else {
                val n = badgeText(tab.unread)
                right -= font.width(n)
                g.drawString(font, n, right, y + 2, Theme.FAINT, false)
            }
            right -= 3
        }
        val textX: Int
        if (player) {
            Slots.face(g, tab!!.name, 6, y + 2, FACE)
            if (Parley.config.dmOnlineDots) onlineDot(g, 6 + FACE - 2, y + FACE, DmTabs.isOnline(tab.name))
            textX = 6 + FACE + 5
        } else {
            // a channel's # in its color, as the stripe of its lines while playing
            g.drawString(font, "#", 7, y + 2, DmTabs.color(tab) ?: Theme.FAINT, false)
            textX = 17
        }
        // a favorite: a small yellow star after the name
        val star = player && DmTabs.isFavorite(tab!!)
        val room = right - textX - if (star) font.width(STAR) + 3 else 0
        val label = Theme.fit(font, row.label, room)
        if (player) {
            g.drawString(font, NameColors.text(tab!!.name, label, null, Theme.MUTED), textX, y + 2, Theme.TEXT, false)
        } else {
            g.drawString(font, label, textX, y + 2, color, false)
        }
        if (star) g.drawString(font, STAR, textX + font.width(label) + 3, y + 2, Theme.GOLD, false)
    }

    /** A 3px dot on the face's corner, outlined: green online, grey not. */
    fun onlineDot(g: GuiGraphics, x: Int, y: Int, online: Boolean) {
        g.fill(x - 1, y - 1, x + 4, y + 4, Theme.CARD)
        g.fill(x, y, x + 3, y + 3, if (online) Theme.GREEN else Theme.FAINT)
    }

    private fun tooltip(row: Row): List<Component>? {
        val tab = row.tab ?: return null
        if (tab === DmTabs.ads) {
            return listOf(
                Component.literal("Spam"),
                Component.literal("Chat said again and again: ${Ads.count()} known").withStyle(ChatFormatting.GRAY),
                Component.literal("Right-click for where spam goes").withStyle(ChatFormatting.DARK_GRAY),
            )
        }
        if (tab.isCustom) return null
        val name = if (DmTabs.nick(tab.name) != null) "${row.label} (${tab.name})" else row.label
        val title = Component.literal(if (DmTabs.isFavorite(tab)) "$name $STAR" else name)
        if (!Parley.config.dmOnlineDots) return listOf(title)
        val state = if (DmTabs.isOnline(tab.name)) {
            Component.literal("● online").withStyle(ChatFormatting.GREEN)
        } else {
            Component.literal("● not in the player list").withStyle(ChatFormatting.GRAY)
        }
        return listOf(title, state)
    }

    /** The wheel over the sidebar scrolls it. True if it was there. */
    @JvmStatic
    fun scroll(height: Int, mx: Double, my: Double, delta: Double): Boolean {
        if (ChatFrame.inGame()) {
            if (!shown() || !onStrip(mx, my)) return false
            stripScroll -= (delta * 24).toInt()
            return true
        }
        if (!shown() || mx >= SIDE || my >= bottom(height)) return false
        scroll = maxOf(0, scroll - (delta * ROW * 2).toInt())
        return true
    }

    private const val BADGE_SCALE = 0.75f
    private const val BADGE_H = 8
    private const val BADGE_RED = Theme.RED

    /** The sides' shade over the panel: darker than the messages, as Pane's nav column. */
    const val SIDE_SHADE = 0x40000000

    private fun badgeText(n: Int) = if (n > 99) "99+" else n.toString()

    /** As wide as its number, never narrower than tall: one digit sits in a round badge. */
    internal fun badgeWidth(font: Font, n: Int): Int = maxOf(BADGE_H, (font.width(badgeText(n)) * BADGE_SCALE).toInt() + 4)

    /** A count as Discord shows it: white on a red pill, its ends rounded. */
    internal fun badge(g: GuiGraphics, font: Font, n: Int, x: Int, y: Int) {
        val w = badgeWidth(font, n)
        g.pose().pushPose()
        g.pose().translate(0f, 0f, 50f)
        g.fill(x + 1, y, x + w - 1, y + BADGE_H, BADGE_RED)
        g.fill(x, y + 1, x + w, y + BADGE_H - 1, BADGE_RED)
        val text = badgeText(n)
        val tw = font.width(text) * BADGE_SCALE
        g.pose().translate(x + (w - tw) / 2f + 0.25f, y + 1.25f, 0f)
        g.pose().scale(BADGE_SCALE, BADGE_SCALE, 1f)
        g.drawString(font, text, 0, 0, Theme.TEXT, false)
        g.pose().popPose()
    }

    /** A click on the column, or on its menu while open. True if it was theirs. */
    @JvmStatic
    fun click(font: Font, height: Int, mx: Double, my: Double, button: Int): Boolean {
        if (ChatFrame.inGame()) return shown() && stripClick(mx, my, button)
        if (!shown() || mx >= SIDE || my >= bottom(height)) return false
        // in the sidebar: never a click on what is under it
        val entries = placed(height)
        // the header: the gear by the server's name opens Parley's settings
        if (my < ChatFrame.HEADER) {
            if (mx >= SIDE - GEAR && button == InputConstants.MOUSE_BUTTON_LEFT) Input.open(Parley.settings(Input.screen()))
            return true
        }
        // the + by CHANNELS: a new one
        val section = entries.firstOrNull { it is Section && it.add && my >= it.y && my < it.y + it.h }
        if (section != null && mx >= SIDE - 14 && button == InputConstants.MOUSE_BUTTON_LEFT) {
            Input.screen()?.let { Input.open(ChannelScreen(it, null)) }
            return true
        }
        val row = at(entries, height, mx, my) ?: return true
        press(row.tab, mx, my, button)
        return true
    }

    /** A click on a channel or a player, in the sidebar or the strip. */
    private fun press(tab: DmTabs.Tab?, mx: Double, my: Double, button: Int) {
        when (button) {
            InputConstants.MOUSE_BUTTON_LEFT -> DmTabs.select(tab)
            InputConstants.MOUSE_BUTTON_MIDDLE -> if (tab != null) DmTabs.close(tab)
            InputConstants.MOUSE_BUTTON_RIGHT -> PopupMenu.open(tab?.let { DmTabs.label(it) } ?: GLOBAL, items(tab), mx.toInt() + ChatFrame.x, my.toInt() + ChatFrame.y)
        }
    }

    // ---- the game's look: the channels and players as tabs in a strip over the chat's lines

    /** A tab in the strip, from [x] on, [w] wide; [row] what it opens. */
    private class StripTab(val row: Row, val x: Int, val w: Int)

    private const val TAB_TOP = 2
    private const val TAB_PAD = 6
    private const val STRIP_ICON = 15

    /** The strip's scroll, for more tabs than fit, and the open tab and its place when it was last scrolled to. */
    private var stripScroll = 0
    private var stripShown: Any? = Unit

    private fun onStrip(mx: Double, my: Double) = mx >= 0 && mx < ChatFrame.w && my >= 0 && my < ChatFrame.HEADER

    /** Where the tabs end: the search and the gear are right of it, and the search's box while it is used. */
    private fun stripRight(): Int = ChatApp.searchLeft(ChatFrame.w - STRIP_ICON) - (if (ChatApp.searchShown()) 4 else STRIP_ICON)

    private fun stripTabs(font: Font): List<StripTab> {
        val out = ArrayList<StripTab>()
        var x = 0
        for (row in layout().filterIsInstance<Row>()) {
            val tab = row.tab
            // the open one by its name, the others by their icon alone: the chat is narrow
            val open = tab === DmTabs.selected()
            val icon = stripIconWidth(font, tab)
            val name = if (open) font.width(Theme.fit(font, row.label, TAB_LABEL)) + 4 else 0
            val count = if (tab != null && tab.unread > 0) font.width(badgeText(tab.unread)) + 4 else 0
            val w = TAB_PAD * 2 + icon + name + count
            out += StripTab(row, x, w)
            x += w + 1
        }
        // the open one in view, again when it or the room for it moves; else the wheel can take it out
        val room = stripRight()
        val selected = DmTabs.selected()
        val open = out.firstOrNull { it.row.tab === selected }
        val key = listOf(selected, open?.x, open?.w, room)
        if (stripShown != key) {
            stripShown = key
            open?.let { stripScroll = stripScroll.coerceIn(minOf(it.x, maxOf(0, it.x + it.w - room)), it.x) }
        }
        stripScroll = stripScroll.coerceIn(0, maxOf(0, x - 1 - room))
        return out.map { StripTab(it.row, it.x - stripScroll, it.w) }
    }

    private const val TAB_LABEL = 80

    /** A built-in channel's icon in the strip; null for one that has a letter, or a player, who has a face. */
    private fun stripIcon(tab: DmTabs.Tab?): PixelIcon? = when {
        tab == null -> PixelIcon.CHAT
        tab === DmTabs.server -> PixelIcon.SERVERS
        tab === DmTabs.ads -> PixelIcon.FILTER
        else -> null
    }

    /** A channel's letter: the one its settings give it, else its name's first. */
    private fun letter(tab: DmTabs.Tab): String = tab.custom?.short?.ifBlank { null } ?: tab.name.take(1).uppercase()

    private fun stripIconWidth(font: Font, tab: DmTabs.Tab?): Int = when {
        stripIcon(tab) != null -> 9
        tab!!.isCustom -> font.width(letter(tab))
        else -> FACE
    }

    /** What an icon stands for, on hovering it. */
    private fun stripTooltip(row: Row): List<Component> = tooltip(row) ?: listOf(Component.literal(row.label))

    private fun stripAt(tabs: List<StripTab>, mx: Double, my: Double): StripTab? =
        if (my < TAB_TOP || !onStrip(mx, my) || mx >= stripRight()) null else tabs.firstOrNull { mx >= it.x && mx < it.x + it.w }

    private fun strip(g: GuiGraphics, font: Font, mx: Int, my: Int) {
        val tabs = stripTabs(font)
        val hovered = if (PopupMenu.isOpen()) null else stripAt(tabs, mx.toDouble(), my.toDouble())
        val bottom = ChatFrame.HEADER
        ChatFrame.scissor(g, 0, 0, stripRight(), bottom)
        for (t in tabs) {
            val tab = t.row.tab
            val open = tab === DmTabs.selected()
            // the open tab is one with the lines under it, a line in its channel's color on top; the others are fainter
            g.fill(t.x, TAB_TOP, t.x + t.w, bottom, ChatFrame.gameBack(if (open) 1.0 else 0.6))
            if (open) g.fill(t.x, TAB_TOP - 1, t.x + t.w, TAB_TOP, if (tab == null) DmTabs.color(null) ?: Theme.TEXT else ChatFrame.color())
            var x = t.x + TAB_PAD
            val lit = t === hovered
            val icon = stripIcon(tab)
            if (icon != null) {
                icon.draw(g, x, TAB_TOP + 4, 1, if (lit) Theme.LIT else DmTabs.color(tab) ?: if (open) Theme.TEXT else Theme.MUTED)
            } else if (tab!!.isCustom) {
                g.drawString(font, letter(tab), x, TAB_TOP + 4, if (lit) Theme.LIT else DmTabs.color(tab) ?: Theme.MUTED, true)
            } else {
                Slots.face(g, tab.name, x, TAB_TOP + 4, FACE)
                if (Parley.config.dmOnlineDots && DmTabs.isOnline(tab.name)) onlineDot(g, x + FACE - 2, TAB_TOP + 4 + FACE - 2, true)
            }
            x += stripIconWidth(font, tab) + 4
            if (open) {
                val label = Theme.fit(font, t.row.label, TAB_LABEL)
                g.drawString(font, label, x, TAB_TOP + 4, if (lit) Theme.LIT else Theme.TEXT, true)
                x += font.width(label) + 4
            }
            if (tab != null && tab.unread > 0) {
                g.drawString(font, badgeText(tab.unread), x, TAB_TOP + 4, if (DmTabs.badge(tab)) Theme.YELLOW else Theme.FAINT, true)
            }
        }
        g.disableScissor()
        // the search, unless its box is there, and Parley's settings
        val gear = ChatFrame.w - STRIP_ICON
        fun icon(icon: PixelIcon, x: Int) {
            val over = onStrip(mx.toDouble(), my.toDouble()) && mx >= x && mx < x + STRIP_ICON
            icon.draw(g, x + 3, TAB_TOP + 4, 1, if (over) Theme.LIT else Theme.MUTED)
        }
        g.fill(if (ChatApp.searchShown()) gear else gear - STRIP_ICON, TAB_TOP, ChatFrame.w, bottom, ChatFrame.gameBack(0.6))
        if (!ChatApp.searchShown()) icon(PixelIcon.SEARCH, gear - STRIP_ICON)
        icon(PixelIcon.SETTINGS, gear)
        if (hovered != null) g.renderComponentTooltip(font, stripTooltip(hovered.row), mx, my)
    }

    private fun stripClick(mx: Double, my: Double, button: Int): Boolean {
        if (!onStrip(mx, my)) return false
        val gear = ChatFrame.w - STRIP_ICON
        val left = button == InputConstants.MOUSE_BUTTON_LEFT
        when {
            mx >= gear -> if (left) Input.open(Parley.settings(Input.screen()))
            !ChatApp.searchShown() && mx >= gear - STRIP_ICON -> if (left) ChatApp.focusSearch(true)
            else -> stripAt(stripTabs(Minecraft.getInstance().font), mx, my)?.let { press(it.row.tab, mx, my, button) }
        }
        return true
    }

    // ---- the right-click menu

    private fun items(tab: DmTabs.Tab?): List<PopupMenu.Item> {
        val mc = Minecraft.getInstance()
        val screen = Input.screen()
        val serverToggle = PopupMenu.Item("Server messages in # Server", "#", checked = Parley.config.serverChannel) {
            Parley.config.serverChannel = !Parley.config.serverChannel
            Parley.config.save()
            if (!Parley.config.serverChannel && DmTabs.selected() === DmTabs.server) DmTabs.select(null)
            mc.gui.chat.rescaleChat()
        }
        // the lines sent to the action bar, ticked, in a menu of their own: untick one to have it in the chat again
        val actionBar = PopupMenu.sub(
            "Action bar lines",
            "▭",
            Parley.config.actionBarLines.toList().map { regex ->
                PopupMenu.Item(ActionBarLines.readable(regex), "▭", checked = true) {
                    ActionBarLines.remove(regex)
                    ChatApp.relayout()
                }
            },
        )
        if (tab == null) {
            return listOfNotNull(
                PopupMenu.Item("Edit Global…", "⚙") { screen?.let { Input.open(ChannelScreen(it, null, global = true)) } },
                serverToggle,
                actionBar,
                PopupMenu.separator(),
                PopupMenu.Item("Parley settings…", "⚙") { Input.open(Parley.settings(screen)) },
            )
        }
        if (tab === DmTabs.server) {
            val badge = PopupMenu.Item("Unread badge", "●", checked = Parley.config.serverBadge) {
                Parley.config.serverBadge = !Parley.config.serverBadge
                Parley.config.save()
            }
            return listOf(serverToggle, badge) + Plugins.serverItems() + listOfNotNull(actionBar)
        }
        if (DmTabs.isChannel(tab)) return DmTabs.channelMenu(tab)
        if (tab === DmTabs.ads) {
            fun mode(label: String, mode: ParleyConfig.AdsMode) = PopupMenu.Item(label, "⚠", checked = Parley.config.ads == mode) {
                Parley.config.ads = mode
                Parley.config.save()
                mc.gui.chat.rescaleChat()
            }
            return listOf(
                mode("Spam in this channel", ParleyConfig.AdsMode.CHANNEL),
                mode("Hide spam", ParleyConfig.AdsMode.HIDE),
                mode("Leave spam in chat", ParleyConfig.AdsMode.OFF),
                PopupMenu.Item("Unread badge", "●", checked = Parley.config.spamBadge) {
                    Parley.config.spamBadge = !Parley.config.spamBadge
                    Parley.config.save()
                },
            )
        }
        if (tab.isCustom) {
            val own = tab.custom!!
            return listOf(
                PopupMenu.Item("Edit channel…", "⚙") { screen?.let { Input.open(ChannelScreen(it, own)) } },
                PopupMenu.Item("Unread badge", "●", checked = own.badge) {
                    Parley.config.chatTabs.firstOrNull { it.name == own.name }?.let { it.badge = !it.badge }
                    Parley.config.save()
                    DmTabs.reload(Parley.config)
                },
                PopupMenu.Item("Delete channel", "✖", danger = true) {
                    Ask.confirm("Delete #${own.name}?", "Its settings are gone; its lines stay in Global.", "Delete") {
                        Parley.config.chatTabs.removeIf { it.name == own.name }
                        Parley.config.save()
                        DmTabs.reload(Parley.config)
                    }
                },
            )
        }
        val alerts = PlayerMenu.alerts(tab.name)
        return listOfNotNull(
            PlayerMenu.profile(tab.name),
            PlayerMenu.favorite(tab.name),
            PopupMenu.sub("Notifications", "⚑", alerts),
            PlayerMenu.mute(tab.name),
            *PlayerMenu.extras(tab.name),
            PopupMenu.separator(),
            PopupMenu.Item("Close tab", "✖", danger = true) { DmTabs.close(tab) },
        )
    }

    /** At the input's right end, how long what is typed is, of what it may be: yellow near, red over. */
    @JvmStatic
    fun renderCounter(g: GuiGraphics, font: Font, input: EditBox, width: Int) {
        val typed = input.value
        if (typed.isEmpty()) return
        val max = if (Parley.active()) DmTabs.room(typed) else MAX_CHAT
        val n = typed.length
        val color = when {
            n > max -> Theme.RED
            n >= max * 0.8 -> Theme.YELLOW
            else -> Theme.FAINT
        }
        val text = "$n/$max"
        val inField = ChatApp.ownInput()
        val x = (if (inField) ChatApp.fieldRight(width) else width - 4) - font.width(text)
        g.pose().pushPose()
        g.pose().translate(0f, 0f, 200f)
        if (!inField) g.fill(x - 3, input.y - 2, width - 2, input.y + 10, Theme.PANEL)
        g.drawString(font, text, x, input.y, color, false)
        g.pose().popPose()
    }

    private const val MAX_CHAT = 256

    /** In the empty input line, who what is typed goes to. */
    @JvmStatic
    fun renderHint(g: GuiGraphics, font: Font, input: EditBox) {
        if (input.value.isNotEmpty() || !Parley.active()) return
        val tab = DmTabs.selected()
        val hint = when {
            tab == null -> "Message #$GLOBAL"
            // what is typed there goes to the chat channel you are in
            tab === DmTabs.server || tab === DmTabs.ads || DmTabs.isChannel(tab) -> "Message"
            tab.isCustom -> "Message #${tab.name}"
            else -> "Message @${DmTabs.label(tab)}"
        }
        // the game's look has no header to say where we are: the channel's color does
        val color = if (tab != null && ChatFrame.inGame()) ChatFrame.color() else Theme.FAINT
        g.drawString(font, Theme.fit(font, hint, input.width), input.x, input.y, color, ChatFrame.inGame())
    }
}
