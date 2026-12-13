package dev.parley.ui

import dev.pane.Ask
import dev.pane.PixelIcon
import dev.pane.PopupMenu
import dev.pane.Slots
import dev.pane.Theme
import dev.parley.Parley
import dev.parley.ParleyConfig
import dev.parley.chat.ActionBarLines
import dev.parley.chat.Ads
import dev.parley.chat.DmAlerts
import dev.parley.chat.DmTabs
import dev.parley.chat.Prompts
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.ChatVisiblity
import org.lwjgl.glfw.GLFW

/**
 * The chat as an app. While playing it stays out of the way: no column beside it, only the faces of who sent
 * DMs you haven't read, just over it. While chatting, a sidebar on its left as Discord's: the server, its
 * channels (Global, the config's tabs, Ads), then the DMs, with faces, online dots and unread counts; the chat
 * moves over for it. Click opens, middle-click closes a player's tab, right-click has the player's settings.
 */
object ChatTabBar {
    private const val ROW = 12
    private const val SECTION = 13
    private const val TITLE = 16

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
    fun sideWidth(): Int = SIDE

    private fun chatting(): Boolean = Minecraft.getInstance().screen is ChatScreen

    /** How far the chat moves right to make room for the sidebar: only while chatting. */
    @JvmStatic
    fun chatShift(): Int = if (shown() && chatting()) SIDE + 2 else 0

    /** The chat's left edge, and how far its bottom and top are from the screen's bottom. */
    private var chatLeft = 0
    private var chatRight = 0
    private var chatBottomGap = 40
    private var chatTopGap = 40

    /** Where the chat last drew its lines, which other mods may have moved. */
    @JvmStatic
    fun chatDrawnAt(left: Int, right: Int, bottomGap: Int, topGap: Int) {
        chatLeft = left
        chatRight = right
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

    /** Where what goes over the chat starts. */
    fun tabsTop(height: Int): Int = chatTop(height)

    fun chatLeft(): Int = chatLeft

    // ---- while playing: a widget in the screen's bottom left corner

    /** Nothing goes over the chat any more: the widget is under it. */
    fun hudStrip(): Int = 0

    /**
     * Who wrote you what you haven't read, with the count on their face and a red ring that pulses, then your
     * favorites, each with a green dot while online, grey while not; after them, in words, how many DMs are
     * unread, and a teleport request waiting in # Server. In the bottom left corner, left of the hotbar.
     */
    fun renderHud(g: GuiGraphics, tickDelta: Float) {
        val mc = Minecraft.getInstance()
        if (mc.options.hideGui || mc.player == null || chatting() || !shown() || !Parley.config.dmWidget) return
        // muted players quietly: no red ring for them
        val unread = DmTabs.tabs().filter { it.unread > 0 && !it.isCustom && !DmTabs.isMuted(it.name) }
        val favorites = Parley.config.favorites.filter { f -> unread.none { it.name.equals(f, ignoreCase = true) } }
        val names = unread.map { it.name } + favorites
        val prompt = Prompts.live().firstOrNull()
        val tp = prompt != null || (DmTabs.server.urgent && DmTabs.server.unread > 0)
        if (names.isEmpty() && !tp) return
        val font = mc.font
        val step = FACE + 5
        // left of the hotbar and its offhand slot
        val room = g.guiWidth() / 2 - 91 - 30 - 6
        val total = unread.sumOf { it.unread }
        val words = buildList {
            if (total > 0) add("$total unread" to Theme.ARENA)
            if (tp) add("⚑ ${prompt?.title ?: "Server"}" to (prompt?.color ?: Theme.TIME))
        }
        val wordsW = words.sumOf { font.width(it.first) + 6 }
        val fits = maxOf(0, (room - 6 - wordsW) / step)
        val shown = names.take(fits)
        val w = 4 + shown.size * step + wordsW + 1
        val y = g.guiHeight() - FACE - 5
        // quiet (nothing unread, no request, nobody just came or went): see-through, out of the way
        val now = System.currentTimeMillis()
        for (name in favorites) {
            val online = DmTabs.isOnline(name)
            val was = lastOnline.put(name, online)
            if (was != null && was != online) changedAt = now
        }
        val active = total > 0 || tp || now - changedAt < ACTIVE_MS
        val target = if (active) 1f else IDLE_ALPHA
        fade += (target - fade) * 0.15f
        if (kotlin.math.abs(target - fade) < 0.01f) fade = target
        com.mojang.blaze3d.systems.RenderSystem.enableBlend()
        g.setColor(1f, 1f, 1f, fade)
        // the box glows red while something is unread
        val pulse = (0.5 + 0.5 * kotlin.math.sin(System.currentTimeMillis() / 250.0)).toFloat()
        if (total > 0 || tp) {
            val ring = ((0x50 + 0x90 * pulse).toInt() shl 24) or ((if (total > 0) Theme.ARENA else Theme.TIME) and 0xFFFFFF)
            g.fill(1, y - 4, 3 + w, y + FACE + 4, ring)
        }
        g.fill(2, y - 3, 2 + w, y + FACE + 3, Theme.PANEL)
        var x = 6
        for (name in shown) {
            val tab = unread.firstOrNull { it.name == name }
            if (tab != null) g.fill(x - 1, y - 1, x + FACE + 1, y + FACE + 1, ((0x80 + 0x7F * pulse).toInt() shl 24) or (Theme.ARENA and 0xFFFFFF))
            // a favorite online stays solid while the rest of the widget is see-through
            val solid = tab == null && fade < 1f && DmTabs.isOnline(name)
            if (solid) {
                g.flush()
                g.setColor(1f, 1f, 1f, 1f)
            }
            Slots.face(g, name, x, y, FACE)
            if (tab != null) {
                badge(g, font, tab.unread, x + FACE - 4, y - 4)
            } else {
                onlineDot(g, x + FACE - 2, y + FACE - 2, DmTabs.isOnline(name))
            }
            if (solid) {
                g.flush()
                g.setColor(1f, 1f, 1f, fade)
            }
            x += step
        }
        for ((text, color) in words) {
            g.drawString(font, text, x + 1, y + (FACE - 8) / 2, color, false)
            x += font.width(text) + 6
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

    private class Title(y: Int, val text: String) : Entry(y, TITLE)

    /** A heading; with [add], a + at its end that makes a new channel. */
    private class Section(y: Int, val text: String, val add: Boolean = false) : Entry(y, SECTION)

    /** A channel or a player: [tab] null for Global. */
    private class Row(y: Int, val tab: DmTabs.Tab?, val label: String) : Entry(y, ROW)

    private var scroll = 0

    private fun server(): String = Parley.profile().subServer()?.replaceFirstChar { it.uppercase() } ?: (net.minecraft.client.Minecraft.getInstance().currentServer?.ip ?: "Server")

    private fun layout(): List<Entry> {
        val out = ArrayList<Entry>()
        var y = 2 - scroll
        out += Title(y, server())
        y += TITLE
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
        if (mx < 0 || mx >= SIDE || my < 0 || my >= bottom(height)) return null
        return entries.firstOrNull { it is Row && my >= it.y && my < it.y + it.h } as Row?
    }

    /** While chatting: the sidebar, a player's name and state on hovering them, and the menu. */
    @JvmStatic
    fun render(g: GuiGraphics, font: Font, height: Int, mx: Int, my: Int) {
        if (!shown()) return
        val entries = placed(height)
        val bottom = bottom(height)
        val selected = DmTabs.selected()
        val hovered = if (!PopupMenu.isOpen()) at(entries, height, mx.toDouble(), my.toDouble()) else null
        g.pose().pushPose()
        // over the game's chat lines; with the app there are none, and what the chat draws later goes over it
        if (!ChatApp.focused()) g.pose().translate(0f, 0f, 100f)
        g.fill(0, 0, SIDE, bottom, ChatFrame.background())
        g.fill(0, 0, SIDE, bottom, SIDE_SHADE)
        g.fill(0, 0, 2, bottom, Theme.ACCENT)
        ChatFrame.scissor(g, 0, 0, SIDE, bottom)
        for (e in entries) {
            when (e) {
                is Title -> {
                    g.drawString(font, Theme.fit(font, e.text, SIDE - 24), 8, e.y + 3, Theme.TEXT, false)
                    // Parley's settings, by the server's name
                    val over = mx >= SIDE - GEAR && mx < SIDE && my >= e.y && my < e.y + TITLE - 3
                    PixelIcon.SETTINGS.draw(g, SIDE - 13, e.y + 2, 1, if (over) Theme.TEXT else Theme.FAINT)
                    g.fill(0, e.y + TITLE - 3, SIDE, e.y + TITLE - 2, Theme.TRACK)
                }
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
            g.fill(2, y, 4, y + ROW, Theme.ACCENT)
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
        if (star) g.drawString(font, STAR, textX + font.width(label) + 3, y + 2, Theme.SKYNET, false)
    }

    /** A 3px dot on the face's corner, outlined: green online, grey not. */
    fun onlineDot(g: GuiGraphics, x: Int, y: Int, online: Boolean) {
        g.fill(x - 1, y - 1, x + 4, y + 4, Theme.CARD)
        g.fill(x, y, x + 3, y + 3, if (online) Theme.MONEY else Theme.FAINT)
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
        if (!shown() || mx >= SIDE || my >= bottom(height)) return false
        scroll = maxOf(0, scroll - (delta * ROW * 2).toInt())
        return true
    }

    private const val BADGE_SCALE = 0.75f
    private const val BADGE_H = 8
    private const val BADGE_RED = Theme.ARENA

    /** The sides' shade over the panel: darker than the messages, as Pane's nav column. */
    const val SIDE_SHADE = 0x40000000

    private fun badgeText(n: Int) = if (n > 99) "99+" else n.toString()

    /** As wide as its number, never narrower than tall: one digit sits in a round badge. */
    private fun badgeWidth(font: Font, n: Int): Int = maxOf(BADGE_H, (font.width(badgeText(n)) * BADGE_SCALE).toInt() + 4)

    /** A count as Discord shows it: white on a red pill, its ends rounded. */
    private fun badge(g: GuiGraphics, font: Font, n: Int, x: Int, y: Int) {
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
        if (!shown() || mx >= SIDE || my >= bottom(height)) return false
        // in the sidebar: never a click on what is under it
        val entries = placed(height)
        // the gear by the server's name: Parley's settings
        val title = entries.firstOrNull { it is Title && my >= it.y && my < it.y + it.h }
        if (title != null && mx >= SIDE - GEAR && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            val mc = Minecraft.getInstance()
            mc.setScreen(Parley.settings(mc.screen))
            return true
        }
        // the + by CHANNELS: a new one
        val section = entries.firstOrNull { it is Section && it.add && my >= it.y && my < it.y + it.h }
        if (section != null && mx >= SIDE - 14 && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            val mc = Minecraft.getInstance()
            mc.screen?.let { mc.setScreen(ChannelScreen(it, null)) }
            return true
        }
        val row = at(entries, height, mx, my) ?: return true
        val tab = row.tab
        when (button) {
            GLFW.GLFW_MOUSE_BUTTON_LEFT -> DmTabs.select(tab)
            GLFW.GLFW_MOUSE_BUTTON_MIDDLE -> if (tab != null) DmTabs.close(tab)
            GLFW.GLFW_MOUSE_BUTTON_RIGHT -> PopupMenu.open(tab?.let { DmTabs.label(it) } ?: GLOBAL, items(tab), mx.toInt() + ChatFrame.x, my.toInt() + ChatFrame.y)
        }
        return true
    }

    // ---- the right-click menu

    fun closeMenu() = PopupMenu.close()

    private fun items(tab: DmTabs.Tab?): List<PopupMenu.Item> {
        val mc = Minecraft.getInstance()
        val screen = mc.screen
        val serverToggle = PopupMenu.Item("Server messages in # Server", "#", checked = Parley.config.serverChannel) {
            Parley.config.serverChannel = !Parley.config.serverChannel
            Parley.config.save()
            if (!Parley.config.serverChannel && DmTabs.selected() === DmTabs.server) DmTabs.select(null)
            mc.gui.chat.rescaleChat()
        }
        // the lines sent to the action bar, ticked: untick one to have it in the chat again
        val actionBar = Parley.config.actionBarLines.toList().map { regex ->
            PopupMenu.Item("Action bar: " + ActionBarLines.readable(regex), "▭", checked = true) {
                ActionBarLines.remove(regex)
                ChatApp.relayout()
            }
        }
        if (tab == null) {
            return listOf(
                PopupMenu.Item("Edit Global…", "⚙") { screen?.let { mc.setScreen(ChannelScreen(it, null, global = true)) } },
                PopupMenu.Item("Parley settings…", "⚙") { mc.setScreen(Parley.settings(screen)) },
                serverToggle,
            ) + actionBar
        }
        if (tab === DmTabs.server) {
            val badge = PopupMenu.Item("Unread badge", "●", checked = Parley.config.serverBadge) {
                Parley.config.serverBadge = !Parley.config.serverBadge
                Parley.config.save()
            }
            return listOf(serverToggle, badge) + Parley.serverMenu.flatMap { it() } + actionBar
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
                PopupMenu.Item("Edit channel…", "⚙") { screen?.let { mc.setScreen(ChannelScreen(it, own)) } },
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
        val favorite = DmTabs.isFavorite(tab)
        return listOf(
            PlayerMenu.favorite(tab.name),
            PopupMenu.Item("Toasts", "▤", checked = DmAlerts.toasts(tab.name, favorite)) { DmAlerts.toggleToasts(tab.name, favorite) },
            PopupMenu.Item("Desktop notifications", "⚑", checked = DmAlerts.desktop(tab.name, favorite)) { DmAlerts.toggleDesktop(tab.name, favorite) },
            *PlayerMenu.vibes(tab.name),
            PlayerMenu.mute(tab.name),
            *PlayerMenu.extras(tab.name),
            PopupMenu.separator(),
            PlayerMenu.nickname(tab.name),
            PlayerMenu.note(tab.name),
            PopupMenu.separator(),
            *listOfNotNull(PlayerMenu.ignore(tab.name)).toTypedArray(),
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
            n > max -> Theme.ARENA
            n >= max * 0.8 -> Theme.TIME
            else -> Theme.FAINT
        }
        val text = "$n/$max"
        val inField = ChatApp.focused()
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
        g.drawString(font, Theme.fit(font, hint, input.width), input.x, input.y, Theme.FAINT, false)
    }
}
