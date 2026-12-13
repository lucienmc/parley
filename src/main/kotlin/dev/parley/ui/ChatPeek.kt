package dev.parley.ui

import dev.parley.chat.DmTabs
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component

/**
 * The latest lines of the other chat, over the tabs while the chat is open on a tab, so what goes on
 * there isn't missed while talking to one player. On a tab of the config's own (Local…) it leaves out the
 * lines that tab shows already.
 */
object ChatPeek {
    /** Lines shown, as wrapped; messages kept, enough to fill them once the open tab's own are left out. */
    private const val LINES = 5
    private const val KEPT = 50

    /** Dimmer than the chat itself, which is the conversation. */
    private const val ALPHA = 0xA0
    private const val INDENT = 4
    private val recent = ArrayDeque<Component>()

    /** A message of the other chat: anything but a DM. */
    fun add(message: Component) {
        recent.addLast(message)
        while (recent.size > KEPT) recent.removeFirst()
    }

    @JvmStatic
    fun render(g: GuiGraphics, height: Int) {
        if (!DmTabs.filtering() || recent.isEmpty() || ChatApp.focused()) return
        // just over the tabs, drawn upward from there
        val lines = ChatLines.begin(g, ChatTabBar.chatLeft(), ChatTabBar.chatTop(height) - 1)
        // the newest last, as the chat orders them, keeping only the last LINES of them
        val wrapped = recent.filter(DmTabs::peeks).takeLast(LINES).flatMap { lines.wrap(it, INDENT) }
        for (line in wrapped.takeLast(LINES).asReversed()) lines.line(line, INDENT, ALPHA, ALPHA / 255.0)
        lines.end()
    }
}
