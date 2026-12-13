package dev.parley.chat

import dev.parley.Parley
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/** How much Parley keeps on disk, for the settings: read at most every few seconds, the folder walked. */
object Storage {
    class Usage(val chat: Long, val dms: Long, val total: Long)

    private const val EVERY_MS = 3_000L
    private var last = Usage(0, 0, 0)
    private var at = 0L

    fun usage(): Usage {
        val now = System.currentTimeMillis()
        if (now - at < EVERY_MS) return last
        at = now
        last = runCatching { measure(Parley.dataRoot) }.getOrDefault(last)
        return last
    }

    private fun measure(root: Path): Usage {
        var chat = 0L
        var dms = 0L
        var total = 0L
        Files.walk(root).use { files ->
            for (f in files) {
                if (!Files.isRegularFile(f)) continue
                val size = runCatching { Files.size(f) }.getOrDefault(0)
                val name = f.fileName.toString()
                total += size
                // only this account's: the rows say what the open chat has
                if (Parley.account == null || f.parent?.fileName?.toString() != Parley.account) continue
                if (name.startsWith("chat.json")) chat += size
                if (name.startsWith("dms.db")) dms += size
            }
        }
        return Usage(chat, dms, total)
    }

    /** 0 B, 12 KB, 3.4 MB. */
    fun size(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
    }
}
