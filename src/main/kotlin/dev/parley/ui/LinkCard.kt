package dev.parley.ui

import dev.pane.PopupMenu
import dev.pane.Theme
import dev.parley.chat.LinkPreviews
import dev.parley.chat.Links
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component

/**
 * The card by a link under the mouse: the site and the whole address it opens, whatever its text says, and with
 * previews on the page's title and description. By the link's line, never under the mouse.
 */
object LinkCard {
    private const val W = 220
    private const val PAD = 7

    private class Hover(val url: String, val x: Int, val top: Int, val bottom: Int)

    private var hover: Hover? = null

    /** The mouse is on a link to [url], at [x] on the line from [top] to [bottom], on screen. Called each frame it is. */
    fun hovering(url: String, x: Int, top: Int, bottom: Int) {
        hover = Hover(url, x, top, bottom)
    }

    /** The card, if the mouse was on a link this frame. On screen, over everything but menus. */
    @JvmStatic
    fun render(g: GuiGraphics, font: Font) {
        val h = hover ?: return
        hover = null
        if (PopupMenu.isOpen()) return
        val room = W - 2 * PAD
        val page = LinkPreviews.get(h.url)
        fun wrap(text: String, width: Int, lines: Int) = font.split(Component.literal(text), width).take(lines)
        val title = page?.title?.let { wrap(it, room, 2) }.orEmpty()
        val about = page?.description?.let { wrap(it, room, 3) }.orEmpty()
        val address = wrap(h.url, (room / SMALL).toInt(), 3)
        val loading = page != null && !page.done
        var height = PAD + 11 + address.size * 8 + PAD - 2
        if (loading) height += 12
        if (title.isNotEmpty()) height += 3 + title.size * 10
        if (about.isNotEmpty()) height += 3 + about.size * 10

        val window = Minecraft.getInstance().window
        val x = h.x.coerceIn(2, maxOf(2, window.guiScaledWidth - W - 2))
        val y = if (h.bottom + 3 + height <= window.guiScaledHeight - 2) h.bottom + 3 else maxOf(2, h.top - 3 - height)
        g.pose().pushPose()
        g.pose().translate(0f, 0f, 400f)
        UserCards.background(g, x, y, W, height, Theme.CYAN)
        var ty = y + PAD
        g.drawString(font, Theme.fit(font, Links.host(h.url) ?: h.url, room), x + PAD, ty, Theme.CYAN, false)
        ty += 11
        for (line in address) {
            g.pose().pushPose()
            g.pose().translate((x + PAD).toFloat(), ty.toFloat(), 0f)
            g.pose().scale(SMALL, SMALL, 1f)
            g.drawString(font, line, 0, 0, Theme.FAINT, false)
            g.pose().popPose()
            ty += 8
        }
        if (loading) g.drawString(font, "Reading the page…", x + PAD, ty + 3, Theme.FAINT, false)
        for ((lines, color) in listOf(title to Theme.TEXT, about to Theme.MUTED)) {
            if (lines.isEmpty()) continue
            ty += 3
            for (line in lines) {
                g.drawString(font, line, x + PAD, ty, color, false)
                ty += 10
            }
        }
        g.pose().popPose()
    }

    /** The address's text size. */
    private const val SMALL = 0.75f
}
