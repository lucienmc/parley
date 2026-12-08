package dev.parley.ui

import com.mojang.blaze3d.systems.RenderSystem
import dev.parley.Parley
import dev.parley.chat.ChatLine
import dev.parley.chat.DmTabs
import dev.uikit.Slots
import dev.uikit.Theme
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.entity.player.ChatVisiblity
import kotlin.math.ceil

/**
 * The latest DMs just over the closed chat, as Discord's cards: a bar in the player's color, their face and
 * name (or nick), and what they wrote under it, without the "[Bob -> me]". DMs in a row with the same player
 * share a card. Fading as chat lines do; DMs aren't in the chat itself: they live in their tabs.
 * Only with the game's own chat lines: the compact feed shows DMs among its lines, looking like them.
 */
object DmFeed {
    private class Card(val name: String, val sent: Boolean, var at: Long) {
        val bodies = ArrayList<Component>()
    }

    private const val CARDS = 3

    /** Lines of text a card keeps, its latest. */
    private const val BODY_LINES = 4

    /** As long as the chat shows a line, fading over its last second. */
    private const val SHOWN_MS = 10_000L
    private const val FADE_MS = 1_000L
    private const val PAD = 4
    private const val INDENT = 6 + 8 + 4
    private const val GAP = 2
    private val cards = ArrayDeque<Card>()

    /** A DM with [name], received or sent: its text without the "[Bob -> me] ", formatting kept. */
    fun add(name: String, message: Component) {
        val text = ChatFormatting.stripFormatting(message.string) ?: return
        val line = ChatLine.parse(text)
        val sent = line?.type == ChatLine.Type.SENT
        val body = line?.message?.let { ChatApp.drop(message, text.length - it.length) } ?: message
        val now = System.currentTimeMillis()
        val last = cards.lastOrNull()
        val card = if (last != null && last.name.equals(name, ignoreCase = true) && last.sent == sent && now - last.at < SHOWN_MS) {
            last.also { it.at = now }
        } else {
            Card(name, sent, now).also { cards.addLast(it) }
        }
        card.bodies += body
        while (card.bodies.size > BODY_LINES) card.bodies.removeFirst()
        while (cards.size > CARDS) cards.removeFirst()
    }

    fun render(g: GuiGraphics, delta: Float) {
        val mc = Minecraft.getInstance()
        if (!Parley.config.dmOverlay || cards.isEmpty() || mc.screen is ChatScreen || ChatApp.compact() ||
            mc.options.chatVisibility().get() == ChatVisiblity.HIDDEN
        ) {
            return
        }
        val now = System.currentTimeMillis()
        cards.removeAll { now - it.at > SHOWN_MS }
        if (cards.isEmpty()) return

        val font = mc.font
        val chat = mc.gui.chat
        val scale = chat.scale.toFloat()
        val width = ceil(chat.width / scale).toInt() + 8
        val opacity = mc.options.chatOpacity().get() * 0.9 + 0.1
        g.pose().pushPose()
        g.pose().translate(ChatTabBar.chatLeft().toFloat(), (ChatTabBar.chatTop(g.guiHeight()) - 2 - ChatTabBar.hudStrip()).toFloat(), 0f)
        g.pose().scale(scale, scale, 1f)
        RenderSystem.enableBlend()
        // newest lowest, right over the chat's own lines
        var bottom = 0
        for (c in cards.asReversed()) {
            val fade = minOf(1.0, (SHOWN_MS - (now - c.at)) / FADE_MS.toDouble()) * opacity
            val alpha = (255 * fade).toInt()
            if (alpha <= 3) continue
            val lines: List<FormattedCharSequence> = c.bodies.flatMap { font.split(it, width - INDENT - PAD) }.takeLast(BODY_LINES)
            val h = PAD + 9 + 2 + lines.size * 9 + PAD - 1
            val top = bottom - h
            val accent = NameColors.tab(c.name) ?: 0xFF5865F2.toInt()
            g.fill(0, top, width, bottom, ((0xD8 * fade).toInt() shl 24) or 0x111214)
            g.fill(0, top, 2, bottom, Theme.alpha(accent, alpha))

            g.setColor(1f, 1f, 1f, alpha / 255f)
            Slots.face(g, c.name, 6, top + PAD, 8)
            g.setColor(1f, 1f, 1f, 1f)

            val label = DmTabs.nick(c.name) ?: c.name
            var x = INDENT
            if (c.sent) {
                g.drawString(font, "You → ", x, top + PAD, Theme.alpha(Theme.MUTED, alpha), false)
                x += font.width("You → ")
            }
            g.drawString(font, NameColors.text(c.name, label, null, accent), x, top + PAD, Theme.alpha(Theme.TEXT, alpha), false)
            val tag = "DM"
            g.drawString(font, tag, width - PAD - font.width(tag), top + PAD, Theme.alpha(Theme.FAINT, alpha), false)
            var y = top + PAD + 9 + 2
            for (l in lines) {
                g.drawString(font, l, INDENT, y, Theme.alpha(0xFFDBDEE1.toInt(), alpha), false)
                y += 9
            }
            bottom = top - GAP
        }
        RenderSystem.disableBlend()
        g.pose().popPose()
    }
}
