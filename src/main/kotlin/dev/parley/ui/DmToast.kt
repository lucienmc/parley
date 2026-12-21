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

/**
 * A DM, as a toast with the sender's head: their name in their color, up to two lines of what they wrote, a count
 * once there are more. More from the same player update the same toast. [notice]s are news, not DMs: the accent's
 * stripe and their own icon.
 */
class DmToast private constructor(
    private val key: String,
    private val from: String,
    private var message: String,
    private val icon: Icon,
    /** The sender, for their name's color; null for a notice. */
    private val player: String? = null,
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

    /** How many lines of text it has room for: its first message's, as the game reserves its place only once. */
    private val rows by lazy { lines(Minecraft.getInstance().font, 2).size }

    /** The message as drawn: [max] lines at most, the last cut short. */
    private fun lines(font: Font, max: Int): List<String> {
        val room = width() - TEXT_X - 6
        if (max < 2) return listOf(Theme.fit(font, message, room))
        val all = font.split(net.minecraft.network.chat.Component.literal(message), room).map { seq ->
            val b = StringBuilder()
            seq.accept { _, _, cp ->
                b.appendCodePoint(cp)
                true
            }
            b.toString()
        }
        if (all.size <= 2) return all
        return listOf(all[0], Theme.fit(font, all.drop(1).joinToString(" "), room))
    }

    override fun height(): Int = if (rows > 1) 41 else 32

    private fun draw(g: GuiGraphics, font: Font, time: Long) {
        seen(time)
        val h = height()
        Theme.card(g, 0, 0, width(), h, if (player != null) Theme.PURPLE else Theme.ACCENT)
        icon.draw(g, 8, (h - 16) / 2)
        // the count as a badge at the title's end
        val badge = if (count > 1) ChatTabBar.badgeWidth(font, count) + 4 else 0
        val title = Theme.fit(font, from, width() - TEXT_X - 6 - badge)
        val color = player?.let { NameColors.tab(it) } ?: Theme.TEXT
        g.drawString(font, title, TEXT_X, 7, color, false)
        if (count > 1) ChatTabBar.badge(g, font, count, TEXT_X + font.width(title) + 4, 7)
        for ((i, line) in lines(font, rows).withIndex()) g.drawString(font, line, TEXT_X, 18 + i * 10, Theme.MUTED, false)
    }

    companion object {
        private const val SHOWN_MS = 5_000L
        private const val TEXT_X = 30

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
                toasts().addToast(DmToast(from.lowercase(), title, message, Icon.of(Slots.head(from)), from))
            } else {
                open.message = message
                open.count++
                open.changed = true
            }
        }
    }
}
