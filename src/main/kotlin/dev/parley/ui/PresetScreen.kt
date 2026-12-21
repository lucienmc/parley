package dev.parley.ui

import dev.pane.FlatButton
import dev.pane.FlatField
import dev.pane.Input
import dev.pane.PaneScreen
import dev.pane.Theme
import dev.parley.chat.ChatAccess
import dev.parley.compat.Game
import dev.parley.server.PresetMaker
import dev.parley.server.PresetProfile
import dev.parley.server.Presets
import dev.parley.server.ServerPreset
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * "Teach Parley this server's chat", from a line clicked in the chat: who sent it and what they said, started from a
 * guess, with how the chat's lines read by the result. Saved as a preset of the player's own for this server's address.
 */
class PresetScreen(private val parent: Screen, line: Component) : PaneScreen(Component.literal("This server's chat")) {
    private val text = ChatFormatting.stripFormatting(line.string) ?: ""
    private val chat = ChatAccess.get().`parley$messages`().map { ChatFormatting.stripFormatting(it.content().string) ?: "" }
    private val guess = PresetMaker.guess(text, names())

    private var sender: EditBox? = null
    private var message: EditBox? = null
    private var address: EditBox? = null
    private lateinit var save: Button
    private var preview: PresetProfile? = null
    private var regex: String? = null
    private var reads = 0
    private var x = 0
    private var w = 0

    override fun init() {
        w = minOf(420, width - 20)
        x = (width - w) / 2
        var y = 62
        sender = field("Sender", y, sender?.value ?: guess?.first.orEmpty(), 16)
        y += 38
        message = field("Message", y, message?.value ?: guess?.second.orEmpty(), 512)
        y += 38
        address = field("Server address", y, address?.value ?: host(), 128)
        save = addRenderableWidget(FlatButton(width / 2 - 104, height - 28, 100, 20, Component.literal("Save")) { save() }.also { it.primary = true })
        addRenderableWidget(FlatButton(width / 2 + 4, height - 28, 100, 20, Component.literal("Cancel")) { onClose() })
        setInitialFocus(sender!!)
        refresh()
    }

    private fun field(label: String, y: Int, value: String, max: Int): EditBox =
        FlatField(font, x + 1, y, w - 2, 18, Component.literal(label)).also {
            it.setMaxLength(max)
            it.value = value
            it.setResponder { refresh() }
            addRenderableWidget(it)
        }

    private fun refresh() {
        regex = PresetMaker.lineRegex(text, sender!!.value, message!!.value)
        val preset = PresetMaker.preset("preview", listOf(address!!.value), text, sender!!.value, message!!.value)
        preview = preset?.let { PresetProfile(it) }
        reads = preview?.let { p -> chat.count { p.parse(it) != null } } ?: 0
        save.active = preview != null && address!!.value.isNotBlank()
    }

    private fun save() {
        val preset = PresetMaker.preset(address!!.value, listOf(address!!.value.lowercase()), text, sender!!.value, message!!.value) ?: return
        val file = Presets.save(preset, address!!.value)
        onClose()
        Game.show(
            Component.literal(
                if (file != null) "[Parley] Saved ${file.fileName}: ${ServerPreset.read(ServerPreset.write(preset)).addresses.joinToString()}. Edit it there for more"
                else "[Parley] Could not save the preset, see the log",
            ).withStyle(ChatFormatting.GRAY),
        )
    }

    override fun onClose() {
        Input.open(parent)
    }

    override fun render(g: GuiGraphics, mx: Int, my: Int, delta: Float) {
        renderBackground(g)
        g.drawCenteredString(font, title, width / 2, 12, Theme.TEXT)
        g.drawString(font, Theme.fit(font, text, w), x, 30, Theme.TEXT, false)
        g.drawString(font, "Mark who sent this line and what they said", x, 44, Theme.MUTED, false)
        var y = 62
        for (label in listOf("Sender", "Message", "Server address")) {
            g.drawString(font, label, x, y - 10, Theme.MUTED, false)
            y += 38
        }
        val p = preview
        if (p == null) {
            val why = if (sender!!.value.isNotEmpty() && !text.contains(sender!!.value)) "The sender is not in the line" else "The message must be the end of the line"
            g.drawString(font, why, x, y, Theme.RED, false)
        } else {
            val l = p.parse(text)
            val read = l?.let { "Reads as ${it.username}" + (it.rank?.let { r -> " ($r)" } ?: "") + ": " + it.message } ?: "Does not read this line"
            g.drawString(font, Theme.fit(font, read, w), x, y, Theme.TEXT, false)
            g.drawString(font, "$reads of the ${chat.size} lines in your chat read as chat", x, y + 12, Theme.MUTED, false)
            g.drawString(font, Theme.fit(font, regex.orEmpty(), w), x, y + 26, Theme.FAINT, false)
        }
        super.render(g, mx, my, delta)
    }

    override fun isPauseScreen(): Boolean = false

    private companion object {
        fun names(): Collection<String> {
            val mc = Minecraft.getInstance()
            return listOf(mc.user.name) + mc.connection?.onlinePlayers?.map { it.profile.name }.orEmpty()
        }

        /** The address connected to, without its port. */
        fun host(): String = Minecraft.getInstance().currentServer?.ip?.substringBefore(':')?.lowercase().orEmpty()
    }
}
