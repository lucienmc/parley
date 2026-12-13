package dev.parley.chat

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dev.parley.Parley
import dev.parley.ui.ChatApp
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.network.chat.Component
import java.nio.file.Files
import java.util.concurrent.Executors

/**
 * The chat app's lines, kept between sessions per account (chat.json in the account's folder): the latest
 * [KEPT], with when each came, put back when the account is next on a server.
 */
object ChatHistory {
    private const val KEPT = 1_000
    private const val FILE = "chat.json"
    private const val SAVE_MS = 15_000L

    private class Saved(val json: String = "", val at: Long = 0, val reply: Boolean = false, val session: Long = 0)

    private val GSON = Gson()
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "parley-chat-history").apply { isDaemon = true } }
    private var loadedFor: String? = null
    private var dirty = false
    private var savedAt = 0L

    fun register() {
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
            save()
            Speakers.save()
        }
    }

    /** A line was added: saved at the next turn. */
    fun changed() {
        dirty = true
    }

    /** The account's lines, oldest first, once per account: null if already given, or none known yet. */
    fun load(): List<ChatApp.Msg>? {
        val account = Parley.account ?: return null
        if (account == loadedFor) return null
        loadedFor = account
        return try {
            val file = Parley.accountDir().resolve(FILE)
            if (!Files.exists(file)) return emptyList()
            val saved: List<Saved> = GSON.fromJson(Files.readString(file), object : TypeToken<List<Saved>>() {}.type) ?: return emptyList()
            saved.mapNotNull { s ->
                val c = runCatching { Component.Serializer.fromJson(s.json) }.getOrNull() ?: return@mapNotNull null
                ChatApp.Msg(c, null, s.at, s.reply, s.session)
            }
        } catch (e: Exception) {
            Parley.LOG.warn("Could not read the chat history: {}", e.toString())
            emptyList()
        }
    }

    fun tick(now: Long) {
        if (dirty && now - savedAt > SAVE_MS) save()
    }

    /** Writes the latest lines, off the game's thread. */
    fun save() {
        if (!dirty || loadedFor == null || loadedFor != Parley.account) return
        dirty = false
        savedAt = System.currentTimeMillis()
        val lines = ChatApp.kept().takeLast(KEPT).map { Saved(Component.Serializer.toJson(it.component), it.at, it.reply, it.session) }
        val file = Parley.accountDir().resolve(FILE)
        val json = GSON.toJson(lines)
        writer.execute {
            try {
                Files.createDirectories(file.parent)
                val tmp = file.resolveSibling("$FILE.tmp")
                Files.writeString(tmp, json)
                Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            } catch (e: Exception) {
                Parley.LOG.warn("Could not save the chat history: {}", e.toString())
            }
        }
    }

    /** The game closing: written now, before it does. */
    fun saveNow() {
        save()
        writer.shutdown()
        writer.awaitTermination(3, java.util.concurrent.TimeUnit.SECONDS)
    }
}
