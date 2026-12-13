package dev.parley.chat

import dev.pane.Theme
import dev.parley.Parley

/** How you rate a player at a glance: chill or a jerk, by their lowercased name. Kept in the config. */
object Vibes {
    enum class Vibe(val mark: String, val color: Int, val label: String) {
        CHILL("▲", Theme.MONEY, "Chill"),
        JERK("▼", Theme.ARENA, "Jerk"),
    }

    fun get(name: String): Vibe? = when (Parley.config.vibes[name.lowercase()]) {
        1 -> Vibe.CHILL
        -1 -> Vibe.JERK
        else -> null
    }

    /** Sets [vibe], or takes it away when it is already theirs. */
    fun toggle(name: String, vibe: Vibe) {
        val key = name.lowercase()
        if (get(name) == vibe) {
            Parley.config.vibes -= key
        } else {
            Parley.config.vibes[key] = if (vibe == Vibe.CHILL) 1 else -1
        }
        Parley.config.save()
    }
}
