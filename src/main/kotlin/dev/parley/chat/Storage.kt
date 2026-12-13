package dev.parley.chat

import dev.parley.Parley
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/** How much Parley keeps on disk, for the settings: read at most every few seconds, off the game's thread for the counts. */
object Storage {
    /** This account's file's size and how many chat lines and DMs it holds; all of Parley's folder. */
    class Usage(val file: Long, val chat: Long, val dms: Long, val total: Long)

    private const val EVERY_MS = 3_000L
    private var last = Usage(0, 0, 0, 0)
    private var at = 0L

    fun usage(): Usage {
        val now = System.currentTimeMillis()
        if (now - at < EVERY_MS) return last
        at = now
        val (file, total) = runCatching { measure(Parley.dataRoot) }.getOrDefault(last.file to last.total)
        last = Usage(file, last.chat, last.dms, total)
        if (Parley.account != null) History.use({ it.counts() }) { (chat, dms) -> last = Usage(last.file, chat, dms, last.total) }
        return last
    }

    /** Asks again at the next look: after a deletion. */
    fun stale() {
        at = 0
    }

    private fun measure(root: Path): Pair<Long, Long> {
        var file = 0L
        var total = 0L
        Files.walk(root).use { files ->
            for (f in files) {
                if (!Files.isRegularFile(f)) continue
                val size = runCatching { Files.size(f) }.getOrDefault(0)
                total += size
                if (f.parent?.fileName?.toString() == Parley.account && f.fileName.toString().startsWith(History.FILE)) file += size
            }
        }
        return file to total
    }

    /** 0 B, 12 KB, 3.4 MB. */
    fun size(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
    }
}
