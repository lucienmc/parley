package dev.parley.ui

import dev.pane.PopupMenu
import dev.parley.Parley
import dev.parley.chat.DmTabs
import dev.parley.chat.Notes
import dev.parley.chat.Vibes
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen

/** What a player's right-click menu offers wherever they are: in the chat, the members list or their tab. */
object PlayerMenu {
    /** Back to the chat once a screen opened from the menu is done. */
    private fun backToChat() = Minecraft.getInstance().setScreen(ChatScreen(""))

    fun nickname(name: String) = PopupMenu.Item(if (DmTabs.nick(name) == null) "Nickname…" else "Change nickname…", "✎") {
        Minecraft.getInstance().setScreen(NickScreen(name) { backToChat() })
    }

    fun note(name: String) = PopupMenu.Item(if (Notes.get(name) == null) "Add note…" else "Edit note…", "✐") {
        Minecraft.getInstance().setScreen(NoteScreen(name) { backToChat() })
    }

    fun favorite(name: String) = PopupMenu.Item("Favorite", "★", checked = DmTabs.isFavorite(name)) { DmTabs.toggleFavorite(name) }

    /** Chill or a jerk: a mark by their name wherever it shows; again to take it away. */
    fun vibes(name: String): Array<PopupMenu.Item> = Vibes.Vibe.entries.map { v ->
        PopupMenu.Item(v.label, v.mark, checked = Vibes.get(name) == v) { Vibes.toggle(name, v) }
    }.toTypedArray()

    /** Their DMs still come, quietly: no toast, sound, desktop notification or red badge. */
    fun mute(name: String) = PopupMenu.Item("Mute", "♪", checked = DmTabs.isMuted(name)) { DmTabs.toggleMute(name) }

    /** The server's ignore command, where it has one: it keeps their chat and DMs from coming at all; again to stop. */
    fun ignore(name: String): PopupMenu.Item? {
        val command = Parley.profile().ignoreCommand(name) ?: return null
        return PopupMenu.Item("Ignore (/${command.substringBefore(' ')})", "⊘", danger = true) {
            Minecraft.getInstance().player?.connection?.sendCommand(command)
        }
    }

    /** What other mods add to a player's menu. */
    fun extras(name: String): Array<PopupMenu.Item> = Parley.playerMenu.flatMap { it(name) }.toTypedArray()

    fun dm(name: String) = PopupMenu.Item("Send DM", "✉") { DmTabs.message(name) }

    fun copyName(name: String) = PopupMenu.Item("Copy name", "⎘") { Minecraft.getInstance().keyboardHandler.clipboard = name }
}
