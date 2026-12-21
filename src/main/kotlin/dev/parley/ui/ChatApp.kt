package dev.parley.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.pane.Ask
import dev.pane.FlatField
import dev.pane.Hits
import dev.pane.Input
import dev.pane.PopupMenu
import dev.pane.Slots
import dev.pane.Theme
import dev.pane.focus
import dev.pane.press
import dev.pane.type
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
import dev.parley.chat.Links
import dev.parley.chat.Profiles
import dev.parley.chat.Prompts
import dev.parley.chat.ServerSenders
import dev.parley.chat.Speakers
import dev.parley.chat.Translate
import dev.parley.chat.Vibes
import dev.parley.compat.Game
import dev.parley.server.PresetProfile
import net.minecraft.ChatFormatting
import net.minecraft.client.GuiMessageTag
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.entity.player.ChatVisiblity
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
 * in the input is the search until Esc. In the game's look ([ChatFrame.inGame]) the lines are the closed chat's, as the
 * server wrote them, in the same place.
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
        Game.onCommand { commandAt = System.currentTimeMillis() }
    }
    private val all = ArrayDeque<Msg>()

    /** DMs from their tabs, made into messages once. */
    private val fromTabs = java.util.WeakHashMap<DmTabs.Stored, Msg>()

    private fun enabled(): Boolean = Parley.config.chatApp && Parley.active()

    /** The chat is open and drawn here. */
    @JvmStatic
    fun focused(): Boolean = enabled() && Input.screen() is ChatScreen

    internal fun compact(): Boolean = enabled() && Parley.config.compactChat && Input.screen() !is ChatScreen

    /** Whether the game's own chat lines are left undrawn, as drawn here instead. */
    @JvmStatic
    fun hidesVanilla(): Boolean = focused() || compact()

    /** Every new message the chat keeps. */
    @JvmStatic
    fun add(message: Component, tag: GuiMessageTag?) {
        // a chat-history mod's (Chat Patches) lines from before: ours are kept, with when they came
        if (DmTabs.restored(tag)) return
        val now = System.currentTimeMillis()
        val m = Msg(message, tag, now, now - commandAt < REPLY_MS, session)
        all.addLast(m)
        m.sender?.let {
            val style = nameStyle(m, it)
            Profiles.saw(it, Game.hoverText(style), style.clickEvent, m.line?.rank)
        }
        autoTranslate(m)
        while (all.size > KEPT) all.removeFirst()
        if (Parley.active()) ChatHistory.add(m)
    }

    /** Whether [m] is a muted player's, not yours. */
    private fun mutedMsg(m: Msg): Boolean {
        val sender = m.sender ?: return false
        return DmTabs.isMuted(sender) && !sender.equals(Minecraft.getInstance().user.name, ignoreCase = true)
    }

    /** Muted players' messages clicked to be seen. */
    private val revealed = java.util.Collections.newSetFromMap(java.util.WeakHashMap<Msg, Boolean>())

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

    private var search: FlatField? = null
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
        val box = FlatField(Minecraft.getInstance().font, 0, 0, SEARCH_W, 12, "Search")
        box.clearable = true
        box.setMaxLength(100)
        box.setResponder { scroll = 0 }
        search = box
        focusedBox = null
        MembersPanel.opened()
    }

    /** The keys to a box (the search, the find box), or with null back to the input. */
    @JvmStatic
    fun focusBox(box: EditBox?) {
        focusedBox?.focus(false)
        focusedBox = if (focused()) box else null
        focusedBox?.focus(true)
        input?.focus(focusedBox == null)
    }

    /** The keys to a box not the chat's own (a card's), or with false back to the input. */
    @JvmStatic
    fun keysElsewhere(on: Boolean) {
        if (on) focusBox(null)
        input?.focus(!on)
    }

    /** [text] typed into the input where its cursor is, the keys back there. */
    fun insert(text: String) {
        val box = input ?: return
        focusBox(null)
        box.insertText(text)
        box.focus(true)
    }

    /** The keys to the message search, or back to the input. */
    @JvmStatic
    fun focusSearch(on: Boolean) = focusBox(if (on) search else null)

    /** A key while a box has them: Esc clears it, then goes back to the input; Enter and Tab go back too. */
    @JvmStatic
    fun searchKey(key: Int, scan: Int, mods: Int): Boolean {
        val box = focusedBox ?: return false
        when (key) {
            InputConstants.KEY_ESCAPE -> if (box.value.isNotEmpty()) box.value = "" else focusBox(null)
            InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_TAB -> focusBox(null)
            else -> box.press(key, scan, mods)
        }
        return true
    }

    /** A character while a box has the keys: typed there, never in the input. */
    @JvmStatic
    fun searchChar(codePoint: Int, mods: Int): Boolean {
        val box = focusedBox ?: return false
        if (!focused()) return false
        for (c in Character.toChars(codePoint)) box.type(c, mods)
        return true
    }

    /** The chat closed: no search left behind. */
    @JvmStatic
    fun closed() {
        ChannelPalette.close()
        PopupMenu.close()
        UserCards.closed()
        focusedBox = null
        search = null
        MembersPanel.closed()
        input = null
        scroll = 0
        clearSelection()
    }

    private fun matches(m: Msg, q: String): Boolean = q.isBlank() || m.text.contains(q.trim(), ignoreCase = true)

    // ---- focused: the pane

    private const val HEADER = ChatFrame.HEADER

    /** The input's strip at the pane's bottom, and room for the length counter at its end. */
    private const val FIELD = 22
    private const val COUNTER = 36
    private const val SEARCH_W = 110
    private const val FACE = 16
    private const val INDENT = 6 + FACE + 6

    /** A line's height: in the game's look, the game's own. */
    private val LINE get() = if (ChatFrame.inGame()) feedLine() else 10
    private const val GROUP_GAP = 6
    private const val GROUP_MS = 5 * 60_000L

    /** One line each: where the face goes, after the time, and the name after it. */
    private const val COMPACT_FACE = 6 + 25
    private const val COMPACT_NAME = COMPACT_FACE + 8 + 4
    private val TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

    /**
     * A message laid out: whether it opens a group under its sender's [header], its wrapped [lines]; [divider] for
     * the first of a session, a line with when it began above it.
     */
    private class Block(
        val msg: Msg,
        val header: Boolean,
        val lines: List<FormattedCharSequence>,
        val divider: Boolean = false,
        /** The sender as shown: your nick for them, or their name. */
        val name: String? = null,
        /** A muted player's, its text not shown until clicked. */
        val obscured: Boolean = false,
        /** One line each: the time, face and name before the text, on its first line. */
        val compact: Boolean = false,
        /** Where its text starts, from the pane's left. */
        val textX: Int = INDENT,
        /** The game's look: the whole line as the closed chat has it, only a face before it. */
        val flat: Boolean = false,
        /** In the game's look, one more of the same player's in a DM: no face nor name again. */
        val more: Boolean = false,
    ) {
        private val lineHeight = LINE
        val top = if (divider) DIVIDER_H else 0

        /** Where its own area starts, under its divider and a group's gap. */
        val gap = if (header && !compact) GROUP_GAP else if (more) 1 else if (flat) feedGap() else 0
        val height = top + (if (header && !compact) GROUP_GAP + 12 else 0) + lines.size * lineHeight +
            (if (flat) gap else if (compact) 2 else 1)

        /** Its parts as text: the name if it shows (0), then each line (1 on). */
        val parts: List<String> by lazy { listOf(if (header) name ?: "" else "") + lines.map(::plainOf) }
    }

    /** A muted player's message, until clicked. */
    private val MUTED_LINE: Component = Component.literal("Muted message · click to show").withStyle(Style.EMPTY.withColor(Theme.FAINT and 0xFFFFFF).withItalic(true))

    /** A drawn line's text. */
    private fun plainOf(seq: FormattedCharSequence): String {
        val b = StringBuilder()
        seq.accept { _, _, cp ->
            b.appendCodePoint(cp)
            true
        }
        return b.toString()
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
    private class Drawn(val msg: Msg, val seq: FormattedCharSequence, val x: Int, val y: Int, val part: Int, val text: String)

    /** Faces and names drawn, which open the player's card: in the laid-out coordinates. */
    private val nameHits = Hits()

    /** Where each sender's face and name were drawn this frame, laid out as [nameHits]: their small card on hover. */
    private val senders = ArrayList<Pair<IntArray, String>>()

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
        val key = listOf(
            tab, all.size, all.lastOrNull(), tab?.messages()?.lastOrNull(), DmTabs.pendingVersion, query, width, searching,
            Translate.version, translatedVersion, Parley.config.muted.hashCode(), Parley.config.muteMode, revealed.size,
            Parley.config.messageLayout, ChatFrame.inGame(), LINE,
        )
        if (key == cacheKey) return cache
        // a muted player's messages: kept, and hidden if the settings say so
        val hide = Parley.config.muteMode == ParleyConfig.MuteMode.HIDE
        val compact = Parley.config.messageLayout == ParleyConfig.MessageLayout.COMPACT
        val msgs = channel().filter { (!searching || matches(it, query)) && !(hide && mutedMsg(it)) }.takeLast(400)
        val out = ArrayList<Block>(msgs.size)
        var prev: Msg? = null
        for ((m, times) in repeats(msgs)) {
            val sender = m.sender
            val divider = !searching && newSession(prev, m)
            val grouped = sender != null && prev != null && prev.sender.equals(sender, ignoreCase = true) &&
                m.at - prev.at < GROUP_MS && !searching && !divider
            val obscured = mutedMsg(m) && m !in revealed
            if (ChatFrame.inGame()) {
                val textX = feedIndent(m)
                // a DM's tab says who it is with: a name before the first of a run, no arrows
                val direct = sender != null && tab != null && !tab.isCustom
                val mine = m.line?.type == ChatLine.Type.SENT
                val said = when {
                    !direct -> feedLine(m)
                    grouped -> body(m)
                    else -> {
                        val name = if (mine) Component.literal(YOU).withStyle(ChatFormatting.GRAY) else NameColors.text(sender!!, DmTabs.nick(sender) ?: sender, m.component)
                        Component.empty().append(name).append(Component.literal(": ").withStyle(ChatFormatting.GRAY)).append(body(m))
                    }
                }
                val line = if (obscured) MUTED_LINE else times(Links.mark(said), times)
                val lines = font.split(line, width - textX - COMPACT_PAD).toMutableList()
                if (shownTranslated(m) && !obscured) lines += font.split(translation(m), width - textX - COMPACT_PAD)
                val label = sender?.let { if (mine && direct) YOU else if (m.dm && !mine) DmTabs.nick(it) ?: it else it }
                out += Block(m, false, lines, divider, label, obscured, compact = true, textX = textX, flat = true, more = direct && grouped)
                prev = m
                continue
            }
            val body = if (obscured) MUTED_LINE else times(Links.mark(if (sender != null) body(m) else m.component), times)
            val label = sender?.let { if (it.equals(Minecraft.getInstance().user.name, ignoreCase = true)) it else DmTabs.nick(it) ?: it }
            // one line each: the text after the time, the face and the name, wrapped lines under its start
            val textX = when {
                !compact -> INDENT
                label != null -> COMPACT_NAME + font.width(label) + 4
                else -> COMPACT_NAME
            }.coerceAtMost(width / 2)
            val lines = font.split(body, width - textX - 6).toMutableList()
            if (shownTranslated(m) && !obscured) lines += font.split(translation(m), width - textX - 6)
            out += Block(m, sender != null && (compact || !grouped), lines, divider, label, obscured, compact, textX)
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

    /**
     * A DM as a compact line: "Bob ✉ hi" received, "→ Bob: hi" sent (your face is before it), the name in its color (or nick), without the
     * server's "[Bob -> me] ".
     */
    private fun dmLine(m: Msg): Component {
        val line = m.line ?: return m.component
        val name = line.username ?: return m.component
        val body = line.message?.let { drop(m.component, m.text.length - it.length) } ?: return m.component
        val who = NameColors.text(name, DmTabs.nick(name) ?: name, m.component)
        val mark = Component.literal(" ✉ ").withStyle { it.withColor(Theme.PURPLE and 0xFFFFFF) }
        return if (line.type == ChatLine.Type.SENT) {
            Component.empty().append(Component.literal("→ ").withStyle { it.withColor(Theme.PURPLE and 0xFFFFFF) }).append(who)
                .append(Component.literal(": ").withStyle(ChatFormatting.GRAY)).append(body)
        } else {
            Component.empty().append(who).append(mark).append(body)
        }
    }

    /** The message, followed by "(x2)" if it came twice in a row. */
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

    private fun left(): Int = ChatTabBar.sideWidth().let { if (it > 0) it + 1 else 0 }

    private fun right(width: Int): Int = width - MembersPanel.width(width).let { if (it > 0) it + 1 else 0 }

    /** Where the messages end: over the input's field; in the game's look over the hotbar, as the closed chat's. */
    private fun bottom(height: Int) = height - if (ChatFrame.inGame()) CHAT_BOTTOM else FIELD

    /** Whether the open chat's input is in the app's own field, not where the game has it. */
    @JvmStatic
    fun ownInput(): Boolean = focused() && !ChatFrame.gameLook()

    private var moved = false

    /** How much higher than vanilla's the completion list goes, to clear the field's frame. */
    const val SUGGESTIONS_LIFT = 5

    /** Each frame the chat is open, first: its input inside the pane, as wide as it; back where it was without the app. */
    @JvmStatic
    fun layout(width: Int, height: Int, input: EditBox) {
        ChatFrame.update(width, height)
        if (ownInput()) {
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
        nameHits.clear()
        senders.clear()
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
        val game = ChatFrame.inGame()
        if (game) {
            g.fill(x0, HEADER, x1, bottom, ChatFrame.gameBack())
            // out of Global, the whole of it in the channel's color, as its lines are in the closed chat
            if (tab != null) {
                g.fill(x0, HEADER, x1, bottom, Theme.alpha(ChatFrame.color(), 0x14))
                g.fill(x0, HEADER, x0 + 2, bottom, ChatFrame.color())
            }
        } else {
            g.fill(x0, 0, x1, height, ChatFrame.background())
            // the input's box as the header's are: the channel's color under it while it has the keys
            g.fill(x0 + 6, height - 19, x1 - 6, height - 3, Theme.FIELD)
            if (input?.isFocused != false) g.fill(x0 + 6, height - 4, x1 - 6, height - 3, ChatFrame.color())
        }
        header(g, font, x0, x1, tab, mx, my)

        // the messages at the text size: the pane's bottom left stays, the rest laid out as if it were bigger or smaller
        textScale = if (game) feedScale() else Parley.config.textSize.coerceIn(50, 200) / 100f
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
            if (b.flat) {
                ly += b.gap
                flat(g, font, b, x0, ly)
            } else if (b.compact) {
                // one line each: the time, then the face and name before the text, on its first line
                Theme.big(g, font, TIME.format(Instant.ofEpochMilli(m.at)), x0 + 6f, ly + 1.5f, Theme.FAINT, 0.75f, false)
                val sender = m.sender
                if (b.header && sender != null) {
                    val label = b.name ?: sender
                    val nx = x0 + COMPACT_NAME
                    Slots.face(g, sender, x0 + COMPACT_FACE, ly, 8)
                    val nameSeq = Component.empty().withStyle(nameStyle(m, sender)).append(NameColors.text(sender, label, m.component)).visualOrderText
                    highlight(g, font, m, 0, label, nx, ly)
                    g.drawString(font, nameSeq, nx, ly, Theme.TEXT, false)
                    drawn += Drawn(m, nameSeq, nx, ly, 0, label)
                    nameHits.add(x0 + COMPACT_FACE, ly, 8, 8) { UserCards.open(sender) }
                    nameHits.add(nx, ly, font.width(label), 9) { UserCards.open(sender) }
                    senders += intArrayOf(x0 + COMPACT_FACE, ly - 1, nx + font.width(label), ly + 9) to sender
                }
            } else if (b.header) {
                ly += GROUP_GAP
                val sender = m.sender!!
                Slots.face(g, sender, x0 + 6, ly + 1, FACE)
                val label = b.name ?: sender
                var nx = x0 + INDENT
                // the name keeps the hover the server gave it, which the body drops with its prefix; a click opens their card
                val name = Component.empty().withStyle(nameStyle(m, sender)).append(NameColors.text(sender, label, m.component))
                val nameSeq = name.visualOrderText
                highlight(g, font, m, 0, label, nx, ly + 1)
                g.drawString(font, nameSeq, nx, ly + 1, Theme.TEXT, false)
                drawn += Drawn(m, nameSeq, nx, ly + 1, 0, label)
                nameHits.add(x0 + 6, ly + 1, FACE, FACE) { UserCards.open(sender) }
                nameHits.add(nx, ly, font.width(label), 10) { UserCards.open(sender) }
                senders += intArrayOf(x0 + 6, ly, nx + font.width(label), ly + 10) to sender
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
            areas += Area(m, y + b.gap, y + b.height - b.top)
            val hoveredBlock = lmx in x0 until right && lmy >= y && lmy < y + b.height - b.top
            if (hoveredBlock && !PopupMenu.isOpen()) g.fill(x0, y + b.gap, right, y + b.height - b.top, Theme.HOVER)
            if (hoveredBlock && !b.header && !b.compact && m.sender != null) {
                Theme.big(g, font, TIME.format(Instant.ofEpochMilli(m.at)), x0 + 4f, ly + 2f, Theme.FAINT, 0.6f, false)
            }
            for ((i, seq) in b.lines.withIndex()) {
                val text = b.parts[i + 1]
                val ty = if (b.flat) ly + (LINE - 8) / 2 else ly
                highlight(g, font, m, i + 1, text, x0 + b.textX, ty)
                g.drawString(font, seq, x0 + b.textX, ty, Theme.TEXT, b.flat)
                drawn += Drawn(m, seq, x0 + b.textX, ly, i + 1, text)
                ly += LINE
            }
            // when it was said, at its end, only while the mouse is on it: the game's chat has no times
            if (b.flat && hoveredBlock && !PopupMenu.isOpen()) {
                val time = TIME.format(Instant.ofEpochMilli(m.at))
                val tw = (font.width(time) * 0.75f).toInt() + 6
                val ty = y + b.gap
                g.fill(right - tw, ty, right, ty + LINE, Theme.TOOLTIP)
                Theme.big(g, font, time, right - tw + 3f, ty + (LINE - 6) / 2f, Theme.MUTED, 0.75f, false)
            }
        }
        g.pose().popPose()
        if (blocks.isEmpty()) {
            val empty = if (searching) "Nothing found" else "No messages yet"
            g.drawString(font, empty, x0 + (paneW - font.width(empty)) / 2, (HEADER + bottom) / 2, Theme.FAINT, false)
        }
        g.disableScissor()
        if (game) peek(g, font, mx, my) else peekBox = null
        prompts(g, font, x0, x1, mx, my)
        drag(font, mx, my, bottom)
        // scrolled up: the way back down
        if (scroll > 0) {
            val text = "▼ Newer messages"
            val w = font.width(text) + 8
            val bx = x1 - w - 6
            g.fill(bx, bottom - 14, bx + w, bottom - 2, if (game) Theme.TOOLTIP else Theme.ACCENT)
            g.drawString(font, text, bx + 4, bottom - 12, if (game) Theme.YELLOW else Theme.TEXT, game)
        }
        g.pose().popPose()
        if (!PopupMenu.isOpen()) {
            // on a name or face, their small card under it in place of the server's text; not while selecting
            val hit = senders.lastOrNull { (r, _) -> sx(mx.toDouble()) >= r[0] && sx(mx.toDouble()) < r[2] && sy(my.toDouble()) >= r[1] && sy(my.toDouble()) < r[3] }
            if (hit != null) {
                val (r, sender) = hit
                if (!dragging) UserCards.hovering(sender, screenX(r[0]), screenY(r[1]), screenX(r[2]), screenY(r[3]), UserCards.Side.BELOW)
            } else {
                val style = styleAt(font, mx.toDouble(), my.toDouble())
                val url = style?.let { Game.url(it) }
                if (url != null) {
                    // where a link goes, by its line
                    val y = sy(my.toDouble())
                    val line = drawn.lastOrNull { y >= it.y && y < it.y + LINE }
                    if (line != null && !dragging) LinkCard.hovering(url, mx + ChatFrame.x, screenY(line.y), screenY(line.y + LINE))
                } else if (style != null) {
                    g.renderComponentHoverEffect(font, style, mx, my)
                }
            }
        }
    }

    /** The game's look, a message's own beside its text: its channel's stripe, the sender's face, its name to hover and click. */
    private fun flat(g: GuiGraphics, font: Font, b: Block, x0: Int, y: Int) {
        val m = b.msg
        // Global can have other channels' lines; another tab has its stripe already
        if (DmTabs.selected() == null) feedEdge(m)?.let { g.fill(x0, y, x0 + 2, y + b.lines.size * LINE, it) }
        if (b.more) return
        val sender = m.sender ?: return
        val fx = x0 + feedFace()
        Slots.face(g, sender, fx, y + (LINE - 8) / 2, 8)
        nameHits.add(fx, y, 8, LINE) { UserCards.open(sender) }
        senders += intArrayOf(fx, y, fx + 8, y + LINE) to sender
        val first = b.parts.getOrNull(1) ?: return
        val label = b.name ?: return
        val at = first.indexOf(label, ignoreCase = true)
        if (at < 0 || b.obscured) return
        val nx = x0 + b.textX + font.width(first.substring(0, at))
        val nw = font.width(first.substring(at, at + label.length))
        nameHits.add(nx, y, nw, LINE) { UserCards.open(sender) }
        senders += intArrayOf(nx, y, nx + nw, y + LINE) to sender
    }

    /** The prompts' buttons, as drawn this frame, to click. */
    private val promptButtons = Hits()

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
            g.fill(bx0, y, bx1, y + PROMPT_H, Theme.CARD)
            g.fill(bx0, y, bx0 + 2, y + PROMPT_H, p.color)
            var tx = bx0 + 7
            if (p.face != null) {
                Slots.face(g, p.face, tx, y + 5, 16)
                tx += 21
            }
            // the buttons, right to left
            var right = bx1 - 5
            for (a in p.actions.asReversed()) {
                val w = font.width(a.label) + 14
                right -= w
                promptButtons.button(g, font, a.label, right, y + 6, mx, my, a.primary, w) { Prompts.answer(p, a) }
                right -= 4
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
        if (ChatFrame.inGame()) {
            // the tabs say where we are ([ChatTabBar]); only the search's box, while it is used
            val box = search?.takeIf { searchShown() } ?: return
            val (sx0, sy0, sx1, sy1) = searchBox(x1)
            box.place(sx0, sy0, sx1 - sx0, sy1 - sy0)
            box.render(g, mx, my, 0f)
            return
        }
        ChatFrame.headerLine(g, x0, x1)
        var x = x0 + 8
        if (tab != null && !tab.isCustom) {
            g.drawString(font, "@", x, 5, Theme.FAINT, false)
            x += font.width("@") + 3
            g.drawString(font, DmTabs.label(tab), x, 5, Theme.TEXT, false)
            x += font.width(DmTabs.label(tab)) + 6
            val online = DmTabs.isOnline(tab.name)
            g.fill(x, 8, x + 4, 12, if (online) Theme.GREEN else Theme.FAINT)
        } else {
            g.drawString(font, "#", x, 5, Theme.FAINT, false)
            x += font.width("#") + 3
            g.drawString(font, tab?.name ?: "Global", x, 5, Theme.TEXT, false)
        }
        val box = search ?: return
        val (sx0, sy0, sx1, sy1) = searchBox(x1)
        box.place(sx0, sy0, sx1 - sx0, sy1 - sy0)
        box.render(g, mx, my, 0f)
        // what it found; empty, the shortcut
        if (box.value.isNotEmpty()) {
            val label = "${cache.size} found"
            g.drawString(font, label, sx0 - 6 - font.width(label), 5, Theme.YELLOW, false)
        } else if (!searchFocused) {
            Theme.big(g, font, "Ctrl+F", sx1 - 4 - font.width("Ctrl+F") * 0.6f, sy0 + 3.5f, Theme.FAINT, 0.6f, false)
        }
    }

    /** The search box in the header, by the pane's right edge. */
    private fun searchBox(x1: Int): IntArray {
        // the game's look: left of the strip's gear
        val end = if (ChatFrame.inGame()) x1 - 16 else x1 - 6
        return intArrayOf(end - SEARCH_W, ChatFrame.BOX_TOP, end, ChatFrame.BOX_BOTTOM)
    }

    /** Whether the search's box is there: always in the app's header, in the game's look only while it is used. */
    fun searchShown(): Boolean = !ChatFrame.inGame() || searchFocused || searching

    /** What is left of the search's box while it is there, else [end]. */
    fun searchLeft(end: Int): Int = if (searchShown()) searchBox(ChatFrame.w)[0] else end

    private fun styleAt(font: Font, mx: Double, my: Double): Style? {
        val x = sx(mx)
        val y = sy(my)
        // the last that starts before the mouse: a name and its message's text can share a line
        val d = drawn.lastOrNull { y >= it.y && y < it.y + LINE && x >= it.x } ?: return null
        return Game.styleAt(font, d.seq, (x - d.x).toInt())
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

    /** A laid-out point back on the screen, the frame's place added. */
    private fun screenX(x: Int): Int = ChatFrame.x + (originX + (x - originX) * textScale).toInt()

    private fun screenY(y: Int): Int = ChatFrame.y + (originY + (y - originY) * textScale).toInt()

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

    /**
     * A message's right-click menu, short as Discord's: their card, a DM, one Copy (what is selected, else the
     * message), translate; the rest in Hide and Sort, menus of their own.
     */
    private fun items(screen: ChatScreen, m: Msg): List<PopupMenu.Item> {
        val mc = Minecraft.getInstance()
        val out = ArrayList<PopupMenu.Item>()
        val sender = m.sender
        val other = sender != null && !sender.equals(mc.user.name, ignoreCase = true)
        // what is selected, when this message is in it
        val selectedHere = selectedMsgs().any { it === m }
        val many = if (selectedHere) selectedMsgs() else listOf(m)
        if (sender != null) out += PopupMenu.Item("Profile", "☺") { UserCards.open(sender) }
        if (other) {
            out += PlayerMenu.dm(sender)
            out += PopupMenu.Item("Mention", "@") {
                input?.insertText("$sender ")
                focusSearch(false)
            }
        }
        out += PopupMenu.separator()
        out += PopupMenu.Item("Copy", "⎘") {
            mc.keyboardHandler.clipboard = if (selectedHere) selectionText() else plain(m)
        }
        if (m !in revealed || !mutedMsg(m)) {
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
        }
        if (mutedMsg(m) && m in revealed) out += PopupMenu.Item("Obscure again", "◌") { revealed -= m }
        if (other) {
            out += PopupMenu.Item(if (DmTabs.isMuted(sender)) "Unmute" else "Mute", "♪", danger = !DmTabs.isMuted(sender)) { DmTabs.toggleMute(sender) }
        }

        // where it goes: the server's or a player's, spam or not
        val sort = ArrayList<PopupMenu.Item>()
        val line = m.line
        if (line != null && ServerSenders.markedByHand(line)) {
            sort += PopupMenu.Item("Not a server message", "⚙") { ServerSenders.unmark(line) }
        } else if (line != null && m.player && !line.username.equals(mc.user.name, ignoreCase = true)) {
            sort += PopupMenu.Item("Server message", "⚙") { ServerSenders.mark(line) }
        }
        if (!m.dm && Ads.markable(m.text)) {
            sort += if (Ads.isAd(m.text)) PopupMenu.Item("Not spam", "✔") { Ads.unmark(m.text) } else PopupMenu.Item("Spam", "⚠") { Ads.mark(m.text) }
        }
        // no preset reads this server's chat: this line can teach it
        if (Parley.profile() !is PresetProfile && mc.currentServer != null) {
            sort += PopupMenu.Item("Teach Parley this chat…", "✎") { Input.open(PresetScreen(screen, m.component)) }
        }
        if (!m.player && !m.dm) {
            sort += PopupMenu.Item("In the action bar…", "▭") {
                Input.open(FilterScreen(screen, Game.line(m.component, m.tag), actionBar = true))
            }
        }

        // hidden: from view only, kept in the history
        val hide = ArrayList<PopupMenu.Item>()
        val n = many.distinctBy { it.text }.size
        hide += PopupMenu.Item(if (n > 1) "These $n exact messages" else "This exact message", "⊘") {
            Ask.confirm(if (n > 1) "Hide $n messages?" else "Hide this message?", if (n > 1) "These exact lines, now and from then on" else Theme.fit(mc.font, m.text, 300), "Hide") {
                many.distinctBy { it.text }.forEach { hideExact(it) }
                clearSelection()
                cacheKey = emptyList()
            }
        }
        hide += PopupMenu.Item("Messages like this…", "⊘") {
            Input.open(FilterScreen(screen, Game.line(m.component, m.tag)))
        }
        out += PopupMenu.separator()
        PopupMenu.sub("Sort as", "⚙", sort)?.let { out += it }
        PopupMenu.sub("Hide", "⊘", hide, danger = true)?.let { out += it }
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
        if (searchShown() && mx >= sx0 && mx < sx1 && my >= sy0 && my < sy1) {
            focusSearch(true)
            search?.mouseClicked(mx, my, button)
            return true
        }
        if (focusedBox != null) focusBox(null)
        if (button == InputConstants.MOUSE_BUTTON_LEFT && promptButtons.click(mx, my)) return true
        if (mx < left() || mx >= right(width) || my >= bottom(height)) return false
        // the game's look: Global's preview opens it; its tabs' strip, and the game over it
        val global = peekBox
        if (ChatFrame.inGame() && global != null && my >= global[0] && my < global[1]) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) DmTabs.select(null)
            return true
        }
        if (ChatFrame.inGame() && my < HEADER) return false
        if (scroll > 0 && my >= bottom(height) - 14 && mx >= right(width) - 110) {
            scroll = 0
            return true
        }
        when (button) {
            InputConstants.MOUSE_BUTTON_LEFT -> {
                // a face or name: their card; a link; anywhere else, the start of a selection
                if (nameHits.click(sx(mx), sy(my))) return true
                val style = styleAt(mc.font, mx, my)
                if (style == null || !Game.click(style)) press(mc.font, mx, my)
            }
            InputConstants.MOUSE_BUTTON_MIDDLE -> msgAt(my)?.let { Input.open(FilterScreen(screen, Game.line(it.component, it.tag))) }
            InputConstants.MOUSE_BUTTON_RIGHT -> msgAt(my)?.let {
                // titled with who wrote it, so the menu says whose it is
                val title = it.sender?.let { s -> DmTabs.nick(s) ?: s }
                PopupMenu.open(title, items(screen, it), mx.toInt() + ChatFrame.x, my.toInt() + ChatFrame.y) {
                    // what it changed shows at once
                    cacheKey = emptyList()
                    mc.gui.chat.rescaleChat()
                }
            }
        }
        return true
    }

    // ---- selecting text: drag over it, names too, across messages; Shift+click extends, double-click takes a message

    /** A place in the text: a message, its part (0 its name, 1 on its lines), a character. */
    private data class Pos(val msg: Msg, val part: Int, val char: Int)

    private var selFrom: Pos? = null
    private var selTo: Pos? = null
    private var dragging = false
    private var lastPress: Msg? = null
    private var lastPressAt = 0L

    private const val DOUBLE_CLICK_MS = 350L

    private fun clearSelection() {
        selFrom = null
        selTo = null
        dragging = false
    }

    /** The shown messages, oldest first. */
    private fun shown(): List<Msg> = cache.map { it.msg }

    private fun order(p: Pos): Long {
        val i = cache.indexOfFirst { it.msg === p.msg }
        return (i.toLong() shl 32) or (p.part.toLong() shl 20) or p.char.toLong()
    }

    /** The selection, first place first; null for none. */
    private fun selection(): Pair<Pos, Pos>? {
        val a = selFrom ?: return null
        val b = selTo ?: return null
        if (a == b) return null
        return if (order(a) <= order(b)) a to b else b to a
    }

    /** Which characters of a message's part are selected, if any. */
    private fun selectedRange(m: Msg, part: Int, length: Int): IntRange? {
        val (a, b) = selection() ?: return null
        val at = order(Pos(m, part, 0))
        val start = if (order(a) <= at) 0 else if (a.msg === m && a.part == part) a.char else return null
        val end = if (order(b) >= order(Pos(m, part, length))) length else if (b.msg === m && b.part == part) b.char else return null
        return if (end > start) start until end else null
    }

    /** Under a part's text where it is selected: the selection's color. */
    private fun highlight(g: GuiGraphics, font: Font, m: Msg, part: Int, text: String, x: Int, y: Int) {
        val r = selectedRange(m, part, text.length) ?: return
        val x0 = x + font.width(text.substring(0, r.first))
        val x1 = x + font.width(text.substring(0, r.last + 1))
        g.fill(x0, y - 1, x1, y + 9, Theme.alpha(Theme.ACCENT, 0x70))
    }

    /** The place in the text at the mouse; with [nearest], the closest line's when between lines. */
    private fun posAt(font: Font, mx: Double, my: Double, nearest: Boolean): Pos? {
        val x = sx(mx)
        val y = sy(my)
        val line = drawn.filter { y >= it.y - 1 && y < it.y + LINE - 1 }
        val d = line.lastOrNull { x >= it.x - 2 } ?: (if (nearest) line.firstOrNull() else null)
            ?: if (nearest) drawn.minByOrNull { kotlin.math.abs(it.y + 4 - y) } else null
        d ?: return null
        val dx = x - d.x
        var char = 0
        while (char < d.text.length && font.width(d.text.substring(0, char + 1)) - font.width(d.text[char].toString()) / 2.0 < dx) char++
        return Pos(d.msg, d.part, char)
    }

    private fun press(font: Font, mx: Double, my: Double) {
        val now = System.currentTimeMillis()
        val at = posAt(font, mx, my, nearest = false)
        val m = at?.msg ?: msgAt(my)
        if (m == null) {
            clearSelection()
            return
        }
        // a muted message: a click shows it
        if (mutedMsg(m) && m !in revealed) {
            revealed += m
            return
        }
        val double = m === lastPress && now - lastPressAt < DOUBLE_CLICK_MS
        lastPress = m
        lastPressAt = now
        when {
            double -> {
                // the whole message, its name and all
                val parts = cache.firstOrNull { it.msg === m }?.parts ?: return
                selFrom = Pos(m, if (parts[0].isEmpty()) 1 else 0, 0)
                selTo = Pos(m, parts.lastIndex, parts.last().length)
                dragging = false
            }
            Input.shift() && selFrom != null && at != null -> selTo = at
            else -> {
                selFrom = at
                selTo = at
                dragging = at != null
            }
        }
    }

    /** While the button is held: the selection to the text under the mouse, scrolling at the pane's edges. */
    private fun drag(font: Font, mx: Int, my: Int, bottom: Int) {
        if (!dragging) return
        if (!Input.leftHeld()) {
            dragging = false
            return
        }
        // over a card: no mouse here this frame, the selection stays as it was
        if (mx < -1000) return
        if (my < HEADER + 8) scroll = (scroll + 3).coerceIn(0, maxScroll)
        if (my > bottom - 8) scroll = (scroll - 3).coerceIn(0, maxScroll)
        posAt(font, mx.toDouble(), my.coerceIn(HEADER, bottom - 1).toDouble(), nearest = true)?.let { selTo = it }
    }

    /** The messages the selection is in, oldest first. */
    private fun selectedMsgs(): List<Msg> {
        val (a, b) = selection() ?: return emptyList()
        val i = cache.indexOfFirst { it.msg === a.msg }
        val j = cache.indexOfFirst { it.msg === b.msg }
        if (i < 0 || j < 0) return emptyList()
        return cache.subList(i, j + 1).map { it.msg }
    }

    /** The selected text: "Name: text" for a message whose name is in it, a line each; wrapped lines joined. */
    private fun selectionText(): String {
        val out = ArrayList<String>()
        for (block in cache) {
            val parts = block.parts
            val name = selectedRange(block.msg, 0, parts[0].length)?.let { parts[0].substring(it.first, it.last + 1) }
            val body = (1..parts.lastIndex).mapNotNull { p -> selectedRange(block.msg, p, parts[p].length)?.let { parts[p].substring(it.first, it.last + 1) } }
                .joinToString(" ").replace(Regex(" {2,}"), " ")
            when {
                name != null && body.isNotEmpty() -> out += "$name: $body"
                name != null -> out += name
                body.isNotEmpty() -> out += body
            }
        }
        return out.joinToString("\n")
    }

    /** Ctrl+C with text selected and nothing selected in the input: it is copied. */
    @JvmStatic
    fun copyKey(key: Int, mods: Int, input: EditBox): Boolean {
        if (!focused() || selection() == null || key != InputConstants.KEY_C || mods and Input.MOD_CONTROL == 0) return false
        if (input.highlighted.isNotEmpty()) return false
        Minecraft.getInstance().keyboardHandler.clipboard = selectionText()
        return true
    }

    @JvmStatic
    fun scroll(width: Int, height: Int, mx: Double, my: Double, delta: Double): Boolean {
        if (!focused()) return false
        // the game's look: from anywhere, as the game's chat
        if (!ChatFrame.inGame() && (mx < left() || mx >= right(width) || my >= bottom(height))) return false
        scroll = (scroll + (delta * LINE * 3).toInt()).coerceIn(0, maxScroll)
        return true
    }

    /** Page Up / Page Down in the open chat. */
    @JvmStatic
    fun page(height: Int, up: Boolean) {
        val by = maxOf(LINE, ((bottom(height) - HEADER) / textScale).toInt() - 3 * LINE)
        scroll = (scroll + if (up) by else -by).coerceIn(0, maxScroll)
    }

    // ---- the game's look: Global's latest lines over the tabs, while another channel or a DM is open

    private const val PEEK_LINES = 4
    private const val PEEK_HEAD = 9
    private const val PEEK_GAP = 4

    /** The room kept for it over the open chat. */
    const val PEEK_ROOM = 62

    /** Its top and bottom as drawn this frame, in the frame's coordinates (over it, so negative): a click opens Global. */
    private var peekBox: IntArray? = null

    private fun peek(g: GuiGraphics, font: Font, mx: Int, my: Int) {
        val before = peekBox
        peekBox = null
        if (DmTabs.selected() == null) return
        val room = ((ChatFrame.y - PEEK_GAP - 2) / textScale).toInt()
        val max = minOf(PEEK_LINES, (room - PEEK_HEAD - 3) / LINE)
        if (max < 1) return
        val recent = all.asReversed().asSequence()
            .filter { !it.dm && !mutedMsg(it) && !ActionBarLines.matches(it.text) && DmTabs.belongs(it.text, it.dm, it.player, it.reply, null) }
            .take(max).toList()
        // the newest at the bottom, a long one's first lines left out if they don't fit
        val rows = ArrayList<Triple<FormattedCharSequence, Msg, Boolean>>()
        for ((m, times) in repeats(recent.asReversed()).asReversed()) {
            val parts = font.split(times(feedLine(m), times), feedWidth() - feedIndent(m) - COMPACT_PAD)
            for ((i, seq) in parts.withIndex().reversed()) if (rows.size < max) rows += Triple(seq, m, i == 0)
        }
        if (rows.isEmpty()) return
        val h = PEEK_HEAD + rows.size * LINE + 3
        val box = intArrayOf(-PEEK_GAP - (h * textScale).toInt(), -PEEK_GAP)
        peekBox = box
        val over = before != null && mx in 0 until ChatFrame.w && my >= box[0] && my < box[1] && !PopupMenu.isOpen()
        val text = Theme.alpha(Theme.TEXT, if (over) 0xFF else 0xC0)
        g.pose().pushPose()
        g.pose().translate(0f, -PEEK_GAP.toFloat(), 0f)
        g.pose().scale(textScale, textScale, 1f)
        g.fill(0, -h, feedWidth(), 0, ChatFrame.gameBack(if (over) 1.0 else 0.7))
        Theme.big(g, font, "Global", feedFace().toFloat(), -h + 3f, if (over) Theme.LIT else Theme.MUTED, 0.75f, true)
        var y = -3
        for ((seq, m, first) in rows) {
            y -= LINE
            if (first) m.sender?.let { Slots.face(g, it, feedFace(), y + (LINE - 8) / 2, 8) }
            g.drawString(font, seq, feedIndent(m), y + (LINE - 8) / 2, text, true)
        }
        g.pose().popPose()
    }

    // ---- unfocused: the compact feed

    private const val FADE_MS = 1_000L

    /** How far over the screen's bottom the closed chat's lines end, as the game's do. */
    const val CHAT_BOTTOM = 40

    /** The closed chat's text size. */
    fun feedScale(): Float = Parley.config.compactSize.let { if (it > 0) it / 100f else Game.chatScale().toFloat() }

    /** Its lines' width, unscaled, without the padding. */
    private fun feedText(): Int = Parley.config.compactWidth.let { if (it > 0) it else Game.chatWidth() }

    /** Its panel's width, unscaled. */
    fun feedWidth(): Int = feedText() + COMPACT_PAD * 2 + if (ChatFrame.gameLook()) 8 else 2

    /** A line's height in it; in the game's look a little more than the game's. */
    private fun feedLine(): Int =
        (9 * (Minecraft.getInstance().options.chatLineSpacing().get() + 1.0)).toInt() + if (ChatFrame.gameLook()) 1 else 0

    /** Between two messages: in the game's look, some room, so each is seen as one. */
    private fun feedGap(): Int = if (ChatFrame.gameLook()) 3 else 0

    /** Where a sender's face is in it. */
    private fun feedFace(): Int = COMPACT_PAD + if (ChatFrame.gameLook()) 4 else 2

    /** Who your own messages are from, in a DM in the game's look. */
    private const val YOU = "You"

    /** Where a message's text starts in it: after the sender's face, if a player wrote it. */
    private fun feedIndent(m: Msg): Int = feedFace() + if (m.sender == null) 0 else if (ChatFrame.gameLook()) 13 else 11

    /** The channel a line is from, null for Global's and DMs. */
    private fun feedChannel(m: Msg) = when {
        m.dm -> null
        else -> DmTabs.channelOf(m.text) ?: when {
            m.line == null && Ads.channel() && Ads.isAd(m.text) -> DmTabs.ads
            !m.player && DmTabs.serverOn() -> DmTabs.server
            else -> null
        }
    }

    /** A line's stripe: the DMs' color, its channel's (Local's, in place of its "[L] "); none for Global's. */
    private fun feedEdge(m: Msg): Int? = if (m.dm) Theme.PURPLE else feedChannel(m)?.let { DmTabs.color(it) ?: Theme.ACCENT }

    /** A message as one line: as the server wrote it, less its channel's tag, the name in the player list's color. */
    private fun feedLine(m: Msg): Component {
        if (m.dm) return dmLine(m)
        val untagged = feedChannel(m)?.let { DmTabs.tagLength(it, m.text) }?.takeIf { it > 0 }?.let { drop(m.component, it) } ?: m.component
        val sender = m.sender ?: return untagged
        return NameColors.colors(sender, untagged)?.let { NameColors.recolor(untagged, sender, it) } ?: untagged
    }

    /** The compact panel's padding, inside its stripe. */
    private const val COMPACT_PAD = 4

    fun renderHud(g: GuiGraphics) {
        val mc = Minecraft.getInstance()
        if (!compact() || Game.hudHidden() || mc.player == null) return
        val visibility = mc.options.chatVisibility().get()
        val height = g.guiHeight()
        if (visibility == ChatVisiblity.HIDDEN) {
            ChatTabBar.chatDrawnAt(0, CHAT_BOTTOM, CHAT_BOTTOM)
            return
        }
        val font = mc.font
        val c = Parley.config
        val scale = feedScale()
        val w = feedText()
        val now = System.currentTimeMillis()
        val shownMs = c.compactSeconds.coerceAtLeast(1) * 1000L
        val opacity = mc.options.chatOpacity().get() * 0.9 + 0.1
        val bgOpacity = mc.options.textBackgroundOpacity().get()
        val maxLines = if (c.compactLines > 0) c.compactLines else mc.gui.chat.linesPerPage
        val lineH = feedLine()
        val game = ChatFrame.gameLook()

        // the newest messages the global chat would show, still fresh
        val recent = all.asReversed().asSequence()
            .takeWhile { now - it.at < shownMs }
            // what Global and Server show: the server's lines are what you just did, while playing
            .filter { it.dm || !ActionBarLines.matches(it.text) }
            // muted players: not while playing
            .filter { !mutedMsg(it) }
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
        // Pane's look: one see-through panel, lines fading out of it one by one; a stripe down its left and a tint only on
        // a channel's or a DM's lines, so Global's are plain and a color says the line is from elsewhere
        val panelAlpha = (0xE0 * (0.4 + bgOpacity * 1.2).coerceAtMost(1.0)).toInt()
        fun backing(y0: Int, y1: Int, fade: Double, edge: Int?) {
            g.fill(0, y0, feedWidth(), y1, if (game) ChatFrame.gameBack(fade) else Theme.alpha(Theme.PANEL, (panelAlpha * fade).toInt()))
            if (edge != null) g.fill(0, y0, 2, y1, Theme.alpha(edge, (255 * fade * opacity).toInt()))
        }

        var y = -COMPACT_PAD
        var lines = 0
        var topFade = 0.0
        recent.firstOrNull()?.let { (m, _) -> backing(y, 0, minOf(1.0, (shownMs - (now - m.at)) / FADE_MS.toDouble()), feedEdge(m)) }
        var topEdge: Int? = null
        for ((m, times) in recent) {
            val fade = minOf(1.0, (shownMs - (now - m.at)) / FADE_MS.toDouble())
            val alpha = (255 * fade * opacity).toInt()
            if (alpha <= 3) continue
            val faced = m.sender != null
            val textX = feedIndent(m)
            val edge = feedEdge(m)
            // a DM's or a channel's lines tinted in its color, a channel's more faintly; Global's are plain
            val tint = edge?.let { Theme.alpha(it, ((if (m.dm) 0x24 else 0x18) * fade).toInt()) }
            val room = feedWidth() - textX - COMPACT_PAD
            val parts = font.split(times(feedLine(m), times), room) + (if (shownTranslated(m)) font.split(translation(m), room) else emptyList())
            val gap = feedGap()
            if (lines in 1 until maxLines && gap > 0) {
                y -= gap
                backing(y, y + gap, fade, edge)
                if (tint != null) g.fill(2, y, feedWidth(), y + gap, tint)
            }
            for ((i, seq) in parts.withIndex().reversed()) {
                if (lines >= maxLines) break
                y -= lineH
                lines++
                backing(y, y + lineH, fade, edge)
                if (tint != null) g.fill(2, y, feedWidth(), y + lineH, tint)
                topFade = fade
                topEdge = edge
                g.drawString(font, seq, textX, y + (lineH - 8) / 2, (alpha shl 24) or 0xFFFFFF, game)
                if (i == 0 && faced) {
                    Game.blend(true)
                    g.setColor(1f, 1f, 1f, alpha / 255f)
                    Slots.face(g, m.sender!!, feedFace(), y + (lineH - 8) / 2, 8)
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
        ChatTabBar.chatDrawnAt(0, CHAT_BOTTOM, top)
    }
}
