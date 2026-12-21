package dev.parley.ui

import dev.pane.Ask
import dev.pane.FlatButton
import dev.pane.FlatField
import dev.pane.Input
import dev.pane.PaneScreen
import dev.pane.Theme
import dev.parley.Parley
import dev.parley.ParleyConfig
import dev.parley.chat.ChatFilters
import dev.parley.chat.DmTabs
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * A channel's settings, from the chat's sidebar: a new one with its +, or one right-clicked. The same as the
 * config's "Custom tabs", which stay there too. [editing] null for a new channel; [global] for Global, whose
 * only setting is what it sends on opening it.
 */
class ChannelScreen(
    private val parent: Screen,
    private val editing: ParleyConfig.ChatTab?,
    private val global: Boolean = false,
) : PaneScreen(Component.literal(if (global) "Global" else if (editing == null) "New channel" else "Edit channel")) {
    private class Field(val label: String, val help: String, val box: EditBox)

    private val fields = ArrayList<Field>()
    private var name: EditBox? = null
    private var pattern: EditBox? = null
    private var switch: EditBox? = null
    private var servers: EditBox? = null
    private var badge = editing?.badge ?: true
    private var color = editing?.color ?: ""
    private var icon = editing?.icon ?: ""

    /** Where the color button is, for its swatch. */
    private var colorY = -1
    private var error: String? = null

    private val w get() = minOf(260, width - 40)
    private val left get() = (width - w) / 2

    /** The color's place and the icon's, side by side. */
    private val half get() = (w - 6) / 2

    override fun init() {
        // what was typed, back after picking an icon or a resize
        val typed = fields.associate { it.label to it.box.value }
        fields.clear()
        var y = 44
        fun field(label: String, help: String, value: String, max: Int = 256): EditBox {
            val box = FlatField(font, left, y + 10, w, 16, Component.literal(label))
            box.setMaxLength(max)
            box.value = typed[label] ?: value
            addRenderableWidget(box)
            fields += Field(label, help, box)
            y += 40
            return box
        }
        val c = Parley.config
        if (global) {
            switch = field("Sent on opening it", "Without the /. So that what is typed goes to everyone; empty: nothing", c.globalSwitch)
        } else {
            name = field("Name", "As the sidebar shows it", editing?.name ?: "", 32)
            pattern = field("Lines it shows", "A regex on the line, colors stripped, e.g. ^\\[L\\]", editing?.pattern ?: "")
            switch = field("Sent on opening it", "A command without the /, e.g. local; empty: nothing", editing?.switch ?: "")
            servers = field("Servers", "Where it is there, comma-separated, as the server names them; empty: all", editing?.servers ?: "")
            colorY = y
            addRenderableWidget(
                FlatButton(left, y, half - 24, 20, colorLabel()) { b ->
                    color = ChannelColors.next(color)
                    b.message = colorLabel()
                },
            )
            addRenderableWidget(
                FlatButton(left + w - half, y, half - 24, 20, Component.literal("Icon…")) {
                    Input.open(IconScreen(this, icon, letter(), shownColor()) { icon = it })
                },
            )
            y += 28
            addRenderableWidget(
                FlatButton(left, y, w, 20, badgeLabel()) { b ->
                    badge = !badge
                    b.message = badgeLabel()
                },
            )
            y += 28
        }
        val buttons = if (editing != null && !global) 3 else 2
        val bw = (w - (buttons - 1) * 6) / buttons
        var bx = left
        addRenderableWidget(FlatButton(bx, y, bw, 20, Component.literal("Save")) { save() }.apply { primary = true })
        bx += bw + 6
        if (editing != null && !global) {
            addRenderableWidget(FlatButton(bx, y, bw, 20, Component.literal("Delete channel")) { delete() })
            bx += bw + 6
        }
        addRenderableWidget(FlatButton(bx, y, bw, 20, Component.literal("Cancel")) { onClose() })
        setInitialFocus(fields.first().box)
    }

    private fun colorLabel() = Component.literal((if (color.isEmpty()) "Color: " else "") + if (color.isEmpty()) "auto" else ChannelColors.label(color))

    /** The letter it has without an icon. */
    private fun letter(): String = editing?.short?.ifBlank { null } ?: name?.value?.trim()?.take(1)?.uppercase()?.ifEmpty { null } ?: "?"

    /** The color it has, automatic or not: by its place among the channels, a new one's after the last. */
    private fun shownColor(): Int {
        val customs = DmTabs.customs
        val at = customs.indexOfFirst { it.name == editing?.name }.takeIf { it >= 0 } ?: customs.size
        return ChannelColors.of(color, at)
    }

    private fun badgeLabel() = Component.literal("Unread badge: " + if (badge) "on" else "off")

    private fun save() {
        val c = Parley.config
        if (global) {
            c.globalSwitch = switch!!.value.trim().removePrefix("/")
        } else {
            val newName = name!!.value.trim()
            val regex = pattern!!.value
            error = when {
                newName.isEmpty() -> "A channel needs a name"
                regex.isBlank() -> "Say which lines it shows"
                c.chatTabs.any { it.name.equals(newName, ignoreCase = true) && it.name != editing?.name } -> "There is a channel by that name"
                else -> ChatFilters.invalid(regex)?.let { "Not a valid regex: $it" }
            }
            if (error != null) return
            // its place among the channels goes with its name
            c.channelOrder.replaceAll { if (it == editing?.name) newName else it }
            // the config's own, not the sidebar's copy
            val tab = editing?.let { e -> c.chatTabs.firstOrNull { it.name == e.name } } ?: ParleyConfig.ChatTab().also { c.chatTabs += it }
            tab.name = newName
            if (tab.short.isBlank()) tab.short = newName.take(1)
            tab.pattern = regex
            tab.switch = switch!!.value.trim().removePrefix("/")
            tab.servers = servers!!.value.trim()
            tab.badge = badge
            tab.color = color
            tab.icon = icon
            tab.enabled = true
        }
        c.save()
        DmTabs.reload(c)
        onClose()
    }

    private fun delete() {
        val gone = editing!!.name
        Ask.confirm("Delete #$gone?", "Its settings are gone; its lines stay in Global.", "Delete") {
            val c = Parley.config
            c.chatTabs.removeIf { it.name == gone }
            c.save()
            DmTabs.reload(c)
            onClose()
        }
    }

    override fun render(g: GuiGraphics, mx: Int, my: Int, delta: Float) {
        renderBackground(g)
        g.drawCenteredString(font, title, width / 2, 20, Theme.TEXT)
        for (f in fields) {
            g.drawString(font, f.label, left, f.box.y - 10, Theme.MUTED, false)
            g.drawString(font, Theme.fit(font, f.help, w), left, f.box.y + 18, Theme.FAINT, false)
        }
        // the color's swatch and the icon, each right of its button
        if (colorY >= 0) {
            g.fill(left + half - 20, colorY, left + half, colorY + 20, shownColor())
            Theme.well(g, left + w - 20, colorY, 20, 20)
            if (!ChannelIcon.draw(g, icon, left + w - 18, colorY + 2, shownColor(), 16)) {
                g.drawString(font, letter(), left + w - 10 - font.width(letter()) / 2, colorY + 6, shownColor(), true)
            }
        }
        error?.let { g.drawCenteredString(font, it, width / 2, height - 20, Theme.RED) }
        super.render(g, mx, my, delta)
    }

    override fun onClose() {
        Input.open(parent)
    }
}
