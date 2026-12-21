package dev.parley.ui

import dev.pane.FlatField
import dev.pane.Hits
import dev.pane.Input
import dev.pane.PaneScreen
import dev.pane.ScrollBar
import dev.pane.Theme
import dev.parley.compat.Game
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * Every icon a channel can have, to pick one: its [letter] first, then Pane's in the channel's [color], then the
 * game's items, all found by name. A click picks and goes back to [parent].
 */
class IconScreen(
    private val parent: Screen,
    private val current: String,
    private val letter: String,
    private val color: Int,
    private val pick: (String) -> Unit,
) : PaneScreen(Component.literal("Channel icon")) {
    private val all = listOf("") + ChannelIcon.pixels + Game.itemIds()
    private var shown = all
    private var search: FlatField? = null
    private val hits = Hits()
    private val bar = ScrollBar()

    private val columns get() = ((width - 40) / CELL).coerceIn(1, 14)
    private val left get() = (width - columns * CELL) / 2
    private val right get() = left + columns * CELL
    private val bottom get() = height - 20

    override fun init() {
        val typed = search?.value ?: ""
        val box = FlatField(font, left, 36, columns * CELL, 16, Component.literal("Find an icon or item"))
        box.clearable = true
        box.setResponder { find(it) }
        box.value = typed
        addRenderableWidget(box)
        search = box
        setInitialFocus(box)
    }

    private fun find(text: String) {
        shown = if (text.isBlank()) all else ChannelIcon.search(all.drop(1), text)
        bar.reset()
    }

    override fun render(g: GuiGraphics, mx: Int, my: Int, delta: Float) {
        renderBackground(g)
        g.drawCenteredString(font, title, width / 2, 20, Theme.TEXT)
        hits.clear()
        val columns = columns
        bar.place(TOP, bottom, (shown.size + columns - 1) / columns * CELL)
        var over: String? = null
        g.enableScissor(left, TOP, right + BAR, bottom)
        // only the rows in view: there are over a thousand items
        val first = bar.scroll / CELL * columns
        for (i in first until minOf(shown.size, first + ((bottom - TOP) / CELL + 2) * columns)) {
            val name = shown[i]
            val x = left + i % columns * CELL
            val y = TOP + i / columns * CELL - bar.scroll
            val hovered = mx in x until x + CELL && my in y until y + CELL && my in TOP until bottom
            if (name == current) Theme.well(g, x, y, CELL, CELL) else if (hovered) g.fill(x, y, x + CELL, y + CELL, Theme.HOVER)
            if (name.isEmpty()) {
                g.drawString(font, letter, x + (CELL - font.width(letter)) / 2 + 1, y + (CELL - 8) / 2, color, true)
            } else {
                ChannelIcon.draw(g, name, x + (CELL - 16) / 2, y + (CELL - 16) / 2, color, 16)
            }
            hits.add(x, y, CELL, CELL) {
                pick(name)
                onClose()
            }
            if (hovered) over = name
        }
        g.disableScissor()
        if (shown.isEmpty()) g.drawCenteredString(font, "No icon or item by that name", width / 2, TOP + 10, Theme.FAINT)
        bar.render(g, right + BAR, mx, my)
        super.render(g, mx, my, delta)
        over?.let { g.renderTooltip(font, Component.literal(if (it.isEmpty()) "Its letter" else ChannelIcon.label(it)), mx, my) }
    }

    override fun mouseClicked(x: Double, y: Double, button: Int): Boolean {
        if (button == 0 && y >= TOP && y < bottom && (bar.press(right + BAR, x, y) || hits.click(x, y))) return true
        return super.mouseClicked(x, y, button)
    }

    override fun mouseScrolled(x: Double, y: Double, delta: Double): Boolean {
        bar.by((-delta * CELL * 2).toInt())
        return true
    }

    override fun onClose() {
        Input.open(parent)
    }

    private companion object {
        const val CELL = 20
        const val TOP = 60

        /** Room right of the icons for the scroll bar. */
        const val BAR = 6
    }
}
