package dev.parley.ui

import dev.pane.Ask
import dev.pane.PopupMenu
import dev.pane.Slots
import dev.pane.Theme
import dev.parley.Parley
import dev.parley.ParleyConfig
import dev.parley.chat.ActionBarLines
import dev.parley.chat.Ads
import dev.parley.chat.ChatAccess
import dev.parley.chat.ChatFilters
import dev.parley.chat.ChatHistory
import dev.parley.chat.ChatLine
import dev.parley.chat.DmTabs
import dev.parley.chat.FilterSuggest
import dev.parley.chat.Prompts
import dev.parley.chat.ServerSenders
import dev.parley.chat.Speakers
import dev.parley.chat.Translate
import dev.parley.chat.Vibes
import net.minecraft.ChatFormatting
import net.minecraft.client.GuiMessage
import net.minecraft.client.GuiMessageTag
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.entity.player.ChatVisiblity
import org.lwjgl.glfw.GLFW
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Optional

/**
 * The chat drawn as a chat app, in place of the game's own lines.
 *
 * Focused (the chat open): between the sidebar and the members list, the open channel's messages as Discord
 * shows them: a player's messages in a row under one header, with their face, their name in their rank's
 * color and the time; links and hover text work as in the chat. Ctrl+F searches the channel: what is typed
 * in the input is the search until Esc.
 *
 * Unfocused (playing): a compact feed where the chat is, each player's line with their face, fading as the
 * chat's lines do.
 */
object ChatApp {
    /**
     * A message as it came: [dm] for one sent or received, [at] when, [session] when the connection it came in
     * began (0 if not known: DMs from their store, history from before sessions were kept).
     */
    class Msg(val component: Component, val tag: GuiMessageTag?, val at: Long, val reply: Boolean = false, val session: Long = 0) {
        val text: String = ChatFormatting.stripFormatting(component.string) ?: ""
        val line: ChatLine? = ChatLine.parse(text)
        val dm get() = line != null && (line.dm || line.type == ChatLine.Type.SENT)

        /** A player's chat, not the server's own line, nor one from a sender marked as the server. */
        val player get() = ServerSenders.isPlayer(line)

        /** Who wrote it, for a player's message; null for the server's lines. */
        val sender: String? get() = when {
            line == null || line.username == null -> null
            line.type == ChatLine.Type.SENT -> Minecraft.getInstance().user.name
            line.type == ChatLine.Type.CHAT && !ServerSenders.marked(line) -> line.username
            else -> null
        }
    }

    private const val KEPT = 2_000

    /** When this connection began: its lines' [Msg.session]. */
    @JvmStatic
    var session = 0L

    /** Lines with no session apart by more than this are of two. */
    private const val SESSION_GAP_MS = 30 * 60_000L

    /** Whether [m] begins a session other than [prev]'s. */
    private fun newSession(prev: Msg?, m: Msg): Boolean = when {
        prev == null -> false
        prev.session != 0L || m.session != 0L -> prev.session != m.session
        else -> m.at - prev.at > SESSION_GAP_MS
    }

    /** How long after a command the server's lines are its answer. */
    private const val REPLY_MS = 3_000L
    private var commandAt = 0L

    /** Commands sent, from the chat or anywhere: what the server says right after answers them. */
    fun register() {
        net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.COMMAND.register { commandAt = System.currentTimeMillis() }
    }
    private val all = ArrayDeque<Msg>()

    /** DMs from their tabs, made into messages once. */
    private val fromTabs = java.util.WeakHashMap<DmTabs.Stored, Msg>()

    private fun enabled(): Boolean = Parley.config.chatApp && Parley.active()

    /** The chat is open and drawn here. */
    @JvmStatic
    fun focused(): Boolean = enabled() && Minecraft.getInstance().screen is ChatScreen

    internal fun compact(): Boolean = enabled() && Parley.config.compactChat && Minecraft.getInstance().screen !is ChatScreen

    /** Whether the game's own chat lines are left undrawn, as drawn here instead. */
    @JvmStatic
    fun hidesVanilla(): Boolean = focused() || compact()

    /** Every new message the chat keeps. */
    @JvmStatic
    fun add(message: Component, tag: GuiMessageTag?) {
        // a chat-history mod's (Chat Patches) lines from before: ours are kept, with when they came
        if (tag != null && tag.logTag() == "Restored") return
        val now = System.currentTimeMillis()
        val m = Msg(message, tag, now, now - commandAt < REPLY_MS, session)
        all.addLast(m)
        autoTranslate(m)
        while (all.size > KEPT) all.removeFirst()
        if (Parley.active()) ChatHistory.add(m)
    }

    /** The history deleted: lines from before this session gone from the chat too. */
    fun clearHistory() {
        all.removeIf { it.session != session }
        cacheKey = emptyList()
    }

    /** Lines from before this session, oldest first, put before this one's. */
    fun restore(earlier: List<Msg>) {
        for (m in earlier.asReversed()) {
            if (all.size >= KEPT) break
            all.addFirst(m)
        }
    }

    /** DMs on their way, made into messages once. */
    private val fromPending = java.util.WeakHashMap<DmTabs.Pending, Msg>()

    /** The open channel's messages, oldest first. */
    private fun channel(): List<Msg> {
        val tab = DmTabs.selected()
        if (tab != null && !tab.isCustom) {
            val sent = tab.messages().map { s -> fromTabs.getOrPut(s) { Msg(s.message, s.tag, s.at) } }
            // what you sent and the server hasn't echoed yet, greyed
            val waiting = DmTabs.pending(tab).map { p ->
                fromPending.getOrPut(p) {
                    Msg(Component.literal("[me -> ${tab.name}] ${p.text}").withStyle(ChatFormatting.DARK_GRAY), null, p.at)
                }
            }
            return sent + waiting
        }
        // lines sent to the action bar since: out of the channels, back if that is undone
        return all.filter { DmTabs.belongs(it.text, it.dm, it.player, it.reply, tab) && (it.dm || !ActionBarLines.matches(it.text)) }
    }

    // ---- search: a box of its own in the pane's header

    private var search: EditBox? = null
    private var input: EditBox? = null

    /** The box that has the keys instead of the input: the search, or the members list's find box. */
    private var focusedBox: EditBox? = null

    /** The message search has the keys. */
    val searchFocused get() = focusedBox != null && focusedBox === search
    private val query get() = search?.value ?: ""

    /** Something is searched: the pane shows what it finds. */
    val searching get() = query.isNotBlank()

    /** The chat opened: a new, empty search box beside its input. */
    @JvmStatic
    fun opened(input: EditBox) {
        this.input = input
        val box = EditBox(Minecraft.getInstance().font, 0, 0, 80, 9, Component.literal("Search"))
        box.setBordered(false)
        box.setMaxLength(100)
        box.setHint(Component.literal("Search").withStyle(ChatFormatting.DARK_GRAY))
        box.setResponder { scroll = 0 }
        search = box
        focusedBox = null
        MembersPanel.opened()
    }

    /** The keys to a box (the search, the find box), or with null back to the input. */
    @JvmStatic
    fun focusBox(box: EditBox?) {
        focusedBox?.isFocused = false
        focusedBox = if (focused()) box else null
        focusedBox?.isFocused = true
        input?.isFocused = focusedBox == null
    }

    /** The keys to the message search, or back to the input. */
    @JvmStatic
    fun focusSearch(on: Boolean) = focusBox(if (on) search else null)

    /** A key while a box has them: Esc clears it, then goes back to the input; Enter and Tab go back too. */
    @JvmStatic
    fun searchKey(key: Int, scan: Int, mods: Int): Boolean {
        val box = focusedBox ?: return false
        when (key) {
            GLFW.GLFW_KEY_ESCAPE -> if (box.value.isNotEmpty()) box.value = "" else focusBox(null)
            GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_TAB -> focusBox(null)
            else -> box.keyPressed(key, scan, mods)
        }
        return true
    }

    /** A character while a box has the keys: typed there, never in the input. */
    @JvmStatic
    fun searchChar(codePoint: Int, mods: Int): Boolean {
        val box = focusedBox ?: return false
        if (!focused()) return false
        for (c in Character.toChars(codePoint)) box.charTyped(c, mods)
        return true
    }

    /** The chat closed: no search left behind. */
    @JvmStatic
    fun closed() {
        PopupMenu.close()
        focusedBox = null
        search = null
        MembersPanel.closed()
        input = null
        scroll = 0
        clearSelection()
    }

    private fun matches(m: Msg, q: String): Boolean = q.isBlank() || m.text.contains(q.trim(), ignoreCase = true)

    // ---- focused: the pane

    private const val HEADER = 18
    /** The input's strip at the pane's bottom, and room for the length counter at its end. */
    private const val FIELD = 22
    private const val COUNTER = 36
    private const val SEARCH_W = 110
    private const val FACE = 16
    private const val INDENT = 6 + FACE + 6
    private const val LINE = 10
    private const val GROUP_GAP = 6
    private const val GROUP_MS = 5 * 60_000L
    private val TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

    /** A message laid out: whether it opens a group under its sender's header, and its wrapped lines. */
    /** A message laid out; [divider] for the first of a session, a line with when it began above it. */
    private class Block(val msg: Msg, val header: Boolean, val lines: List<FormattedCharSequence>, val divider: Boolean = false) {
        val top = if (divider) DIVIDER_H else 0
        val height = top + (if (header) GROUP_GAP + 12 else 0) + lines.size * LINE + 1
    }

    private const val DIVIDER_H = 16

    private val DAY = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm").withZone(ZoneId.systemDefault())

    /** A session's start: a line across, the day and time in its middle. */
    private fun divider(g: GuiGraphics, font: Font, m: Msg, x0: Int, right: Int, y: Int) {
        val start = if (m.session != 0L) m.session else m.at
        val day = java.time.LocalDate.ofInstant(Instant.ofEpochMilli(start), ZoneId.systemDefault())
        val text = when (day) {
            java.time.LocalDate.now() -> "Today, " + TIME.format(Instant.ofEpochMilli(start))
            java.time.LocalDate.now().minusDays(1) -> "Yesterday, " + TIME.format(Instant.ofEpochMilli(start))
            else -> DAY.format(Instant.ofEpochMilli(start))
        }
        val w = (font.width(text) * 0.75f).toInt()
        val mid = (x0 + right) / 2
        val ly = y + DIVIDER_H / 2
        g.fill(x0 + 8, ly, mid - w / 2 - 6, ly + 1, Theme.TRACK)
        g.fill(mid + w / 2 + 6, ly, right - 8, ly + 1, Theme.TRACK)
        Theme.big(g, font, text, mid - w / 2f, ly - 2.5f, Theme.FAINT, 0.75f, false)
    }

    /** A line as last drawn, to find what the mouse is on. */
    private class Drawn(val msg: Msg, val seq: FormattedCharSequence, val x: Int, val y: Int)

    private val drawn = ArrayList<Drawn>()

    /** Each message's area as last drawn, the one highlighted under the mouse: what a click is on. */
    private class Area(val msg: Msg, val top: Int, val bottom: Int)

    private val areas = ArrayList<Area>()
    private var scroll = 0

    /** Whether what is typed goes to the search or find box, not the chat's input. */
    @JvmStatic
    fun focusedBox(): EditBox? = focusedBox

    /** Whether sending a message leaves the chat open. */
    @JvmStatic
    fun keepsOpen(): Boolean = Parley.config.keepChatOpen

    /** A message sent with the chat kept open: back down to it. */
    @JvmStatic
    fun sent() {
        scroll = 0
    }
    private var maxScroll = 0
    private var lastTab: Any? = Unit

    private var cache: List<Block> = emptyList()
    private var cacheKey: List<Any?> = emptyList()

    /** What the channels show changed by a rule, not a new line: laid out again. */
    @JvmStatic
    fun relayout() {
        cacheKey = emptyList()
    }

    private fun blocks(font: Font, width: Int): List<Block> {
        val tab = DmTabs.selected()
        val key = listOf(tab, all.size, all.lastOrNull(), tab?.messages()?.lastOrNull(), DmTabs.pendingVersion, query, width, searching, Translate.version, translatedVersion)
        if (key == cacheKey) return cache
        val msgs = channel().filter { !searching || matches(it, query) }.takeLast(400)
        val out = ArrayList<Block>(msgs.size)
        var prev: Msg? = null
        for ((m, times) in repeats(msgs)) {
            val sender = m.sender
            val divider = !searching && newSession(prev, m)
            val grouped = sender != null && prev != null && prev.sender.equals(sender, ignoreCase = true) &&
                m.at - prev.at < GROUP_MS && !searching && !divider
            val body = times(if (sender != null) body(m) else m.component, times)
            val lines = font.split(body, width - INDENT - 6).toMutableList()
            if (shownTranslated(m)) lines += font.split(translation(m), width - INDENT - 6)
            out += Block(m, sender != null && !grouped, lines, divider)
            prev = m
        }
        cache = out
        cacheKey = key
        return out
    }

    /**
     * The same line sent again right after itself ("[SBShops] Transaction complete!" twice) shown once: each run of
     * them as its latest message and how many there were, in the order given.
     */
    private fun repeats(msgs: List<Msg>): List<Pair<Msg, Int>> {
        val out = ArrayList<Pair<Msg, Int>>(msgs.size)
        for (m in msgs) {
            val last = out.lastOrNull()
            if (last != null && last.first.text == m.text && last.first.dm == m.dm) {
                out[out.size - 1] = m to last.second + 1
            } else {
                out += m to 1
            }
        }
        return out
    }

    /** The message, followed by "(x2)" if it came twice in a row. */
    /** The DMs' color, in the compact chat. */
    private const val DM_COLOR = Theme.DM

    /**
     * A DM as a compact line: "Bob ✉ hi" received, "✉ Bob: hi" sent, the name in its color (or nick), without the
     * server's "[Bob -> me] ".
     */
    private fun dmLine(m: Msg): Component {
        val line = m.line ?: return m.component
        val name = line.username ?: return m.component
        val body = line.message?.let { drop(m.component, m.text.length - it.length) } ?: return m.component
        val who = NameColors.text(name, DmTabs.nick(name) ?: name, m.component)
        val mark = Component.literal(" ✉ ").withStyle { it.withColor(DM_COLOR and 0xFFFFFF) }
        return if (line.type == ChatLine.Type.SENT) {
            Component.empty().append(Component.literal("✉ you → ").withStyle { it.withColor(DM_COLOR and 0xFFFFFF) }).append(who)
                .append(Component.literal(": ").withStyle(ChatFormatting.GRAY)).append(body)
        } else {
            Component.empty().append(who).append(mark).append(body)
        }
    }

    private fun times(message: Component, times: Int): Component =
        if (times < 2) message else Component.empty().append(message).append(Component.literal(" (x$times)").withStyle(ChatFormatting.GRAY))

    /** Under a message asked to be translated: its translation, or how that goes. */
    private fun translation(m: Msg): Component {
        val r = Translate.get(plain(m))
        val text = when {
            r == null || (r.text == null && r.error == null) -> "Translating…"
            r.error != null -> "Couldn't translate: ${r.error}"
            r.from == Translate.targetCode() && r.text.equals(plain(m).trim(), ignoreCase = true) -> "Already in your language"
            else -> "${r.text}  (${r.from ?: "?"})"
        }
        return Component.literal("↳ $text").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)
    }

    /**
     * The hover and click of the sender's name in the message (the server puts the player's info there), else of
     * the first part of the prefix that has any: none if the prefix carries neither.
     */
    private fun nameStyle(m: Msg, sender: String): Style {
        val prefix = m.line?.message?.let { m.text.length - it.length } ?: return Style.EMPTY
        var seen = 0
        var named: Style? = null
        var first: Style? = null
        m.component.visit<Unit>({ style, s ->
            if (seen < prefix && (style.hoverEvent != null || style.clickEvent != null)) {
                if (first == null) first = style
                if (named == null && ChatFormatting.stripFormatting(s)!!.contains(sender, ignoreCase = true)) named = style
            }
            seen += ChatFormatting.stripFormatting(s)!!.length
            Optional.empty()
        }, Style.EMPTY)
        val from = named ?: first ?: return Style.EMPTY
        return Style.EMPTY.withHoverEvent(from.hoverEvent).withClickEvent(from.clickEvent)
    }

    /** A player's message without its "[Rank] Name: " or "[Name -> me] ", formatting kept. */
    private fun body(m: Msg): Component {
        val message = m.line?.message ?: return m.component
        return drop(m.component, m.text.length - message.length)
    }

    /** The component without its first [n] visible characters, styles and legacy color codes kept. */
    internal fun drop(component: Component, n: Int): Component {
        val out = Component.empty()
        var left = n
        component.visit<Unit>({ style, s ->
            if (left <= 0) {
                out.append(Component.literal(s).withStyle(style))
            } else {
                val codes = StringBuilder()
                var i = 0
                while (i < s.length && left > 0) {
                    if (s[i] == '§' && i + 1 < s.length) {
                        codes.append(s, i, i + 2)
                        i += 2
                    } else {
                        i++
                        left--
                    }
                }
                if (i < s.length) out.append(Component.literal(codes.toString() + s.substring(i)).withStyle(style))
            }
            Optional.empty()
        }, Style.EMPTY)
        return out
    }

    private fun left(): Int = ChatTabBar.sideWidth() + 1

    private fun right(width: Int): Int = width - MembersPanel.width(width).let { if (it > 0) it + 1 else 0 }

    private fun bottom(height: Int) = height - FIELD

    private var moved = false

    /** Each frame the chat is open, first: its input inside the pane, as wide as it; back where it was without the app. */
    /** How much higher than vanilla's the completion list goes, to clear the field's frame. */
    const val SUGGESTIONS_LIFT = 5

    @JvmStatic
    fun layout(width: Int, height: Int, input: EditBox) {
        ChatFrame.update(width, height)
        if (focused()) {
            // on the screen: the input is the game's widget, drawn and clicked where it is
            input.x = ChatFrame.x + left() + 12
            input.y = ChatFrame.y + ChatFrame.h - 15
            input.width = maxOf(20, right(ChatFrame.w) - left() - 24 - COUNTER)
            moved = true
        } else if (moved) {
            input.x = 4
            input.y = height - 12
            input.width = width - 4
            moved = false
        }
    }

    /** Where the length counter ends: the input field's right, inside it. */
    @JvmStatic
    fun fieldRight(width: Int): Int = ChatFrame.x + right(ChatFrame.w) - 12

    @JvmStatic
    fun render(g: GuiGraphics, font: Font, width: Int, height: Int, mx: Int, my: Int) {
        drawn.clear()
        areas.clear()
        if (!focused()) return
        val tab = DmTabs.selected()
        if (tab !== lastTab) {
            lastTab = tab
            scroll = 0
            clearSelection()
        }
        val x0 = left()
        val x1 = right(width)
        val bottom = bottom(height)
        val paneW = x1 - x0
        g.pose().pushPose()
        // the pane, and the input's field at its bottom, under the input the chat draws next
        g.fill(x0, 0, x1, height, ChatFrame.background())
        g.fill(x0 + 6, height - 19, x1 - 6, height - 3, Theme.FIELD)
        g.fill(x0 + 6, height - 4, x1 - 6, height - 3, Theme.ACCENT)
        header(g, font, x0, x1, tab, mx, my)

        // the messages at the text size: the pane's bottom left stays, the rest laid out as if it were bigger or smaller
        textScale = Parley.config.textSize.coerceIn(50, 200) / 100f
        originX = x0
        originY = bottom
        val top = (bottom - (bottom - HEADER) / textScale).toInt()
        val right = x0 + (paneW / textScale).toInt()
        val lmx = sx(mx.toDouble()).toInt()
        val lmy = sy(my.toDouble()).toInt()
        val blocks = blocks(font, right - x0)
        val total = blocks.sumOf { it.height } + 6
        maxScroll = maxOf(0, total - (bottom - top))
        scroll = scroll.coerceIn(0, maxScroll)

        ChatFrame.scissor(g, x0, HEADER, x1, bottom)
        g.pose().pushPose()
        g.pose().translate(x0.toFloat(), bottom.toFloat(), 0f)
        g.pose().scale(textScale, textScale, 1f)
        g.pose().translate(-x0.toFloat(), -bottom.toFloat(), 0f)
        var y = bottom - 4 + scroll
        val me = Minecraft.getInstance().user.name
        for (b in blocks.asReversed()) {
            y -= b.height
            if (y > bottom) continue
            if (y + b.height < top) break
            val m = b.msg
            if (b.divider) divider(g, font, m, x0, right, y)
            // the message under its divider
            val y = y + b.top
            var ly = y
            if (b.header) {
                ly += GROUP_GAP
                val sender = m.sender!!
                Slots.face(g, sender, x0 + 6, ly + 1, FACE)
                val label = if (sender.equals(me, ignoreCase = true)) sender else DmTabs.nick(sender) ?: sender
                var nx = x0 + INDENT
                // the name keeps the hover and click the server gave it, which the body drops with its prefix
                val name = Component.empty().withStyle(nameStyle(m, sender)).append(NameColors.text(sender, label, m.component))
                val nameSeq = name.visualOrderText
                g.drawString(font, nameSeq, nx, ly + 1, Theme.TEXT, false)
                drawn += Drawn(m, nameSeq, nx, ly + 1)
                nx += font.width(label) + 4
                Vibes.get(sender)?.let { v ->
                    g.drawString(font, v.mark, nx, ly + 1, v.color, false)
                    nx += font.width(v.mark) + 4
                }
                m.line?.rank?.let { rank ->
                    val r = ChatFormatting.stripFormatting(rank)!!.replace("[", "").replace("]", "").trim()
                    if (r.isNotEmpty()) {
                        Theme.big(g, font, r, nx.toFloat(), ly + 2.5f, Theme.FAINT, 0.75f, false)
                        nx += (font.width(r) * 0.75f).toInt() + 4
                    }
                }
                Theme.big(g, font, TIME.format(Instant.ofEpochMilli(m.at)), nx.toFloat(), ly + 2.5f, Theme.FAINT, 0.75f, false)
                ly += 12
            } else if (m.sender == null) {
                // the server's lines: a mark where a face would be
                g.fill(x0 + 13, ly + 3, x0 + 15, ly + 5, Theme.FAINT)
            }
            areas += Area(m, y + (if (b.header) GROUP_GAP else 0), y + b.height - b.top)
            val hoveredBlock = lmx in x0 until right && lmy >= y && lmy < y + b.height - b.top
            if (m in selected) g.fill(x0, y + (if (b.header) GROUP_GAP else 0), right, y + b.height - b.top, Theme.alpha(Theme.ACCENT, 0x40))
            if (hoveredBlock && !PopupMenu.isOpen()) g.fill(x0, y + (if (b.header) GROUP_GAP else 0), right, y + b.height - b.top, Theme.HOVER)
            if (hoveredBlock && !b.header && m.sender != null) {
                Theme.big(g, font, TIME.format(Instant.ofEpochMilli(m.at)), x0 + 4f, ly + 2f, Theme.FAINT, 0.6f, false)
            }
            for (seq in b.lines) {
                g.drawString(font, seq, x0 + INDENT, ly, Theme.TEXT, false)
                drawn += Drawn(m, seq, x0 + INDENT, ly)
                ly += LINE
            }
        }
        g.pose().popPose()
        if (blocks.isEmpty()) {
            val empty = if (searching) "Nothing found" else "No messages yet"
            g.drawString(font, empty, x0 + (paneW - font.width(empty)) / 2, (HEADER + bottom) / 2, Theme.FAINT, false)
        }
        g.disableScissor()
        prompts(g, font, x0, x1, mx, my)
        drag(my, bottom)
        if (selected.size > 1) {
            val text = "${selected.size} selected · Ctrl+C copies · right-click for more"
            val w = font.width(text) + 8
            val bx = x0 + 6
            g.fill(bx, bottom - 14, bx + w, bottom - 2, Theme.RAISED)
            g.drawString(font, text, bx + 4, bottom - 12, Theme.TEXT, false)
        }
        // scrolled up: the way back down
        if (scroll > 0) {
            val text = "▼ Newer messages"
            val w = font.width(text) + 8
            val bx = x1 - w - 6
            g.fill(bx, bottom - 14, bx + w, bottom - 2, Theme.ACCENT)
            g.drawString(font, text, bx + 4, bottom - 12, Theme.TEXT, false)
        }
        g.pose().popPose()
        if (!PopupMenu.isOpen()) styleAt(font, mx.toDouble(), my.toDouble())?.let { g.renderComponentHoverEffect(font, it, mx, my) }
    }

    /** A prompt's button where it was drawn this frame, to click. */
    private class PromptButton(val prompt: Prompts.Prompt, val action: Prompts.Action, val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    private val promptButtons = ArrayList<PromptButton>()

    /**
     * What waits for an answer (see [Prompts]), as banners over the top of the messages: a face, what it is and
     * who, its buttons on the right, its time left draining along its bottom.
     */
    private fun prompts(g: GuiGraphics, font: Font, x0: Int, x1: Int, mx: Int, my: Int) {
        promptButtons.clear()
        var y = HEADER + 4
        for (p in Prompts.live().take(3)) {
            val bx0 = x0 + 6
            val bx1 = x1 - 6
            g.pose().pushPose()
            g.pose().translate(0f, 0f, 150f)
            g.fill(bx0, y, bx1, y + PROMPT_H, Theme.RAISED)
            g.fill(bx0, y, bx0 + 2, y + PROMPT_H, p.color)
            var tx = bx0 + 7
            if (p.face != null) {
                Slots.face(g, p.face, tx, y + 5, 16)
                tx += 21
            }
            // the buttons, right to left
            var right = bx1 - 5
            for (a in p.actions.asReversed()) {
                val w = font.width(a.label) + 12
                val b = PromptButton(p, a, right - w, y + 6, right, y + PROMPT_H - 6)
                val hover = mx >= b.x0 && mx < b.x1 && my >= b.y0 && my < b.y1 && !PopupMenu.isOpen()
                g.fill(b.x0, b.y0, b.x1, b.y1, if (a.primary) Theme.ACCENT else Theme.CARD)
                if (hover) g.fill(b.x0, b.y0, b.x1, b.y1, Theme.HOVER)
                g.drawString(font, a.label, b.x0 + 6, b.y0 + (b.y1 - b.y0 - 8) / 2, Theme.TEXT, false)
                promptButtons += b
                right -= w + 4
            }
            val room = right - tx - 6
            g.drawString(font, Theme.fit(font, p.title, room), tx, y + 4, p.color, false)
            g.drawString(font, Theme.fit(font, p.text, room), tx, y + 15, Theme.TEXT, false)
            if (p.ms > 0) g.fill(bx0 + 2, y + PROMPT_H - 1, bx0 + 2 + ((bx1 - bx0 - 2) * p.left()).toInt(), y + PROMPT_H, p.color)
            g.pose().popPose()
            y += PROMPT_H + 3
        }
    }

    private const val PROMPT_H = 28

    private fun header(g: GuiGraphics, font: Font, x0: Int, x1: Int, tab: DmTabs.Tab?, mx: Int, my: Int) {
        g.fill(x0, HEADER - 1, x1, HEADER, Theme.TRACK)
        var x = x0 + 8
        if (tab != null && !tab.isCustom) {
            g.drawString(font, "@", x, 5, Theme.FAINT, false)
            x += font.width("@") + 3
            g.drawString(font, DmTabs.label(tab), x, 5, Theme.TEXT, false)
            x += font.width(DmTabs.label(tab)) + 6
            val online = DmTabs.isOnline(tab.name)
            g.fill(x, 8, x + 4, 12, if (online) Theme.MONEY else Theme.FAINT)
        } else {
            g.drawString(font, "#", x, 5, Theme.FAINT, false)
            x += font.width("#") + 3
            g.drawString(font, tab?.name ?: "Global", x, 5, Theme.TEXT, false)
        }
        val box = search ?: return
        val (sx0, sy0, sx1, sy1) = searchBox(x1)
        g.fill(sx0, sy0, sx1, sy1, Theme.FIELD)
        if (searchFocused) g.fill(sx0, sy1 - 1, sx1, sy1, Theme.ACCENT)
        box.x = sx0 + 4
        box.y = sy0 + 2
        box.width = sx1 - sx0 - 16
        box.render(g, mx, my, 0f)
        // a cross clears it; empty, the shortcut
        if (box.value.isNotEmpty()) {
            g.drawString(font, "✕", sx1 - 9, sy0 + 2, Theme.MUTED, false)
            val label = "${cache.size} found"
            g.drawString(font, label, sx0 - 6 - font.width(label), 5, Theme.TIME, false)
        } else if (!searchFocused) {
            Theme.big(g, font, "Ctrl+F", sx1 - 4 - font.width("Ctrl+F") * 0.6f, sy0 + 3.5f, Theme.FAINT, 0.6f, false)
        }
    }

    /** The search box in the header, by the pane's right edge. */
    private fun searchBox(x1: Int): IntArray = intArrayOf(x1 - 6 - SEARCH_W, 3, x1 - 6, HEADER - 4)

    private fun styleAt(font: Font, mx: Double, my: Double): Style? {
        val x = sx(mx)
        val y = sy(my)
        val d = drawn.firstOrNull { y >= it.y && y < it.y + LINE && x >= it.x } ?: return null
        return font.splitter.componentStyleAtWidth(d.seq, (x - d.x).toInt())
    }

    private fun msgAt(my: Double): Msg? {
        val y = sy(my)
        return areas.firstOrNull { y >= it.top && y < it.bottom }?.msg
    }

    // The messages are drawn at the text size, scaled from the pane's bottom left: where they were laid out
    private var textScale = 1f
    private var originX = 0
    private var originY = 0

    /** A point on screen, where the messages were laid out. */
    private fun sx(mx: Double): Double = originX + (mx - originX) / textScale

    private fun sy(my: Double): Double = originY + (my - originY) / textScale

    // ---- the right-click menu

    /** What a message's text is, without who said it: what is copied and translated. */
    private fun plain(m: Msg): String = m.line?.message ?: m.text

    /** Messages asked to be shown translated (true) or as they are (false), under their text. */
    private val translated = java.util.WeakHashMap<Msg, Boolean>()
    private var translatedVersion = 0

    /** Messages translated as they came, shown so once that is back and is in another language. */
    private val autoTranslated = java.util.Collections.newSetFromMap(java.util.WeakHashMap<Msg, Boolean>())

    private fun shownTranslated(m: Msg): Boolean = translated[m] ?: (m in autoTranslated && autoReady(m))

    private fun autoReady(m: Msg): Boolean {
        val r = Translate.get(plain(m)) ?: return false
        val text = r.text ?: return false
        return r.from != Translate.targetCode() && !text.equals(plain(m).trim(), ignoreCase = true)
    }

    /** A player's message, with a local model: sent to it if [Speakers] says it may need translating. */
    private fun autoTranslate(m: Msg) {
        if (!Parley.active() || !Parley.config.autoTranslate || !Translate.local() || !m.player) return
        val sender = m.sender ?: return
        if (m.line?.type == ChatLine.Type.SENT || sender.equals(Minecraft.getInstance().user.name, ignoreCase = true)) return
        val text = plain(m)
        if (!Speakers.wants(sender, text, Translate.targetCode())) return
        autoTranslated += m
        Translate.request(text, auto = true, speaker = sender)
    }

    private fun items(screen: ChatScreen, m: Msg): List<PopupMenu.Item> {
        val mc = Minecraft.getInstance()
        val out = ArrayList<PopupMenu.Item>()
        val sender = m.sender
        val other = sender != null && !sender.equals(mc.user.name, ignoreCase = true)
        if (other) {
            out += PopupMenu.Item("Mention", "@") {
                input?.insertText("$sender ")
                focusSearch(false)
            }
            out += PlayerMenu.dm(sender)
        }
        out += PopupMenu.Item("Copy text", "⎘") { mc.keyboardHandler.clipboard = plain(m) }
        if (sender != null) {
            out += PopupMenu.Item("Copy whole line", "⎘") { mc.keyboardHandler.clipboard = m.text }
            out += PlayerMenu.copyName(sender)
        }
        out += if (shownTranslated(m)) {
            PopupMenu.Item("Show original", "↶") {
                translated[m] = false
                translatedVersion++
            }
        } else {
            PopupMenu.Item("Translate", "文") {
                translated[m] = true
                translatedVersion++
                Translate.request(plain(m))
            }
        }
        if (other) {
            out += PopupMenu.separator()
            out += PlayerMenu.nickname(sender)
            out += PlayerMenu.note(sender)
            out += PlayerMenu.favorite(sender)
            out += PlayerMenu.vibes(sender)
            out += PlayerMenu.mute(sender)
            out += PlayerMenu.extras(sender)
            PlayerMenu.ignore(sender)?.let { out += it }
        }
        out += PopupMenu.separator()
        if (!m.player && !m.dm) {
            // which lines like it: chosen and checked on the filter screen; hidden from the chat, not gone
            out += PopupMenu.Item("Show in action bar…", "▭") {
                mc.setScreen(FilterScreen(screen, GuiMessage(0, m.component, null, m.tag), actionBar = true))
            }
        }
        val line = m.line
        if (line != null && ServerSenders.markedByHand(line)) {
            out += PopupMenu.Item("Not a server message", "⚙") { ServerSenders.unmark(line) }
        } else if (line != null && m.player && !line.username.equals(mc.user.name, ignoreCase = true)) {
            out += PopupMenu.Item("Mark as server message", "⚙") { ServerSenders.mark(line) }
        }
        if (!m.dm && Ads.markable(m.text)) {
            out += if (Ads.isAd(m.text)) {
                PopupMenu.Item("Not spam", "✔") { Ads.unmark(m.text) }
            } else {
                PopupMenu.Item("Mark as spam", "⚠", danger = true) { Ads.mark(m.text) }
            }
        }
        out += PopupMenu.Item("Hide this exact message", "⊘", danger = true) {
            Ask.confirm("Hide this message?", Theme.fit(mc.font, m.text, 300), "Hide") {
                hideExact(m)
                cacheKey = emptyList()
            }
        }
        out += PopupMenu.Item("Hide messages like this…", "⊘", danger = true) {
            mc.setScreen(FilterScreen(screen, GuiMessage(0, m.component, null, m.tag)))
        }
        return out
    }

    /** A filter for this line exactly, which takes it out of the chat now and from then on. */
    private fun hideExact(m: Msg) {
        val regex = "^" + FilterSuggest.escape(m.text) + "$"
        Parley.config.chatFilters += ParleyConfig.ChatFilter(FilterSuggest.name(m.text), true, regex)
        Parley.config.save()
        ChatFilters.reload(Parley.config)
        all.removeIf { it.text == m.text }
        ChatAccess.get().`parley$remove` { (ChatFormatting.stripFormatting(it.content().string) ?: "") == m.text }
    }

    /** A click in the pane: a link followed, right-click for the menu, middle-click to hide lines like it. True if it was ours. */
    @JvmStatic
    fun click(screen: ChatScreen, input: EditBox, mx: Double, my: Double, button: Int): Boolean {
        if (!focused()) return false
        val mc = Minecraft.getInstance()
        // in the frame's coordinates, as the mouse given
        val width = ChatFrame.w
        val height = ChatFrame.h
        val (sx0, sy0, sx1, sy1) = searchBox(right(width))
        if (mx >= sx0 && mx < sx1 && my >= sy0 && my < sy1) {
            // the cross clears; anywhere else in the box, it takes the keys
            if (mx >= sx1 - 11 && search?.value?.isNotEmpty() == true) search?.value = ""
            focusSearch(true)
            search?.mouseClicked(mx, my, button)
            return true
        }
        if (focusedBox != null) focusBox(null)
        promptButtons.firstOrNull { mx >= it.x0 && mx < it.x1 && my >= it.y0 && my < it.y1 }?.let {
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) Prompts.answer(it.prompt, it.action)
            return true
        }
        if (mx < left() || mx >= right(width) || my >= bottom(height)) return false
        if (scroll > 0 && my >= bottom(height) - 14 && mx >= right(width) - 110) {
            scroll = 0
            return true
        }
        when (button) {
            GLFW.GLFW_MOUSE_BUTTON_LEFT -> {
                // a link first; anywhere else, the start of a selection
                val style = styleAt(mc.font, mx, my)
                if (style == null || !(screen as Screen).handleComponentClicked(style)) press(msgAt(my))
            }
            GLFW.GLFW_MOUSE_BUTTON_MIDDLE -> msgAt(my)?.let { mc.setScreen(FilterScreen(screen, GuiMessage(0, it.component, null, it.tag))) }
            GLFW.GLFW_MOUSE_BUTTON_RIGHT -> msgAt(my)?.let {
                val many = selected.size > 1 && it in selected
                PopupMenu.open(if (many) "${selected.size} messages" else null, if (many) selectionItems() else items(screen, it), mx.toInt() + ChatFrame.x, my.toInt() + ChatFrame.y) {
                    // what it changed shows at once
                    cacheKey = emptyList()
                    mc.gui.chat.rescaleChat()
                }
            }
        }
        return true
    }

    // ---- selecting messages: drag over them, Shift+click to extend, double-click a server line for the lines it came with

    private val selected: MutableSet<Msg> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())
    private var anchor: Msg? = null
    private var dragging = false
    private var lastPress: Msg? = null
    private var lastPressAt = 0L

    /** Lines the server sent together come within a tick or two of each other. */
    private const val BURST_MS = 120L
    private const val DOUBLE_CLICK_MS = 350L

    private fun clearSelection() {
        selected.clear()
        anchor = null
        dragging = false
    }

    /** The shown messages, oldest first. */
    private fun shown(): List<Msg> = cache.map { it.msg }

    private fun press(m: Msg?) {
        val now = System.currentTimeMillis()
        if (m == null) {
            clearSelection()
            return
        }
        val double = m === lastPress && now - lastPressAt < DOUBLE_CLICK_MS
        lastPress = m
        lastPressAt = now
        val from = anchor
        when {
            double -> {
                burst(m)
                dragging = false
            }
            Screen.hasShiftDown() && from != null -> range(from, m)
            else -> {
                selected.clear()
                anchor = m
                dragging = true
            }
        }
    }

    private fun range(from: Msg, to: Msg) {
        val list = shown()
        val a = list.indexOf(from)
        val b = list.indexOf(to)
        selected.clear()
        if (a < 0 || b < 0) return
        for (i in minOf(a, b)..maxOf(a, b)) selected += list[i]
    }

    /** The server's lines around [m] that came with it, as one block. */
    private fun burst(m: Msg) {
        val list = shown()
        val i = list.indexOf(m)
        if (i < 0) return
        fun server(x: Msg) = x.sender == null && !x.dm
        var a = i
        var b = i
        if (server(m)) {
            while (a > 0 && server(list[a - 1]) && list[a].at - list[a - 1].at <= BURST_MS) a--
            while (b < list.lastIndex && server(list[b + 1]) && list[b + 1].at - list[b].at <= BURST_MS) b++
        }
        selected.clear()
        for (k in a..b) selected += list[k]
        anchor = m
    }

    /** While the button is held: the selection to the message under the mouse, scrolling at the pane's edges. */
    private fun drag(my: Int, bottom: Int) {
        if (!dragging) return
        val window = Minecraft.getInstance().window.window
        if (GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) != GLFW.GLFW_PRESS) {
            dragging = false
            return
        }
        if (my < HEADER + 8) scroll = (scroll + 3).coerceIn(0, maxScroll)
        if (my > bottom - 8) scroll = (scroll - 3).coerceIn(0, maxScroll)
        val from = anchor ?: return
        val at = msgAt(my.coerceIn(HEADER, bottom - 1).toDouble()) ?: return
        if (at === from && selected.isEmpty()) return
        range(from, at)
    }

    /** The selection as text, oldest first, a line each. */
    private fun selectionText(plainOnly: Boolean): String =
        shown().filter { it in selected }.joinToString("\n") { if (plainOnly) plain(it) else it.text }

    /** Ctrl+C with messages selected and nothing selected in the input: they are copied. */
    @JvmStatic
    fun copyKey(key: Int, mods: Int, input: EditBox): Boolean {
        if (!focused() || selected.isEmpty() || key != GLFW.GLFW_KEY_C || mods and GLFW.GLFW_MOD_CONTROL == 0) return false
        if (input.highlighted.isNotEmpty()) return false
        Minecraft.getInstance().keyboardHandler.clipboard = selectionText(false)
        return true
    }

    private fun selectionItems(): List<PopupMenu.Item> {
        val mc = Minecraft.getInstance()
        val n = selected.size
        val msgs = shown().filter { it in selected }
        return listOf(
            PopupMenu.Item("Copy $n messages", "⎘") { mc.keyboardHandler.clipboard = selectionText(false) },
            PopupMenu.Item("Copy text only", "⎘") { mc.keyboardHandler.clipboard = selectionText(true) },
            PopupMenu.separator(),
            PopupMenu.Item("Clear selection", "✘") { clearSelection() },
            PopupMenu.Item("Hide these $n exact messages", "⊘", danger = true) {
                Ask.confirm("Hide $n messages?", "These exact lines, now and from then on", "Hide") {
                    msgs.distinctBy { it.text }.forEach { hideExact(it) }
                    clearSelection()
                    cacheKey = emptyList()
                }
            },
        )
    }

    @JvmStatic
    fun scroll(width: Int, height: Int, mx: Double, my: Double, delta: Double): Boolean {
        if (!focused() || mx < left() || mx >= right(width) || my >= bottom(height)) return false
        scroll = (scroll + (delta * LINE * 3).toInt()).coerceIn(0, maxScroll)
        return true
    }

    /** Page Up / Page Down in the open chat. */
    @JvmStatic
    fun page(height: Int, up: Boolean) {
        val by = maxOf(LINE, ((bottom(height) - HEADER) / textScale).toInt() - 3 * LINE)
        scroll = (scroll + if (up) by else -by).coerceIn(0, maxScroll)
    }

    // ---- unfocused: the compact feed

    private const val FADE_MS = 1_000L
    private const val CHAT_BOTTOM = 40

    /** The compact panel's padding, inside its stripe. */
    private const val COMPACT_PAD = 4

    fun renderHud(g: GuiGraphics, delta: Float) {
        val mc = Minecraft.getInstance()
        if (!compact() || mc.options.hideGui || mc.player == null) return
        val visibility = mc.options.chatVisibility().get()
        val height = g.guiHeight()
        if (visibility == ChatVisiblity.HIDDEN) {
            ChatTabBar.chatDrawnAt(0, 0, CHAT_BOTTOM, CHAT_BOTTOM)
            return
        }
        val chat = mc.gui.chat
        val font = mc.font
        val c = Parley.config
        val scale = if (c.compactSize > 0) c.compactSize / 100f else chat.scale.toFloat()
        val w = if (c.compactWidth > 0) c.compactWidth else chat.width
        val now = System.currentTimeMillis()
        val shownMs = c.compactSeconds.coerceAtLeast(1) * 1000L
        val opacity = mc.options.chatOpacity().get() * 0.9 + 0.1
        val bgOpacity = mc.options.textBackgroundOpacity().get()
        val maxLines = if (c.compactLines > 0) c.compactLines else chat.linesPerPage
        val lineH = (9 * (mc.options.chatLineSpacing().get() + 1.0)).toInt()

        // the newest messages the global chat would show, still fresh
        val recent = all.asReversed().asSequence()
            .takeWhile { now - it.at < shownMs }
            // what Global and Server show: the server's lines are what you just did, while playing
            .filter { it.dm || !ActionBarLines.matches(it.text) }
            .filter {
                // DMs too, as lines like the rest: "[Bob -> me] hi" with Bob's face
                (it.dm && Parley.config.dmOverlay) ||
                    DmTabs.belongs(it.text, it.dm, it.player, it.reply, null) ||
                    DmTabs.belongs(it.text, it.dm, it.player, it.reply, DmTabs.server) ||
                    (!it.dm && !Ads.isAd(it.text) && DmTabs.inChannel(it.text))
            }
            .filter { visibility == ChatVisiblity.FULL || it.sender == null }
            .toList()
            // repeats in a row once, the latest kept: newest first here, so the run is put back in order
            .let { newestFirst -> repeats(newestFirst.asReversed()).asReversed() }
            .take(maxLines)

        g.pose().pushPose()
        g.pose().translate(0f, (height - CHAT_BOTTOM).toFloat(), 0f)
        g.pose().scale(scale, scale, 1f)
        // Pane's look: one see-through panel, Parley's stripe down its left, lines fading out of it one by one
        val panelAlpha = (0xE0 * (0.4 + bgOpacity * 1.2).coerceAtMost(1.0)).toInt()
        fun backing(y0: Int, y1: Int, fade: Double, edge: Int) {
            g.fill(0, y0, w + COMPACT_PAD * 2 + 2, y1, Theme.alpha(Theme.PANEL, (panelAlpha * fade).toInt()))
            g.fill(0, y0, 2, y1, Theme.alpha(edge, (255 * fade * opacity).toInt()))
        }
        // a line's stripe: the DMs' color, its channel's (Local's, in place of its "[L] "), or the accent
        fun channel(m: Msg) = when {
            m.dm -> null
            else -> DmTabs.channelOf(m.text) ?: when {
                m.line == null && Ads.channel() && Ads.isAd(m.text) -> DmTabs.ads
                !m.player && DmTabs.serverOn() -> DmTabs.server
                else -> null
            }
        }
        fun edge(m: Msg) = if (m.dm) DM_COLOR else DmTabs.color(channel(m)) ?: Theme.ACCENT
        var y = -COMPACT_PAD
        var lines = 0
        var topFade = 0.0
        recent.firstOrNull()?.let { (m, _) -> backing(y, 0, minOf(1.0, (shownMs - (now - m.at)) / FADE_MS.toDouble()), edge(m)) }
        var topEdge = Theme.ACCENT
        for ((m, times) in recent) {
            val fade = minOf(1.0, (shownMs - (now - m.at)) / FADE_MS.toDouble())
            val alpha = (255 * fade * opacity).toInt()
            if (alpha <= 3) continue
            val faced = m.sender != null
            val indent = COMPACT_PAD + if (faced) 11 else 0
            // the sender's name in the player list's color, as everywhere else
            val sender = m.sender
            val edge = edge(m)
            val ch = channel(m)
            // a DM's lines tinted in the DMs' color, a channel's (not Global's) more faintly in its own
            val tint = when {
                m.dm -> Theme.alpha(DM_COLOR, (0x24 * fade).toInt())
                ch != null -> Theme.alpha(edge, (0x18 * fade).toInt())
                else -> null
            }
            val untagged = ch?.let { DmTabs.tagLength(it, m.text) }?.takeIf { it > 0 }?.let { drop(m.component, it) } ?: m.component
            val colored = if (sender != null) NameColors.colors(sender, untagged)?.let { NameColors.recolor(untagged, sender, it) } ?: untagged else untagged
            val shown = times(if (m.dm) dmLine(m) else colored, times)
            val parts = font.split(shown, w - indent + COMPACT_PAD) +
                (if (shownTranslated(m)) font.split(translation(m), w - indent + COMPACT_PAD) else emptyList())
            for ((i, seq) in parts.withIndex().reversed()) {
                if (lines >= maxLines) break
                y -= lineH
                lines++
                // its stripe, and for a DM's or a channel's lines a tint
                backing(y, y + lineH, fade, edge)
                if (tint != null) g.fill(2, y, w + COMPACT_PAD * 2 + 2, y + lineH, tint)
                topFade = fade
                topEdge = edge
                g.drawString(font, seq, indent + 2, y + (lineH - 8) / 2, (alpha shl 24) or 0xFFFFFF, false)
                if (i == 0 && faced) {
                    com.mojang.blaze3d.systems.RenderSystem.enableBlend()
                    g.setColor(1f, 1f, 1f, alpha / 255f)
                    Slots.face(g, m.sender!!, COMPACT_PAD + 2, y + (lineH - 8) / 2, 8)
                    g.setColor(1f, 1f, 1f, 1f)
                }
            }
            if (lines >= maxLines) break
        }
        // the panel's top edge, as its bottom
        if (lines > 0) {
            backing(y - COMPACT_PAD, y, topFade, topEdge)
            y -= COMPACT_PAD
        } else {
            y = 0
        }
        g.pose().popPose()
        val top = CHAT_BOTTOM + (-y * scale).toInt()
        ChatTabBar.chatDrawnAt(0, ((w + COMPACT_PAD * 2 + 2) * scale).toInt(), CHAT_BOTTOM, top)
    }
}
