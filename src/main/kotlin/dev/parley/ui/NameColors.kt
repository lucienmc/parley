package dev.parley.ui

import dev.pane.Theme
import dev.parley.chat.Players
import dev.parley.compat.Game
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.TextColor
import net.minecraft.world.scores.PlayerTeam
import java.util.Optional

/**
 * Players' names in the colors the player list (Tab) gives them: their team's or rank's, or a gradient, a
 * color per letter.
 */
object NameColors {
    /** The name as the player list shows it, prefix and all; null if they aren't in it. */
    fun shown(name: String): Component? {
        val info = Minecraft.getInstance().connection?.onlinePlayers
            ?.firstOrNull { it.profile.name.equals(name, ignoreCase = true) } ?: return null
        return info.tabListDisplayName ?: PlayerTeam.formatNameForTeam(info.team, Component.literal(info.profile.name))
    }

    /** Their color in the player list (a gradient's first), as an ARGB int, or the one it gave them last; null if none known. */
    fun tab(name: String): Int? = colors(name)?.first()

    /** Their color, else the one [component] gives their name, else [fallback]: a gradient's first. */
    fun of(name: String, component: Component? = null, fallback: Int = Theme.TEXT): Int =
        colors(name, component)?.first() ?: fallback

    /**
     * Each letter's color of [name], ARGB. From the player list, else the colors it gave them last, else
     * [chat]'s (a line they wrote); a gradient wins over a plain color wherever it is from. Null for none.
     */
    fun colors(name: String, chat: Component? = null): IntArray? {
        val tab = inList(name) ?: Players.colors(name)
        if (tab != null && isGradient(tab)) return tab
        val line = chat?.let { colorsIn(it, name) }
        if (line != null && isGradient(line)) return line
        return tab ?: line
    }

    /** Each letter's color of [name] in the player list now; null if they aren't in it. */
    fun inList(name: String): IntArray? = shown(name)?.let { listColors(it, name) }

    /**
     * Each letter's color of [name] in a player list entry. Shown by a nick the server gave them ("[Ultra]
     * Inoccicicle" for Inocciduus), the nick's colors, after the rank, spread over the name's letters.
     */
    fun listColors(entry: Component, name: String): IntArray? {
        colorsIn(entry, name)?.let { return it }
        val plain = ChatFormatting.stripFormatting(entry.string)?.trim() ?: return null
        val nick = plain.substringAfterLast("] ").trim().ifEmpty { return null }
        val colors = colorsIn(entry, nick) ?: return null
        return spread(colors, name.length)
    }

    /** [colors] stretched or squeezed to [n] letters, blending between them. */
    internal fun spread(colors: IntArray, n: Int): IntArray {
        if (n <= 0) return IntArray(0)
        if (colors.size == 1 || n == 1) return IntArray(n) { colors[0] }
        return IntArray(n) { i ->
            val t = i.toFloat() * (colors.size - 1) / (n - 1)
            val a = colors[t.toInt().coerceAtMost(colors.size - 1)]
            val b = colors[(t.toInt() + 1).coerceAtMost(colors.size - 1)]
            val f = t - t.toInt()
            var out = 0xFF000000.toInt()
            for (shift in intArrayOf(16, 8, 0)) {
                val ca = (a shr shift) and 0xFF
                val cb = (b shr shift) and 0xFF
                out = out or (((ca + (cb - ca) * f).toInt() and 0xFF) shl shift)
            }
            out
        }
    }

    fun isGradient(colors: IntArray): Boolean = colors.any { it != colors[0] }

    /**
     * [label] for [name] in their colors: letter by letter while it is their name (or the start of it, cut
     * short), in the first color for a nick you gave them; [fallback] with none known.
     */
    fun text(name: String, label: String, chat: Component? = null, fallback: Int = Theme.TEXT): Component {
        val colors = colors(name, chat) ?: return Component.literal(label).withStyle(Style.EMPTY.withColor(fallback and 0xFFFFFF))
        val same = name.startsWith(label.removeSuffix("…"), ignoreCase = true)
        if (!same || !isGradient(colors)) return Component.literal(label).withStyle(Style.EMPTY.withColor(colors[0] and 0xFFFFFF))
        val out: MutableComponent = Component.empty()
        for ((i, ch) in label.withIndex()) {
            out.append(Component.literal(ch.toString()).withStyle(Style.EMPTY.withColor(colors[minOf(i, colors.size - 1)] and 0xFFFFFF)))
        }
        return out
    }

    /**
     * Each letter's color of [name] where it first appears in [component], styles and legacy § codes both,
     * white for a letter without; null if it isn't there or no letter has a color.
     */
    fun colorsIn(component: Component, name: String): IntArray? {
        val plain = ChatFormatting.stripFormatting(component.string) ?: return null
        val from = plain.indexOf(name, ignoreCase = true)
        if (from < 0 || name.isEmpty()) return null
        val found = arrayOfNulls<TextColor>(name.length)
        var seen = 0
        component.visit<Unit>({ style, s ->
            var legacy: TextColor? = null
            var i = 0
            while (i < s.length) {
                if (s[i] == '§' && i + 1 < s.length) {
                    val f = ChatFormatting.getByCode(s[i + 1])
                    if (f != null) Game.legacyColor(f)?.let { legacy = it }
                    if (f == ChatFormatting.RESET) legacy = null
                    i += 2
                    continue
                }
                if (seen >= from + name.length) return@visit Optional.of(Unit)
                if (seen >= from) found[seen - from] = legacy ?: style.color
                seen++
                i++
            }
            Optional.empty()
        }, Style.EMPTY)
        if (found.all { it == null }) return null
        return IntArray(found.size) { 0xFF000000.toInt() or (found[it]?.value ?: 0xFFFFFF) }
    }

    /** The color of the first letter of [name] in [component]; null for none. */
    fun at(component: Component, name: String): Int? = colorsIn(component, name)?.first()

    /**
     * The component with [name], where it first appears, in [colors] (one per letter, or one for all) instead
     * of its own: the rest as it was, styles and legacy § codes kept.
     */
    fun recolor(component: Component, name: String, colors: IntArray): Component {
        val plain = ChatFormatting.stripFormatting(component.string) ?: return component
        val from = plain.indexOf(name)
        if (from < 0 || colors.isEmpty()) return component
        val to = from + name.length
        val out = Component.empty()
        var seen = 0
        component.visit<Unit>({ style, s ->
            val buf = StringBuilder()
            // the legacy codes so far in this piece, put back after the name for what follows it
            val codes = StringBuilder()
            fun flush() {
                if (buf.isNotEmpty()) out.append(Component.literal(buf.toString()).withStyle(style))
                buf.clear()
            }
            var i = 0
            while (i < s.length) {
                if (s[i] == '§' && i + 1 < s.length) {
                    val code = s.substring(i, i + 2)
                    codes.append(code)
                    if (seen !in from until to) buf.append(code)
                    i += 2
                    continue
                }
                if (seen in from until to) {
                    flush()
                    val color = colors[minOf(seen - from, colors.size - 1)]
                    out.append(Component.literal(s[i].toString()).withStyle(style.withColor(color and 0xFFFFFF)))
                    if (seen == to - 1) buf.append(codes)
                } else {
                    buf.append(s[i])
                }
                seen++
                i++
            }
            flush()
            Optional.empty()
        }, Style.EMPTY)
        return out
    }
}
