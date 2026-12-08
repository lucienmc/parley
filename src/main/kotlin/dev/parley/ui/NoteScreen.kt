package dev.parley.ui

import dev.pane.Theme
import dev.parley.chat.Notes
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import dev.pane.FlatButton
import dev.pane.FlatField
import net.minecraft.client.gui.components.MultiLineEditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/** A note about a player, a few lines long: shown when their name is hovered in the members list. */
class NoteScreen(private val name: String, private val back: () -> Unit) : Screen(Component.literal("Note on $name")) {
    private lateinit var box: MultiLineEditBox

    override fun init() {
        val w = 220
        val h = 80
        val x = (width - w) / 2
        val y = height / 2 - h / 2 - 10
        box = MultiLineEditBox(font, x, y, w, h, Component.literal("What to remember about them"), title)
        box.setCharacterLimit(500)
        box.setValue(Notes.get(name) ?: "")
        addRenderableWidget(box)
        setInitialFocus(box)
        addRenderableWidget(FlatButton(x, y + h + 6, w / 2 - 2, 20, Component.literal("Save")) { save() }.apply { primary = true })
        addRenderableWidget(FlatButton(x + w / 2 + 2, y + h + 6, w / 2 - 2, 20, Component.literal("Cancel")) { onClose() })
    }

    private fun save() {
        Notes.set(name, box.value)
        onClose()
    }

    override fun onClose() = back()

    override fun render(g: GuiGraphics, mx: Int, my: Int, delta: Float) {
        renderBackground(g)
        g.drawCenteredString(font, title, width / 2, height / 2 - 66, Theme.TEXT)
        g.drawCenteredString(font, "Empty to remove it", width / 2, height / 2 + 64, Theme.FAINT)
        super.render(g, mx, my, delta)
    }
}
