package dev.parley.chat

import dev.pane.Theme
import dev.parley.compat.Game
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style
import java.net.URI
import java.util.Optional

/** Web addresses in messages: found in plain text, which most servers send them as, underlined and made to open on a click. */
object Links {
    /** An address in a text: from [start] until [end], opening [url]. */
    data class Link(val start: Int, val end: Int, val url: String)

    /** With no https:// before it: "www.", an ending few words have, or one more words have ("trust.me") with a path after it. */
    private val ADDRESS = Regex(
        """(?i)(?<![\w@.\-/])(?:https?://[^\s§]+""" +
            """|www\.[a-z0-9-]+(?:\.[a-z0-9-]+)+(?::\d+)?(?:[/?#][^\s§]*)?""" +
            """|(?:[a-z0-9-]+\.)+(?:com|net|org|gg|io|dev|app|xyz|fr|de|uk|eu)(?![\w-]|\.\w)(?::\d+)?(?:[/?#][^\s§]*)?""" +
            """|(?:[a-z0-9-]+\.)+[a-z]{2,}/[^\s§]+)""",
    )

    /** The addresses in [text], in order. */
    fun find(text: String): List<Link> {
        if ('.' !in text && "://" !in text) return emptyList()
        return ADDRESS.findAll(text).mapNotNull { m ->
            val shown = trim(m.value)
            val url = if (shown.contains("://")) shown else "https://$shown"
            if (host(url) == null) null else Link(m.range.first, m.range.first + shown.length, url)
        }.toList()
    }

    /** Without the sentence's punctuation after it, nor a bracket opened before it. */
    private fun trim(s: String): String {
        var end = s.length
        while (end > 0) {
            val c = s[end - 1]
            val open = when (c) {
                ')' -> '('
                ']' -> '['
                '}' -> '{'
                else -> null
            }
            val part = s.substring(0, end)
            val stray = if (open != null) part.count { it == c } > part.count { it == open } else c in ".,;:!?'\"<>*"
            if (!stray) break
            end--
        }
        return s.substring(0, end)
    }

    /** The site [url] is on; null for what is no web address. */
    fun host(url: String): String? = runCatching { URI(url) }.getOrNull()
        ?.takeIf { it.scheme.equals("http", ignoreCase = true) || it.scheme.equals("https", ignoreCase = true) }?.host

    /**
     * [component] with its addresses underlined, in the links' color, opening on a click whatever the server put on
     * the message (often a /msg); text the server made a link keeps where it goes. The rest as it was, legacy §
     * codes kept.
     */
    fun mark(component: Component): Component {
        val links = find(ChatFormatting.stripFormatting(component.string) ?: return component)
        var served = false
        component.visit<Unit>({ style, _ ->
            if (Game.url(style) != null) served = true
            Optional.empty()
        }, Style.EMPTY)
        if (links.isEmpty() && !served) return component
        val out: MutableComponent = Component.empty()
        var seen = 0
        component.visit<Unit>({ style, s ->
            val buf = StringBuilder()
            // the legacy codes so far in this piece, put back after a link for what follows it
            val codes = StringBuilder()
            val own = Game.url(style)
            var open: String? = own
            fun flush() {
                if (buf.isNotEmpty()) out.append(Component.literal(buf.toString()).withStyle(open?.let { linked(style, it) } ?: style))
                buf.clear()
            }
            var i = 0
            while (i < s.length) {
                if (s[i] == '§' && i + 1 < s.length) {
                    codes.append(s, i, i + 2)
                    if (open == null) buf.append(s, i, i + 2)
                    i += 2
                    continue
                }
                val now = own ?: links.firstOrNull { seen >= it.start && seen < it.end }?.url
                if (now != open) {
                    flush()
                    open = now
                    if (now == null) buf.append(codes)
                }
                buf.append(s[i])
                seen++
                i++
            }
            flush()
            Optional.empty()
        }, Style.EMPTY)
        return out
    }

    private fun linked(style: Style, url: String): Style =
        Game.opens(style.withColor(Theme.CYAN and 0xFFFFFF).withUnderlined(true), url)
}
