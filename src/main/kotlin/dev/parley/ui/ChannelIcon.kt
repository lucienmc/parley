package dev.parley.ui

import dev.pane.PixelIcon
import dev.pane.Slots
import dev.parley.compat.Game
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.world.item.Item

/** A channel's icon by the name the config keeps: one of Pane's ("star"), drawn in the channel's color, or an item's id ("diamond"). */
object ChannelIcon {
    const val SIZE = PixelIcon.SIZE

    private val PIXEL = PixelIcon.values().associateBy { it.name.lowercase() }

    /** Pane's icons' names. */
    val pixels: List<String> = PIXEL.keys.toList()

    private val items = HashMap<String, Item?>()

    private fun item(name: String): Item? = items.getOrPut(name) { Game.item(name) }

    /** As the config keeps it: "Diamond Sword" is diamond_sword. */
    fun clean(typed: String): String = typed.trim().lowercase().replace(' ', '_').removePrefix("minecraft:")

    /** Whether there is one by that name, or none is asked for. */
    fun known(name: String): Boolean = name.isEmpty() || name in PIXEL || item(name) != null

    /** For people: "diamond_sword" is "Diamond sword". */
    fun label(name: String): String = name.substringAfter(':').replace('_', ' ').replaceFirstChar { it.uppercase() }

    /** What of [names] is found by [query], typed as a name or part of one. */
    fun search(names: List<String>, query: String): List<String> = clean(query).let { q -> names.filter { q in it } }

    /** The icon, [size] pixels wide, an icon of Pane's in [color]. False, nothing drawn, for none by that name. */
    fun draw(g: GuiGraphics, name: String, x: Int, y: Int, color: Int, size: Int = SIZE): Boolean {
        if (name.isEmpty()) return false
        PIXEL[name]?.let {
            // a whole scale only: in the middle of a larger place
            val at = (size - SIZE) / 2
            it.draw(g, x + at, y + at, 1, color)
            return true
        }
        val item = item(name) ?: return false
        g.pose().pushPose()
        g.pose().translate(x.toFloat(), y.toFloat(), 0f)
        g.pose().scale(size / 16f, size / 16f, 1f)
        g.renderItem(Slots.icon(item), 0, 0)
        g.pose().popPose()
        return true
    }
}
