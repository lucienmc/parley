package dev.parley.chat

import dev.parley.ui.ChatApp
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.network.chat.Component

/**
 * The chat app's lines, kept between sessions per account in [History]'s file, all of them (or as many days as
 * the settings keep): the latest [ChatApp]'s worth put back when the account is next on a server. Lines are
 * written a few seconds after they come, together.
 */
object ChatHistory {
    /** How many are put back. */
    private const val RESTORED = 2_000
    private const val SAVE_MS = 5_000L

    private val waiting = ArrayList<HistoryStore.ChatRow>()
    private var savedAt = 0L

    fun register() {
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
            save()
            Speakers.save()
        }
    }

    /** A line came: written with the next ones. */
    fun add(m: ChatApp.Msg) {
        waiting += HistoryStore.ChatRow(m.at, m.session, m.reply, Component.Serializer.toJson(m.component))
    }

    fun tick(now: Long) {
        if (waiting.isNotEmpty() && now - savedAt > SAVE_MS) save()
    }

    fun save() {
        savedAt = System.currentTimeMillis()
        if (waiting.isEmpty()) return
        val rows = ArrayList(waiting)
        waiting.clear()
        History.run { it.addChat(rows) }
    }

    /** The game closing: written now, before it does. */
    fun saveNow() {
        save()
        History.close()
    }

    /** The account's latest lines, before those of this session, as soon as the file is open. */
    fun restore() = History.use({ it.lastChat(RESTORED) }) { rows ->
        ChatApp.restore(
            rows.mapNotNull { r ->
                val c = runCatching { Component.Serializer.fromJson(r.json) }.getOrNull() ?: return@mapNotNull null
                ChatApp.Msg(c, null, r.time, r.reply, r.session)
            },
        )
    }
}
