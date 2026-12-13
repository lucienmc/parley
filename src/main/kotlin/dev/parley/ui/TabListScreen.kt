package dev.parley.ui

import dev.pane.PopupMenu
import dev.parley.chat.DmTabs
import dev.parley.mixin.PlayerTabOverlayAccess
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.world.scores.Scoreboard
import org.lwjgl.glfw.GLFW

/**
 * The player list held open, the mouse free: opened by a click while Tab shows it. Scrolled with the wheel, the
 * arrows, Page Up and Down, Home and End; a player clicked opens their card, right-clicked their menu. Esc, Tab
 * or a click outside the list closes it.
 */
class TabListScreen : Screen(Component.literal("Players")) {
    override fun isPauseScreen() = false

    /** Tab let go since the screen opened: until then, its key repeating is the hold that opened it, not a close. */
    private var tabReleased = !Minecraft.getInstance().options.keyPlayerList.isDown

    override fun keyReleased(key: Int, scan: Int, mods: Int): Boolean {
        if (minecraft!!.options.keyPlayerList.matches(key, scan)) tabReleased = true
        return super.keyReleased(key, scan, mods)
    }

    override fun render(g: GuiGraphics, mx: Int, my: Int, delta: Float) {
        val mc = Minecraft.getInstance()
        val level = mc.level
        if (level == null || mc.player == null) {
            onClose()
            return
        }
        val overlay = mc.gui.tabList
        val access = overlay as PlayerTabOverlayAccess
        val board = level.scoreboard
        TabList.render(
            g, font, width, access.`parley$players`(), overlay::getNameForDisplay, access.`parley$header`(), access.`parley$footer`(),
            board, board.getDisplayObjective(Scoreboard.DISPLAY_SLOT_LIST), interactive = !PopupMenu.isOpen(), mx = mx, my = my,
        )
        PopupMenu.render(g, font, mx, my)
    }

    override fun mouseClicked(mx: Double, my: Double, button: Int): Boolean {
        if (PopupMenu.click(mx, my)) return true
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && TabList.pressBar(mx, my)) return true
        val name = TabList.playerAt(mx, my)
        val (x0, y0, x1, y1) = TabList.panel
        when {
            name != null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT -> UserCards.open(name)
            name != null && button == GLFW.GLFW_MOUSE_BUTTON_RIGHT -> PopupMenu.open(DmTabs.nick(name) ?: name, PlayerMenu.menu(name), mx.toInt(), my.toInt())
            mx < x0 || mx >= x1 || my < y0 || my >= y1 -> onClose()
        }
        return true
    }

    override fun mouseScrolled(mx: Double, my: Double, delta: Double): Boolean {
        if (!PopupMenu.isOpen()) TabList.scrollBy(-delta)
        return true
    }

    override fun keyPressed(key: Int, scan: Int, mods: Int): Boolean {
        if (PopupMenu.isOpen() && key == GLFW.GLFW_KEY_ESCAPE) {
            PopupMenu.close()
            return true
        }
        when {
            minecraft!!.options.keyPlayerList.matches(key, scan) -> if (tabReleased) onClose()
            key == GLFW.GLFW_KEY_DOWN -> TabList.scrollBy(1.0 / 3)
            key == GLFW.GLFW_KEY_UP -> TabList.scrollBy(-1.0 / 3)
            key == GLFW.GLFW_KEY_PAGE_DOWN -> TabList.scrollBy(3.0)
            key == GLFW.GLFW_KEY_PAGE_UP -> TabList.scrollBy(-3.0)
            key == GLFW.GLFW_KEY_HOME -> TabList.scrollTo(top = true)
            key == GLFW.GLFW_KEY_END -> TabList.scrollTo(top = false)
            else -> return super.keyPressed(key, scan, mods)
        }
        return true
    }

    override fun removed() {
        PopupMenu.close()
    }

    companion object {
        /** A click while Tab shows the list, no screen open: the list as a screen, the click not the game's. */
        @JvmStatic
        fun clicked(): Boolean {
            val mc = Minecraft.getInstance()
            if (mc.screen != null || !TabList.showing() || !mc.options.keyPlayerList.isDown) return false
            mc.setScreen(TabListScreen())
            return true
        }

        /** The wheel while Tab shows the list, no screen open: the list scrolls, not the hotbar. */
        @JvmStatic
        fun wheel(delta: Double): Boolean {
            val mc = Minecraft.getInstance()
            if (mc.screen != null || !TabList.showing() || !mc.options.keyPlayerList.isDown) return false
            TabList.scrollBy(-delta)
            return true
        }
    }
}
