package dev.parley.ui

import dev.pane.Theme

/**
 * The colors a channel of the config's can have, Theme's own, by the name the config keeps: its stripe in the
 * compact chat and its # in the sidebar. Empty is automatic, by its place among the channels.
 */
object ChannelColors {
    val all: List<Pair<String, Int>> = listOf(
        "blue" to Theme.CYAN,
        "green" to Theme.GREEN,
        "yellow" to Theme.YELLOW,
        "orange" to Theme.ORANGE,
        "teal" to Theme.TEAL,
        "gold" to Theme.GOLD,
        "purple" to Theme.PURPLE,
        "red" to Theme.RED,
    )

    /** What automatic picks from: not the DMs' purple nor the arena's red. */
    private const val AUTO = 6

    /** The names, automatic ("") first, for a selector. */
    val names: List<String> = listOf("") + all.map { it.first }

    /** The color named, or for "" (or a name no longer known) the [index]th channel's. */
    fun of(name: String, index: Int): Int = all.firstOrNull { it.first == name }?.second ?: all[index.mod(AUTO)].second

    /** The color named; null for "" or a name no longer known. */
    fun named(name: String): Int? = all.firstOrNull { it.first == name }?.second

    fun label(name: String): String = if (name.isEmpty()) "Automatic" else name.replaceFirstChar { it.uppercase() }

    /** The one after it, back to automatic after the last. */
    fun next(name: String): String = names[(names.indexOf(name) + 1).mod(names.size)]
}
