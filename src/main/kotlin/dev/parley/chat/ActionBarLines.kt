package dev.parley.chat

import dev.parley.Parley
import dev.parley.ParleyConfig
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/**
 * Server lines that are a passing status ("Teleporting…", "Welcome home."), shown in the action bar over the
 * hotbar instead of the chat: by the regexes in [Config.actionBarLines], each made from a line with Show in
 * action bar (right-click a message), names and numbers free to change.
 */
object ActionBarLines {
    private var patterns: List<Regex> = emptyList()

    fun reload(config: ParleyConfig) {
        patterns = config.actionBarLines.mapNotNull { runCatching { Regex(it) }.getOrNull() }
        dev.parley.ui.ChatApp.relayout()
    }

    /** Whether a line, formatting stripped, is one of them: out of the chat while they are. */
    fun matches(text: String): Boolean = patterns.any { it.containsMatchIn(text) }

    /** If the line is one of them: shown in the action bar, and true, so the chat leaves it out. */
    fun takes(message: Component, text: String): Boolean {
        if (patterns.none { it.containsMatchIn(text) }) return false
        Minecraft.getInstance().gui.setOverlayMessage(message, false)
        return true
    }

    /** A regex of theirs as a person reads it: "^Welcome home\.$" is "Welcome home.", a name, word or any text "…", a number "#". */
    fun readable(regex: String): String = regex.removePrefix("^").removeSuffix("$")
        .replace("\\S+", "…").replace("[\\d,.]+", "#").replace(".+", "…").replace(Regex("\\\\(.)"), "$1")
        .lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.firstOrNull() ?: regex

    /** Lines like that one go to the chat again. */
    fun remove(regex: String) {
        val config = Parley.config
        config.actionBarLines.remove(regex)
        config.save()
        reload(config)
    }

    /** Lines [regex] finds go to the action bar from now on. */
    fun addRegex(regex: String) {
        val config = Parley.config
        if (regex !in config.actionBarLines) config.actionBarLines += regex
        config.save()
        reload(config)
    }

    /** Lines like [text] go to the action bar from now on; [history], the chat's other lines, tells what changes. */
    fun add(text: String, history: List<String>) {
        val names = HashSet<String>()
        val mc = Minecraft.getInstance()
        names += mc.user.name
        mc.connection?.onlinePlayers?.forEach { names += it.profile.name }
        val regex = FilterSuggest.suggest(text, names, history).first().regex
        val config = Parley.config
        if (regex !in config.actionBarLines) config.actionBarLines += regex
        config.save()
        reload(config)
    }
}
