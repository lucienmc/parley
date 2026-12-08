package dev.parley.chat

import dev.parley.Parley
import dev.parley.ParleyConfig
import dev.parley.ui.DmToast
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents
import java.io.IOException

/**
 * A DM received: a toast and a sound, and a desktop notification while the game isn't focused. Quiet for a
 * moment after joining, when the server hands over what came while away: one toast then says how many.
 */
object DmAlerts {
    private const val QUIET_AFTER_JOIN_MS = 10_000L
    private const val SOUND_EVERY_MS = 1_500L

    private var quietUntil = 0L
    private var missed = 0
    private var lastSound = 0L

    fun register() {
        ClientPlayConnectionEvents.JOIN.register { _, _, _ ->
            quietUntil = System.currentTimeMillis() + QUIET_AFTER_JOIN_MS
            missed = 0
        }
    }

    /** Whether DMs now are most likely the ones the server hands over on joining, written while you were off. */
    fun quiet(now: Long): Boolean = now < quietUntil

    /** Called every tick: once the quiet after joining ends, what came meanwhile, in one toast. */
    fun tick() {
        if (missed == 0 || System.currentTimeMillis() < quietUntil) return
        DmToast.notice(
            Minecraft.getInstance().toasts,
            "$missed new DM" + if (missed == 1) "" else "s",
            "Waiting in your chat tabs",
        )
        missed = 0
    }

    internal fun received(from: String, message: String, favorite: Boolean) {
        if (DmTabs.isMuted(from)) return
        val c = Parley.config
        val now = System.currentTimeMillis()
        val mc = Minecraft.getInstance()
        val title = DmTabs.nick(from) ?: from
        if (toasts(from, favorite)) {
            if (now < quietUntil) {
                missed++
            } else {
                DmToast.show(mc.toasts, from, title, message)
                // one ping for a burst
                if (c.dmSound && now - lastSound > SOUND_EVERY_MS) {
                    lastSound = now
                    mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 1.6f))
                }
            }
        }
        if (now >= quietUntil && desktop(from, favorite) && !mc.isWindowActive) notify(title, message)
    }

    /** Whether the player's DMs make a toast: their own setting, else the one for everyone. */
    fun toasts(name: String, favorite: Boolean): Boolean =
        Parley.config.dmToastsFor[name.lowercase()] ?: wants(Parley.config.dmAlerts, favorite)

    /** Whether the player's DMs make a desktop notification: their own setting, else the one for everyone. */
    fun desktop(name: String, favorite: Boolean): Boolean =
        Parley.config.dmDesktopForPlayer[name.lowercase()] ?: wants(Parley.config.dmDesktopFor, favorite)

    fun toggleToasts(name: String, favorite: Boolean) =
        toggle(Parley.config.dmToastsFor, name, toasts(name, favorite), wants(Parley.config.dmAlerts, favorite))

    fun toggleDesktop(name: String, favorite: Boolean) =
        toggle(Parley.config.dmDesktopForPlayer, name, desktop(name, favorite), wants(Parley.config.dmDesktopFor, favorite))

    /** The player's own setting, flipped; dropped when it comes back to the one for everyone. */
    private fun toggle(own: MutableMap<String, Boolean>, name: String, now: Boolean, everyone: Boolean) {
        val key = name.lowercase()
        if (!now == everyone) own -= key else own[key] = !now
        Parley.config.save()
    }

    private fun wants(who: ParleyConfig.DmAlerts, favorite: Boolean): Boolean =
        who == ParleyConfig.DmAlerts.EVERYONE || (who == ParleyConfig.DmAlerts.FAVORITES && favorite)

    /** Through the system's own notifications; nothing where there is no way to. */
    fun notify(from: String, message: String) {
        val command = when (Util.getPlatform()) {
            // most notification daemons read the body as markup
            Util.OS.LINUX -> listOf("notify-send", "--app-name=Minecraft", "--icon=minecraft", from, escapeMarkup(message))
            Util.OS.OSX -> listOf(
                "osascript",
                "-e",
                "on run argv\ndisplay notification (item 2 of argv) with title (item 1 of argv)\nend run",
                from,
                message,
            )
            else -> return
        }
        try {
            ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        } catch (e: IOException) {
            Parley.LOG.debug("No desktop notification: {}", e.toString())
        }
    }

    private fun escapeMarkup(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
