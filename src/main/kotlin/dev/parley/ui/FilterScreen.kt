package dev.parley.ui

import dev.pane.FlatButton
import dev.pane.FlatField
import dev.pane.Theme
import dev.parley.Parley
import dev.parley.ParleyConfig
import dev.parley.chat.ActionBarLines
import dev.parley.chat.ChatAccess
import dev.parley.chat.ChatFilters
import dev.parley.chat.ChatLine
import dev.parley.chat.FilterSuggest
import net.minecraft.ChatFormatting
import net.minecraft.client.GuiMessage
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import java.util.TreeSet
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * "Hide lines like this", from a line clicked in the chat: a few ways to match it, each with how many of the
 * chat's lines it would hide, then the regex to edit and the filter's name. Saved as one of the chat filters.
 */
class FilterScreen @JvmOverloads constructor(private val parent: Screen, message: GuiMessage, private val actionBar: Boolean = false) :
    Screen(Component.literal(if (actionBar) "Show lines like this in the action bar" else "Hide lines like this")) {
    /** How many of the chat's lines a regex finds, and of those how many players wrote. */
    private class Count(val lines: Int, val players: Int, val samples: List<String>, val error: String?)

    private val line: Component = message.content()
    private val text = strip(line)

    /** The chat's lines, formatting stripped, newest first. */
    private val chat = ChatAccess.get().`parley$messages`().map { strip(it.content()) }
    private val suggestions = FilterSuggest.suggest(text, names(), chat)
    private val counts = suggestions.map { count(it.regex) }
    private val ways = ArrayList<Button>()

    private var regex: EditBox? = null
    private var name: EditBox? = null
    private lateinit var hide: Button
    private var current = Count(0, 0, emptyList(), null)
    private var x = 0
    private var w = 0
    private var top = 0

    private fun count(source: String): Count {
        val p = try {
            Pattern.compile(source)
        } catch (e: PatternSyntaxException) {
            return Count(0, 0, emptyList(), e.description)
        }
        var lines = 0
        var players = 0
        val samples = ArrayList<String>()
        for (l in chat) {
            if (!p.matcher(l).find()) continue
            lines++
            if (ChatLine.isPlayerText(ChatLine.parse(l))) players++
            if (samples.size < SAMPLES && l !in samples) samples += l
        }
        return Count(lines, players, samples, null)
    }

    override fun init() {
        w = minOf(420, width - 20)
        x = (width - w) / 2
        top = 30 + minOf(2, font.split(line, w).size) * 10 + 14

        var y = top
        ways.clear()
        for (s in suggestions) {
            ways += addRenderableWidget(
                FlatButton(x, y, w - 100, 20, Component.empty()) { regex!!.value = s.regex }
                    .also { it.setTooltip(Tooltip.create(Component.literal(s.regex))) },
            )
            y += ROW
        }

        y += 14
        val before = regex?.value ?: suggestions.firstOrNull()?.regex ?: ""
        regex = FlatField(font, x + 1, y, w - 2, 18, Component.literal("Regex")).also {
            it.setMaxLength(1024)
            it.value = before
            it.setResponder { refresh() }
            addRenderableWidget(it)
        }

        y += 36
        val nameBefore = name?.value ?: FilterSuggest.name(text)
        name = FlatField(font, x + 1, y, w - 2, 18, Component.literal("Name")).also {
            it.setMaxLength(64)
            it.value = nameBefore
            // an action bar line has no name: it is listed by what it finds
            if (!actionBar) addRenderableWidget(it)
        }

        val buttons = height - 28
        hide = addRenderableWidget(
            FlatButton(width / 2 - 104, buttons, 100, 20, Component.literal(if (actionBar) "Show there" else "Hide them")) { save() }
                .also { it.primary = true },
        )
        addRenderableWidget(
            FlatButton(width / 2 + 4, buttons, 100, 20, Component.literal("Cancel")) { onClose() },
        )
        setInitialFocus(regex!!)
        refresh()
    }

    private fun refresh() {
        val source = regex!!.value
        current = count(source)
        hide.active = current.error == null && source.isNotEmpty()
        // the way chosen, when the regex is one of them
        for ((i, s) in suggestions.withIndex()) {
            val mark = if (s.regex == source) "● " else "○ "
            ways[i].message = Component.literal(mark + Theme.fit(font, s.label, w - 130))
        }
    }

    private fun save() {
        val source = regex!!.value
        if (actionBar) {
            ActionBarLines.addRegex(source)
            onClose()
            minecraft!!.gui.setOverlayMessage(line, false)
            return
        }
        val typed = name!!.value
        val title = if (typed.isBlank()) FilterSuggest.name(text) else typed.trim()
        Parley.config.chatFilters += ParleyConfig.ChatFilter(title, true, source)
        Parley.config.save()
        ChatFilters.reload(Parley.config)
        // gone from the chat now too, not only from what comes next
        val p = Pattern.compile(source)
        ChatAccess.get().`parley$remove` { p.matcher(strip(it.content())).find() }
        onClose()
        val gone = current.lines
        minecraft!!.gui.chat.addMessage(
            Component.literal(Parley.PREFIX + "Hiding “$title”, $gone line" + (if (gone == 1) "" else "s") + " gone. Its settings change it")
                .withStyle(ChatFormatting.GRAY),
        )
    }

    override fun onClose() {
        minecraft!!.setScreen(parent)
    }

    override fun render(g: GuiGraphics, mx: Int, my: Int, delta: Float) {
        renderBackground(g)
        g.drawCenteredString(font, title, width / 2, 12, Theme.TEXT)
        var y = 30
        for (part in font.split(line, w).take(2)) {
            g.drawString(font, part, x, y, Theme.TEXT)
            y += 10
        }

        y = top
        for (c in counts) {
            drawCount(g, c, x + w - 94, y + 6)
            y += ROW
        }

        y += 4
        g.drawString(font, "Regex, found anywhere in the line (^ start, $ end, (?i) any case)", x, y, Theme.MUTED, false)
        y += 32
        if (!actionBar) g.drawString(font, "Name", x, y, Theme.MUTED, false)

        y += 36
        val error = current.error
        if (error != null) {
            g.drawString(font, Theme.fit(font, "Not a valid regex: $error", w), x, y, Theme.RED, false)
        } else {
            val hides = (if (actionBar) "Takes " else "Hides ") + "${current.lines} of the ${chat.size} lines in your chat"
            g.drawString(font, hides, x, y, Theme.TEXT, false)
            if (current.players > 0) {
                g.drawString(font, "  ⚠ ${current.players} by players", x + font.width(hides), y, Theme.ORANGE, false)
            }
            y += 14
            for (sample in current.samples) {
                if (y > height - 42) break
                g.drawString(font, Theme.fit(font, sample, w), x, y, Theme.FAINT, false)
                y += 10
            }
        }
        super.render(g, mx, my, delta)
    }

    private fun drawCount(g: GuiGraphics, c: Count, at: Int, y: Int) {
        val lines = "${c.lines} line" + if (c.lines == 1) "" else "s"
        g.drawString(font, lines, at, y, Theme.MUTED, false)
        if (c.players > 0) g.drawString(font, " ⚠ ${c.players}", at + font.width(lines), y, Theme.ORANGE, false)
    }

    override fun isPauseScreen(): Boolean = false

    private companion object {
        const val ROW = 22
        const val SAMPLES = 4

        fun strip(c: Component): String = ChatFormatting.stripFormatting(c.string) ?: ""

        /** Online players and you: their names are what changes between lines. */
        fun names(): Set<String> {
            val names = TreeSet(String.CASE_INSENSITIVE_ORDER)
            val mc = Minecraft.getInstance()
            names += mc.user.name
            mc.connection?.onlinePlayers?.forEach { names += it.profile.name }
            return names
        }
    }
}
