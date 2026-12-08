package dev.parley.chat

import dev.parley.Parley

/** What you wrote down about a player, by their lowercased name. Kept in the config. */
object Notes {
    fun get(name: String): String? = Parley.config.notes[name.lowercase()]?.ifBlank { null }

    /** Blank takes the note away. */
    fun set(name: String, note: String) {
        val key = name.lowercase()
        if (note.isBlank()) Parley.config.notes -= key else Parley.config.notes[key] = note.trim()
        Parley.config.save()
    }
}
