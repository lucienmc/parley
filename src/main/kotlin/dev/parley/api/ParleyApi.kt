package dev.parley.api

import dev.parley.chat.ChatLine

/**
 * What a plugin can do to Parley: it is handed this once, from [ParleyPlugin.onParley], and registers what it adds.
 * Everything here takes plain values and Parley's own types, never the game's or a loader's, so a plugin, or a script
 * built on it, does not depend on either.
 */
interface ParleyApi {
    /** A server's chat, used while connected to an address it [ServerProfile.matches]. */
    fun profile(profile: ServerProfile)

    /** A channel between the config's own and Spam. */
    fun channel(channel: Channel)

    /** Items for a player's right-click menu, wherever it opens: [items] is asked each time, with their name. */
    fun playerMenu(items: (String) -> List<MenuItem>)

    /** Items for # Server's right-click menu. */
    fun serverMenu(items: () -> List<MenuItem>)

    /** Lines, formatting stripped, that look like chat but are not a player's: Parley leaves them as no one's. */
    fun ownLines(owns: (String) -> Boolean)

    /** Lines, formatting stripped, that [pattern] finds anywhere stay out of the chat, as a filter of the config's would. */
    fun hideLines(pattern: Regex)

    /** Called for each new line in the chat, as it comes. */
    fun onLine(listener: (LineEvent) -> Unit)

    /** Called with who sent a DM and what, as it comes (not your own). */
    fun onDm(listener: (from: String, message: String) -> Unit)

    /** Called when you send a chat message (not a command) from the chat. */
    fun onSent(listener: () -> Unit)

    /** While [hides] is true, the player list (Tab) is not drawn: the plugin shows something else on its key. */
    fun hideTabList(hides: () -> Boolean)
}

/** A plugin: found by the `parley` entrypoint of its mod, and given the [ParleyApi] when Parley starts. */
fun interface ParleyPlugin {
    fun onParley(api: ParleyApi)
}

/** An item of a menu a plugin adds to: [icon] a short glyph, [checked] a check box (null for none), [danger] drawn red. */
class MenuItem @JvmOverloads constructor(
    val label: String,
    val icon: String = "",
    val checked: Boolean? = null,
    val danger: Boolean = false,
    val action: () -> Unit,
)

/** A line that came in: its [text], formatting stripped, and what the server's profile reads from it, null for a server line. */
class LineEvent(val text: String, val chat: ChatLine?)
