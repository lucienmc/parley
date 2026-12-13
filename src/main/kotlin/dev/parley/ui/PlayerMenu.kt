package dev.parley.ui

import dev.pane.PopupMenu
import dev.parley.Parley
import dev.parley.chat.DmAlerts
import dev.parley.chat.DmTabs
import net.minecraft.client.Minecraft

/**
 * What a player's right-click menu offers wherever they are: in the chat, the members list or their tab. Short:
 * what you keep about them (nickname, note, trusted or wary) is on their card.
 */
object PlayerMenu {
    fun profile(name: String) = PopupMenu.Item("Profile", "☺") { UserCards.open(name) }

    fun favorite(name: String) = PopupMenu.Item("Favorite", "★", checked = DmTabs.isFavorite(name)) { DmTabs.toggleFavorite(name) }

    /** No toast, sound or badge for their DMs, their messages obscured or hidden: nothing of theirs deleted. */
    fun mute(name: String) = PopupMenu.Item("Mute", "♪", checked = DmTabs.isMuted(name)) { DmTabs.toggleMute(name) }

    /** What other mods add to a player's menu. */
    fun extras(name: String): Array<PopupMenu.Item> = Parley.playerMenu.flatMap { it(name) }.toTypedArray()

    /** Toasts and desktop notifications for their DMs, each on or off. */
    fun alerts(name: String): List<PopupMenu.Item> {
        val favorite = DmTabs.isFavorite(name)
        return listOf(
            PopupMenu.Item("Toasts", "▤", checked = DmAlerts.toasts(name, favorite)) { DmAlerts.toggleToasts(name, favorite) },
            PopupMenu.Item("Desktop notifications", "⚑", checked = DmAlerts.desktop(name, favorite)) { DmAlerts.toggleDesktop(name, favorite) },
        )
    }

    fun dm(name: String) = PopupMenu.Item("Message", "✉") { DmTabs.message(name) }

    fun copyName(name: String) = PopupMenu.Item("Copy name", "⎘") { Minecraft.getInstance().keyboardHandler.clipboard = name }

    /** A player's whole menu, as the members list and the player list give it. */
    fun menu(name: String): List<PopupMenu.Item> = listOf(
        profile(name),
        dm(name),
        copyName(name),
        PopupMenu.separator(),
        favorite(name),
        mute(name),
        *extras(name),
    )
}
