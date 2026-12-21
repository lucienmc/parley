package dev.parley.chat

import dev.pane.Theme
import dev.parley.Parley

/** Your relation to a player, at a glance: trusted or one to be wary of, by their lowercased name. Kept in the config. */
object Vibes {
    enum class Vibe(val mark: String, val color: Int, val label: String) {
        TRUSTED("▲", Theme.GREEN, "Trusted"),
        WARY("▼", Theme.ORANGE, "Wary"),
    }

    fun get(name: String): Vibe? = when (Parley.config.vibes[name.lowercase()]) {
        1 -> Vibe.TRUSTED
        -1 -> Vibe.WARY
        else -> null
    }

    /** Sets [vibe], or takes it away when it is already theirs. */
    fun toggle(name: String, vibe: Vibe) {
        val key = name.lowercase()
        if (get(name) == vibe) {
            Parley.config.vibes -= key
        } else {
            Parley.config.vibes[key] = if (vibe == Vibe.TRUSTED) 1 else -1
        }
        Parley.config.save()
    }
}
