package dev.parley.chat

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style
import java.util.Optional

object Chat {
    /** The text shown when hovering any part of the message, or null. */
    fun hoverText(message: Component): String? = message.visit({ style, _ ->
        val shown = style.hoverEvent?.getValue(HoverEvent.Action.SHOW_TEXT)
        val s = shown?.let { ChatFormatting.stripFormatting(it.string) }
        if (s.isNullOrBlank()) Optional.empty() else Optional.of(s.trim())
    }, Style.EMPTY).orElse(null)
}
