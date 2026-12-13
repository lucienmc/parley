package dev.parley.chat

import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component

/**
 * What the server says about a player, as their messages carry it: the text shown on hovering their name (rank,
 * when they joined, playtime... whatever the server puts there), what a click on it does, and their rank. The
 * latest, this session only.
 */
object Profiles {
    class Seen(val hover: Component?, val click: ClickEvent?, val rank: String?, val at: Long)

    private val seen = HashMap<String, Seen>()

    /** A message of [name]'s came, with [hover] and [click] on their name and [rank] in its prefix. */
    fun saw(name: String, hover: Component?, click: ClickEvent?, rank: String?) {
        val old = seen[name.lowercase()]
        seen[name.lowercase()] = Seen(hover ?: old?.hover, click ?: old?.click, rank ?: old?.rank, System.currentTimeMillis())
    }

    fun get(name: String): Seen? = seen[name.lowercase()]
}
