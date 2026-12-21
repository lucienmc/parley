package dev.parley.ui

import dev.pane.Theme
import dev.parley.compat.Game
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Lines drawn as the chat draws its own, in its scale, width, line spacing and background, stacked upward
 * from a point on screen. Open with [begin], add lines lowest first, then [end].
 */
class ChatLines private constructor(private val g: GuiGraphics, left: Int, bottom: Int) {
    private val font = Minecraft.getInstance().font
    private val lineH: Int
    private val textY: Int
    private val width: Int
    private val background: Double

    /** The bottom of the next line, in the chat's scale. */
    private var y = 0

    init {
        val mc = Minecraft.getInstance()
        val scale = Game.chatScale().toFloat()
        val spacing = mc.options.chatLineSpacing().get()
        lineH = (9.0 * (spacing + 1.0)).toInt()
        textY = (-8.0 * (spacing + 1.0) + 4.0 * spacing).roundToInt()
        width = ceil(Game.chatWidth() / scale).toInt() + 8
        background = mc.options.textBackgroundOpacity().get()
        g.pose().pushPose()
        // the point on screen, then the chat's scale from there
        g.pose().translate(left.toFloat(), bottom.toFloat(), 0f)
        g.pose().scale(scale, scale, 1f)
    }

    /** The message wrapped as the chat wraps it, for text starting [indent] in. */
    fun wrap(message: Component, indent: Int): List<FormattedCharSequence> = font.split(message, width - indent - 4)

    /**
     * One line over the last, its text [indent] in at [alpha] (0 to 255), its background at [fade] of the
     * chat's. Returns where its text is drawn, for anything beside it.
     */
    fun line(text: FormattedCharSequence, indent: Int, alpha: Int, fade: Double): Int {
        g.fill(0, y - lineH, width, y, (255 * fade * background).toInt() shl 24)
        val at = y + textY
        g.drawString(font, text, indent, at, Theme.alpha(Theme.TEXT, alpha), false)
        y -= lineH
        return at
    }

    fun end() = g.pose().popPose()

    companion object {
        /** Lines going up from [bottom], starting at [left], both on screen. */
        fun begin(g: GuiGraphics, left: Int, bottom: Int) = ChatLines(g, left, bottom)
    }
}
