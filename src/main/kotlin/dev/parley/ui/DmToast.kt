package dev.parley.ui

import dev.pane.Icon
import dev.pane.Slots
import dev.pane.Theme
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.toasts.Toast
import net.minecraft.world.item.Items
//? if <1.20 {
/*import com.mojang.blaze3d.vertex.PoseStack
*///?}
//? if <1.21.2 {
import net.minecraft.client.gui.components.toasts.ToastComponent
//?} else {
/*import net.minecraft.client.gui.components.toasts.ToastManager
*///?}
//? if >=26 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor
*///?}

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
    private var shownFor = 0L

    override fun getToken(): Any = key

    //? if <1.20 {
    /*override fun render(pose: PoseStack, toasts: ToastComponent, time: Long): Toast.Visibility {
        draw(GuiGraphics(pose), toasts.minecraft.font, time)
        return visibility()
    }
    *///?} else if <1.21.2 {
    override fun render(g: GuiGraphics, toasts: ToastComponent, time: Long): Toast.Visibility {
        draw(g, toasts.minecraft.font, time)
        return visibility()
    }
    //?} else {
    /*override fun getWantedVisibility(): Toast.Visibility = visibility()

    override fun update(toasts: ToastManager, time: Long) {
        seen(time)
    }
    *///?}
    //? if >=1.21.2 && <1.21.6 {
    /*override fun render(g: GuiGraphics, font: Font, time: Long) = draw(g, font, time)
    *///?} else if >=1.21.6 && <26 {
    /*override fun render(g: net.minecraft.client.gui.GuiGraphics, font: Font, time: Long) = draw(GuiGraphics(g), font, time)
    *///?} else if >=26 {
    /*override fun extractRenderState(g: GuiGraphicsExtractor, font: Font, time: Long) = draw(GuiGraphics(g), font, time)
    *///?}

    /** [time] is how long the toast has been up: shown [SHOWN_MS] from its first frame, or its latest message. */
    private fun seen(time: Long) {
        if (changed) {
            shownSince = time
            changed = false
        }
        shownFor = time - shownSince
    }

    private fun visibility() = if (shownFor < SHOWN_MS) Toast.Visibility.SHOW else Toast.Visibility.HIDE

    private fun draw(g: GuiGraphics, font: Font, time: Long) {
        seen(time)
        Theme.card(g, 0, 0, width(), height(), Theme.PURPLE)
        icon.draw(g, 8, 8)
        val title = if (count > 1) "$from ($count)" else from
        g.drawString(font, Theme.fit(font, title, width() - 38), 30, 7, Theme.PURPLE, false)
        g.drawString(font, Theme.fit(font, message, width() - 38), 30, 18, Theme.TEXT, false)
    }

    companion object {
        private const val SHOWN_MS = 5_000L

        //? if <1.21.2 {
        private fun toasts(): ToastComponent = Minecraft.getInstance().toasts
        //?} else if <26 {
        /*private fun toasts(): ToastManager = Minecraft.getInstance().toastManager
        *///?} else {
        /*private fun toasts(): ToastManager = Minecraft.getInstance().gui.toastManager()
        *///?}

        /** News, not a DM: with its own icon, or else a book. */
        fun notice(title: String, message: String, icon: Icon = Icon.of(Items.WRITABLE_BOOK)) = toasts().addToast(DmToast(title, title, message, icon))

        /** A DM from [from], titled with their [title]: their nick, or their name. */
        fun show(from: String, title: String, message: String) {
            val open = toasts().getToast(DmToast::class.java, from.lowercase())
            if (open == null) {
                toasts().addToast(DmToast(from.lowercase(), title, message, Icon.of(Slots.head(from))))
            } else {
                open.message = message
                open.count++
                open.changed = true
            }
        }
    }
}
