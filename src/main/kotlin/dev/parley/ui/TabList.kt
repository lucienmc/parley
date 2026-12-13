package dev.parley.ui

import dev.pane.Theme
import dev.parley.Parley
import dev.parley.chat.DmTabs
import dev.parley.chat.Vibes
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style

/**
 * The player list (Tab), made more useful: ping in ms in place of the bars, favorites then the players you
 * DM at the top, a star, their account's name under a server nick, and your nick for them by their name, and how many are online under it.
 */
object TabList {
    /** What the ping's number takes beyond the bars' width. */
    const val PING_EXTRA = 14

    @JvmStatic
    fun on(): Boolean = Parley.config.betterTabList

    /** Favorites first, then whom you have a tab open with; the server's order otherwise. */
    @JvmStatic
    fun sort(players: List<PlayerInfo>): List<PlayerInfo> {
        if (!on()) return players
        return players.sortedBy { rank(it.profile.name) }
    }

    /** 0 for a favorite, 1 for whom you have a tab open with, 2 for anyone else. */
    fun rank(name: String): Int {
        val tab = DmTabs.playerTab(name) ?: return 2
        return if (DmTabs.isFavorite(tab)) 0 else 1
    }

    /** The name as the server gives it, with a star for a favorite, and the nick you gave them. */
    @JvmStatic
    fun name(info: PlayerInfo, shown: Component): Component {
        if (!on()) return shown
        val name = info.profile.name
        val tab = DmTabs.playerTab(name)
        val nick = DmTabs.nick(name)
        // a server nick hides who it is: their account's name, when the shown one doesn't have it
        val hidden = !(ChatFormatting.stripFormatting(shown.string) ?: "").contains(name, ignoreCase = true)
        val vibe = Vibes.get(name)
        if (tab == null && nick == null && !hidden && vibe == null) return shown
        val out = Component.empty()
        if (tab != null && DmTabs.isFavorite(tab)) out.append(Component.literal("★ ").withStyle(ChatFormatting.GOLD))
        out.append(shown)
        if (vibe != null) out.append(Component.literal(" ${vibe.mark}").withStyle(Style.EMPTY.withColor(vibe.color and 0xFFFFFF)))
        if (hidden) out.append(Component.literal(" ($name)").withStyle(ChatFormatting.GRAY))
        if (nick != null) out.append(Component.literal(" “$nick”").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC))
        if (tab != null && tab.unread > 0) out.append(Component.literal(" ✉${tab.unread}").withStyle(ChatFormatting.YELLOW))
        return out
    }

    /** The ping, right-aligned in the row's end: colored by how bad it is, grey while unknown. */
    @JvmStatic
    fun ping(g: GuiGraphics, width: Int, x: Int, y: Int, info: PlayerInfo) {
        val font = Minecraft.getInstance().font
        val ms = info.latency
        val text = if (ms <= 0) "?" else if (ms > 9999) "9999+" else ms.toString()
        val color = when {
            ms <= 0 -> Theme.FAINT
            ms < 80 -> Theme.MONEY
            ms < 150 -> Theme.TIME
            ms < 300 -> Theme.WARN
            else -> Theme.ARENA
        }
        g.pose().pushPose()
        g.pose().translate(0f, 0f, 100f)
        val scale = 0.75f
        val w = font.width(text) * scale
        g.pose().translate(x + width - 1 - w, y + 1.5f, 0f)
        g.pose().scale(scale, scale, 1f)
        g.drawString(font, text, 0, 0, color, true)
        g.pose().popPose()
    }

    /** The server's footer, then how many are online and their average ping. */
    @JvmStatic
    fun footer(footer: Component?): Component? {
        if (!on()) return footer
        val players = Minecraft.getInstance().connection?.listedOnlinePlayers ?: return footer
        val pings = players.map { it.latency }.filter { it > 0 }
        val line = Component.literal("${players.size} online").withStyle(ChatFormatting.GRAY)
        if (pings.isNotEmpty()) {
            line.append(Component.literal("  ·  ").withStyle(ChatFormatting.DARK_GRAY))
            line.append(Component.literal("avg ${pings.average().toInt()} ms").withStyle(ChatFormatting.GRAY))
        }
        if (footer == null) return line
        return Component.empty().append(footer).append("\n").append(line)
    }
}
