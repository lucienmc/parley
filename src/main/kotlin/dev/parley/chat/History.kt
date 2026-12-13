package dev.parley.chat

import dev.parley.Parley
import net.minecraft.client.Minecraft
import java.util.concurrent.Executors

/**
 * Keeps the chat and the DM tabs across sessions: each account's in parley/<uuid>/history.db (see [HistoryStore]).
 * The file is used on a thread of its own, in the order things are asked, so that the game never waits on it;
 * answers come back on the game's. Takes over what was kept before: dms.db (renamed), chat.json (read in).
 */
object History {
    private val IO = Executors.newSingleThreadExecutor { r -> Thread(r, "parley-dms").apply { isDaemon = true } }

    /** Only touched on the IO thread. */
    private var store: HistoryStore? = null

    /** The account whose file is open. */
    private var account: String? = null

    const val FILE = "history.db"

    /** Opens the account's file when it logs in, and brings back the chat and the tabs it had open. */
    fun tick() {
        val uuid = Parley.account
        if (uuid == null || uuid == account) return
        account = uuid
        DmTabs.reset()
        val dir = Parley.accountDir()
        val file = dir.resolve(FILE)
        val keepDays = Parley.config.chatKeepDays
        IO.execute {
            try {
                store?.close()
                store = null
                takeOver(dir)
                store = HistoryStore(file).also { s ->
                    ChatHistory.importOld(dir, s)
                    if (keepDays > 0) s.forget(System.currentTimeMillis() - keepDays * 86_400_000L, dms = false)
                }
            } catch (e: Exception) {
                Parley.LOG.error("History off: could not open {}", file, e)
            }
        }
        use(HistoryStore::openTabs, DmTabs::restore)
        ChatHistory.restore()
    }

    /** dms.db, as the file was named when it only kept DMs: history.db now. */
    private fun takeOver(dir: java.nio.file.Path) {
        val old = dir.resolve("dms.db")
        if (!java.nio.file.Files.exists(old) || java.nio.file.Files.exists(dir.resolve(FILE))) return
        for (end in listOf("", "-wal", "-shm")) {
            val f = dir.resolve("dms.db$end")
            if (java.nio.file.Files.exists(f)) java.nio.file.Files.move(f, dir.resolve(FILE + end))
        }
    }

    /** The game closing: what was asked written before it does. */
    fun close() {
        IO.execute { runCatching { store?.close() } }
        IO.shutdown()
        IO.awaitTermination(3, java.util.concurrent.TimeUnit.SECONDS)
    }

    internal fun run(job: (HistoryStore) -> Unit) {
        // the game closing: the file is shut already
        if (IO.isShutdown) return
        IO.execute {
            val s = store ?: return@execute
            try {
                job(s)
            } catch (e: Exception) {
                Parley.LOG.warn("History: {}", e.toString())
            }
        }
    }

    /** Reads from the file, then hands the result over on the game's thread. */
    internal fun <T> use(query: (HistoryStore) -> T, then: (T) -> Unit) {
        run { s ->
            val result = query(s)
            Minecraft.getInstance().execute { then(result) }
        }
    }

    internal fun save(partner: String, json: String) {
        val now = System.currentTimeMillis()
        run { it.add(partner, now, json) }
    }

    internal fun setOpen(name: String, open: Boolean) {
        val now = System.currentTimeMillis()
        run { it.setOpen(name, open, now) }
    }

    internal fun history(name: String, limit: Int, then: (List<HistoryStore.Row>) -> Unit) = use({ it.last(name, limit) }, then)
}
