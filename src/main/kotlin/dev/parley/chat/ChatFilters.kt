package dev.parley.chat

import dev.parley.Parley
import dev.parley.ParleyConfig
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * Server spam hidden from the chat, by the config's regexes. Hidden lines are dropped before the chat keeps
 * them, so they don't push real lines out of its history; the log still has them, and handlers still see them.
 */
object ChatFilters {
    private var patterns: List<Pattern> = emptyList()

    /** What plugins and scripts hide besides the config's ([dev.parley.api.ParleyApi.hideLines]). */
    val plugins: MutableList<Pattern> = java.util.concurrent.CopyOnWriteArrayList()

    /** After the config changed. */
    fun reload(config: ParleyConfig) {
        patterns = compile(config)
    }

    fun compile(config: ParleyConfig): List<Pattern> = config.chatFilters.mapNotNull { f ->
        val source = f.pattern
        if (!f.enabled || source.isNullOrBlank()) return@mapNotNull null
        try {
            Pattern.compile(source)
        } catch (e: PatternSyntaxException) {
            Parley.LOG.warn("Chat filter {} is not a valid regex, skipped: {}", source, e.description)
            null
        }
    }

    /** Whether the line stays out of the chat. Only while connected. */
    @JvmStatic
    fun hides(message: Component): Boolean {
        if (!Parley.active()) return false
        val text = ChatFormatting.stripFormatting(message.string) ?: return false
        // the answer to a chat tab's channel switch, which the mod sent, not you
        if (DmTabs.hidesSwitchAnswer(text)) return true
        // a passing status: in the action bar instead
        if (ActionBarLines.takes(message, text)) return true
        // every line seen once, as it comes: ads are told by how often they are said
        if (Ads.observe(text) && Ads.hide()) return true
        return (patterns.isNotEmpty() && matches(patterns, text)) || (plugins.isNotEmpty() && matches(plugins, text))
    }

    fun matches(patterns: List<Pattern>, text: String): Boolean = patterns.any { it.matcher(text).find() }

    /** For the settings screen: why a regex is refused, if it is. */
    fun invalid(regex: String): String? = try {
        Pattern.compile(regex)
        null
    } catch (e: PatternSyntaxException) {
        e.description
    }
}
