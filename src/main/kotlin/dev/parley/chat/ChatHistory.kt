package dev.parley.chat

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dev.parley.Parley
import dev.parley.ui.ChatApp
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.network.chat.Component
import java.nio.file.Files
import java.nio.file.Path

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

    private class Saved(val json: String = "", val at: Long = 0, val reply: Boolean = false, val session: Long = 0)

    /** chat.json, where the latest lines were kept before: read into the file once, then gone. On the file's thread. */
    internal fun importOld(dir: Path, store: HistoryStore) {
        val file = dir.resolve("chat.json")
        if (!Files.exists(file)) return
        try {
            val saved: List<Saved> = Gson().fromJson(Files.readString(file), object : TypeToken<List<Saved>>() {}.type) ?: emptyList()
            store.addChat(saved.map { HistoryStore.ChatRow(it.at, it.session, it.reply, it.json) })
            Files.delete(file)
            Parley.LOG.info("Chat history: {} lines from chat.json taken in", saved.size)
        } catch (e: Exception) {
            Parley.LOG.warn("Could not take in chat.json: {}", e.toString())
        }
    }
}
