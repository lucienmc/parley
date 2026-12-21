package dev.parley.ui

import dev.pane.Icon
import dev.pane.Slots
import dev.pane.Theme
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.toasts.Toast
import net.minecraft.client.gui.components.toasts.ToastComponent
import net.minecraft.world.item.Items

/** A DM, as a toast with the sender's head. More from the same player update the same toast. */
class DmToast private constructor(
    private val key: String,
    private val from: String,
    private var message: String,
    private val icon: Icon,
) : Toast {
    private var count = 1
    private var changed = true
    private var shownSince = 0L

    override fun getToken(): Any = key

    override fun render(g: GuiGraphics, toasts: ToastComponent, time: Long): Toast.Visibility {
        if (changed) {
            shownSince = time
            changed = false
        }
        val font = toasts.minecraft.font
        Theme.card(g, 0, 0, width(), height(), Theme.PURPLE)
        icon.draw(g, 8, 8)
        val title = if (count > 1) "$from ($count)" else from
        g.drawString(font, Theme.fit(font, title, width() - 38), 30, 7, Theme.PURPLE, false)
        g.drawString(font, Theme.fit(font, message, width() - 38), 30, 18, Theme.TEXT, false)
        return if (time - shownSince < SHOWN_MS) Toast.Visibility.SHOW else Toast.Visibility.HIDE
    }

    companion object {
        private const val SHOWN_MS = 5_000L

        /** News, not a DM: with its own icon, or else a book. */
        fun notice(
            toasts: ToastComponent,
            title: String,
            message: String,
            icon: Icon = Icon.of(Items.WRITABLE_BOOK),
        ) = toasts.addToast(DmToast(title, title, message, icon))

        /** A DM from [from], titled with their [title]: their nick, or their name. */
        fun show(toasts: ToastComponent, from: String, title: String, message: String) {
            val open = toasts.getToast(DmToast::class.java, from.lowercase())
            if (open == null) {
                toasts.addToast(DmToast(from.lowercase(), title, message, Icon.of(Slots.head(from))))
            } else {
                open.message = message
                open.count++
                open.changed = true
            }
        }
    }
}
