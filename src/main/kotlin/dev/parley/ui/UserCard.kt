package dev.parley.ui

import dev.pane.FlatField
import dev.pane.Hits
import dev.pane.PopupMenu
import dev.pane.Slots
import dev.pane.Theme
import dev.parley.chat.DmTabs
import dev.parley.chat.Notes
import dev.parley.chat.Players
import dev.parley.chat.Profiles
import dev.parley.chat.Vibes
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.scores.PlayerTeam
import org.lwjgl.glfw.GLFW

/**
 * A player at a glance, as Discord's profile: what the server says of them (the text on their name, their rank,
 * their ping) and what you keep (your nick for them, a note, favorite, trusted or wary, muted). [UserCard] is the
 * whole card, a screen of its own; [compact] the small one shown on hovering a member.
 */
object UserCards {
    /** What there is to show of [name]. */
    class Facts(val name: String) {
        private val mc = Minecraft.getInstance()
        val info: PlayerInfo? = mc.connection?.listedOnlinePlayers?.firstOrNull { it.profile.name.equals(name, ignoreCase = true) }
        val online = info != null
        val nick = DmTabs.nick(name)
        val color: Int = info?.let { NameColors.listColors(listed(it), name)?.first() } ?: Players.color(name) ?: Theme.TEXT
        val rank: String? = (Profiles.get(name)?.rank?.let { ChatFormatting.stripFormatting(it) } ?: info?.let { MembersPanel.rankOf(ChatFormatting.stripFormatting(listed(it).string) ?: "", name) })
            ?.replace("[", "")?.replace("]", "")?.trim()?.ifEmpty { null }
        val ping = info?.latency?.takeIf { it > 0 }
        val hover: Component? = Profiles.get(name)?.hover
        val note = Notes.get(name)
        val vibe = Vibes.get(name)
        val favorite = DmTabs.isFavorite(name)
        val muted = DmTabs.isMuted(name)
    }

    fun listed(info: PlayerInfo): Component =
        info.tabListDisplayName ?: PlayerTeam.formatNameForTeam(info.team, Component.literal(info.profile.name))

    /** rank · 34 ms · online, or offline. */
    fun status(f: Facts): String = listOfNotNull(f.rank, f.ping?.let { "$it ms" }, if (f.online) "online" else "offline").joinToString(" · ")

    private const val COMPACT_W = 160

    /** The small card by the mouse at [mx], [my]: the face, names, status, your marks and note, the server's first lines. */
    fun compact(g: GuiGraphics, font: Font, name: String, mx: Int, my: Int) {
        val f = Facts(name)
        val inner = COMPACT_W - 12
        val server = f.hover?.let { font.split(it, inner) }.orEmpty().take(4)
        val note = f.note?.let { font.split(Component.literal(it), inner) }.orEmpty().take(2)
        val marks = marks(f)
        val h = 6 + 18 + 4 + (if (marks.isNotEmpty()) 11 else 0) + note.size * 10 + (if (server.isNotEmpty()) 4 + server.size * 10 else 0) + 4 + 9
        val win = Minecraft.getInstance().window
        val x = (mx - COMPACT_W - 8).let { if (it < 2) mx + 12 else it }.coerceAtMost(win.guiScaledWidth - COMPACT_W - 2)
        val y = (my - 8).coerceIn(2, maxOf(2, win.guiScaledHeight - h - 2))
        g.pose().pushPose()
        g.pose().translate(0f, 0f, 400f)
        Theme.panel(g, x, y, COMPACT_W, h, f.color)
        var cy = y + 6
        Slots.face(g, name, x + 8, cy, 16)
        g.drawString(font, Theme.fit(font, f.nick ?: name, inner - 22), x + 30, cy, f.color, false)
        g.drawString(font, Theme.fit(font, (if (f.nick != null) "$name · " else "") + status(f), inner - 22), x + 30, cy + 10, Theme.MUTED, false)
        cy += 22
        if (marks.isNotEmpty()) {
            var mxx = x + 8
            for ((text, color) in marks) {
                g.drawString(font, text, mxx, cy, color, false)
                mxx += font.width(text) + 6
            }
            cy += 11
        }
        for (line in note) {
            g.drawString(font, line, x + 8, cy, Theme.TIME, false)
            cy += 10
        }
        if (server.isNotEmpty()) {
            g.fill(x + 8, cy + 1, x + COMPACT_W - 6, cy + 2, Theme.TRACK)
            cy += 4
            for (line in server) {
                g.drawString(font, line, x + 8, cy, Theme.TEXT, false)
                cy += 10
            }
        }
        Theme.big(g, font, "Click for profile · right-click for more", x + 8f, cy + 4f, Theme.FAINT, 0.75f, false)
        g.pose().popPose()
    }

    /** Your marks on them, as words in their colors. */
    fun marks(f: Facts): List<Pair<String, Int>> = listOfNotNull(
        if (f.favorite) "★ Favorite" to Theme.SKYNET else null,
        f.vibe?.let { "${it.mark} ${it.label}" to it.color },
        if (f.muted) "Muted" to Theme.FAINT else null,
    )

    /** Opens [name]'s card over the chat; back to it on closing. */
    fun open(name: String) {
        val mc = Minecraft.getInstance()
        mc.setScreen(UserCard(name, mc.screen))
    }
}

/** A player's whole card, over the screen it was opened from. */
class UserCard(private val name: String, private val parent: Screen?) : Screen(Component.literal(name)) {
    private val hits = Hits()
    private lateinit var nickField: FlatField
    private lateinit var noteField: FlatField

    private val w = 240
    private var x = 0
    private var y = 0
    private var h = 0

    override fun init() {
        x = (width - w) / 2
        nickField = FlatField(font, 0, 0, w - 20, 14, "Only you see it").apply {
            setMaxLength(32)
            value = DmTabs.nick(name) ?: ""
        }
        noteField = FlatField(font, 0, 0, w - 20, 14, "A note for yourself").apply {
            setMaxLength(256)
            value = Notes.get(name) ?: ""
        }
        addRenderableWidget(nickField)
        addRenderableWidget(noteField)
    }

    override fun isPauseScreen() = false

    /** Your nick and note, kept as typed. */
    private fun keep() {
        if (nickField.value.trim() != (DmTabs.nick(name) ?: "")) DmTabs.setNick(name, nickField.value)
        if (noteField.value.trim() != (Notes.get(name) ?: "")) Notes.set(name, noteField.value.trim())
    }

    override fun onClose() {
        keep()
        minecraft!!.setScreen(parent)
    }

    override fun render(g: GuiGraphics, mx: Int, my: Int, delta: Float) {
        parent?.render(g, -1, -1, delta)
        g.pose().pushPose()
        g.pose().translate(0f, 0f, 300f)
        g.fill(0, 0, width, height, 0x80000000.toInt())
        hits.clear()
        val f = UserCards.Facts(name)
        val inner = w - 20
        val server: List<FormattedCharSequence> = f.hover?.let { font.split(it, inner) }.orEmpty()
        h = 34 + 14 + (if (server.isNotEmpty()) 14 + server.size * 10 else 0) + 2 * 30 + 18 + 22 + 8
        y = ((height - h) / 2).coerceAtLeast(4)

        // a band in their color, their face over it
        Theme.panel(g, x, y, w, h)
        g.fill(x, y, x + w, y + 20, Theme.alpha(f.color, 0x60))
        g.fill(x + 7, y + 9, x + 35, y + 37, Theme.PANEL)
        Slots.face(g, name, x + 9, y + 11, 24)
        g.fill(x + 30, y + 31, x + 35, y + 36, Theme.PANEL)
        g.fill(x + 31, y + 32, x + 34, y + 35, if (f.online) Theme.MONEY else Theme.FAINT)
        Theme.big(g, font, Theme.fit(font, f.nick ?: name, (inner - 40) * 2 / 3), x + 42f, y + 22f, f.color, 1.25f, false)
        var cy = y + 40
        g.drawString(font, Theme.fit(font, (if (f.nick != null) "$name · " else "") + UserCards.status(f), inner), x + 10, cy, Theme.MUTED, false)
        cy += 14

        if (server.isNotEmpty()) {
            Theme.heading(g, font, "From the server", x + 10, cy)
            cy += 12
            for (line in server) {
                g.drawString(font, line, x + 10, cy, Theme.TEXT, false)
                cy += 10
            }
            cy += 2
        }

        Theme.heading(g, font, "Your nickname for them", x + 10, cy)
        nickField.place(x + 10, cy + 10, inner, 14)
        cy += 30
        Theme.heading(g, font, "Note", x + 10, cy)
        noteField.place(x + 10, cy + 10, inner, 14)
        cy += 30

        // your marks: each a chip, lit while on
        var cx = x + 10
        cx += hits.chip(g, font, "★ Favorite", f.favorite, Theme.SKYNET, cx, cy, mx, my) { DmTabs.toggleFavorite(name) } + 4
        for (v in Vibes.Vibe.entries) cx += hits.chip(g, font, "${v.mark} ${v.label}", f.vibe == v, v.color, cx, cy, mx, my) { Vibes.toggle(name, v) } + 4
        hits.chip(g, font, if (f.muted) "Muted" else "Mute", f.muted, Theme.ARENA, cx, cy, mx, my) { DmTabs.toggleMute(name) }
        cy += 22

        // what to do: a DM first
        var bx = x + 10
        if (!name.equals(minecraft!!.user.name, ignoreCase = true)) {
            bx += hits.button(g, font, "Message", bx, cy, mx, my, primary = true) {
                keep()
                minecraft!!.setScreen(ChatScreen(""))
                DmTabs.message(name)
            } + 4
            bx += hits.button(g, font, "Mention", bx, cy, mx, my) {
                keep()
                minecraft!!.setScreen(ChatScreen(ChatApp.draft() + "$name "))
            } + 4
        }
        bx += hits.button(g, font, "Copy name", bx, cy, mx, my) { minecraft!!.keyboardHandler.clipboard = name } + 4
        val extras = PlayerMenu.extras(name)
        if (extras.isNotEmpty()) {
            val at = bx
            val top = cy + 16
            hits.button(g, font, "More…", bx, cy, mx, my) { PopupMenu.open(null, extras.toList(), at, top) }
        }
        g.pose().popPose()
        g.pose().pushPose()
        g.pose().translate(0f, 0f, 310f)
        nickField.render(g, mx, my, delta)
        noteField.render(g, mx, my, delta)
        PopupMenu.render(g, font, mx, my)
        g.pose().popPose()
    }

    override fun mouseClicked(mx: Double, my: Double, button: Int): Boolean {
        if (PopupMenu.click(mx, my)) return true
        if (hits.click(mx, my)) return true
        // outside the card: closed, as a popout
        if (mx < x || mx >= x + w || my < y || my >= y + h) {
            onClose()
            return true
        }
        return super.mouseClicked(mx, my, button)
    }

    override fun keyPressed(key: Int, scan: Int, mods: Int): Boolean {
        if (key == GLFW.GLFW_KEY_ENTER && (nickField.isFocused || noteField.isFocused)) {
            keep()
            setFocused(null)
            return true
        }
        return super.keyPressed(key, scan, mods)
    }
}
