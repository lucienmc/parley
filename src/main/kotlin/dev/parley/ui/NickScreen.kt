package dev.parley.ui

import dev.pane.Theme
import dev.parley.chat.DmTabs
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import dev.pane.FlatButton
import dev.pane.FlatField
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW

/** Gives a player a nick, shown instead of their name; left empty, the name is back. */
class NickScreen(private val name: String, private val back: () -> Unit) :
    Screen(Component.literal("Nickname for $name")) {
    private lateinit var box: EditBox

    override fun init() {
        val w = 160
        val x = (width - w) / 2
        val y = height / 2 - 20
        box = FlatField(font, x, y, w, 20, title)
        box.setMaxLength(32)
        box.value = DmTabs.nick(name) ?: ""
        box.setHint(Component.literal(name))
        addRenderableWidget(box)
        setInitialFocus(box)
        addRenderableWidget(FlatButton(x, y + 26, w / 2 - 2, 20, Component.literal("Save")) { save() }.apply { primary = true })
        addRenderableWidget(FlatButton(x + w / 2 + 2, y + 26, w / 2 - 2, 20, Component.literal("Cancel")) { onClose() })
    }

    private fun save() {
        DmTabs.setNick(name, box.value)
        onClose()
    }

    override fun keyPressed(key: Int, scan: Int, mods: Int): Boolean {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            save()
            return true
        }
        return super.keyPressed(key, scan, mods)
    }

    override fun onClose() = back()

    override fun render(g: GuiGraphics, mx: Int, my: Int, delta: Float) {
        renderBackground(g)
        g.drawCenteredString(font, title, width / 2, height / 2 - 36, Theme.TEXT)
        g.drawCenteredString(font, "Empty for their name", width / 2, height / 2 + 32, Theme.FAINT)
        super.render(g, mx, my, delta)
    }
}
