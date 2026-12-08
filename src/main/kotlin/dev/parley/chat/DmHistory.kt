package dev.parley.chat

import dev.parley.Parley
import net.minecraft.client.Minecraft
import java.util.concurrent.Executors

/**
 * Keeps the DM tabs across sessions: each account's in parley/<uuid>/dms.db. The file is used on a thread of
 * its own, in the order things are asked, so that the game never waits on it; answers come back on the game's.
 */
object DmHistory {
    private val IO = Executors.newSingleThreadExecutor { r -> Thread(r, "parley-dms").apply { isDaemon = true } }

    /** Only touched on the IO thread. */
    private var store: DmStore? = null

    /** The account whose file is open. */
    private var account: String? = null

    /** Opens the account's file when it logs in, and brings back the tabs it had open. */
    fun tick() {
        val uuid = Parley.account
        if (uuid == null || uuid == account) return
        account = uuid
        DmTabs.reset()
        val file = Parley.accountDir().resolve("dms.db")
        IO.execute {
            try {
                store?.close()
                store = null
                store = DmStore(file)
            } catch (e: Exception) {
                Parley.LOG.error("DM history off: could not open {}", file, e)
            }
        }
        use(DmStore::openTabs, DmTabs::restore)
    }

    internal fun run(job: (DmStore) -> Unit) {
        IO.execute {
            val s = store ?: return@execute
            try {
                job(s)
            } catch (e: Exception) {
                Parley.LOG.warn("DM history: {}", e.toString())
            }
        }
    }

    /** Reads from the file, then hands the result over on the game's thread. */
    internal fun <T> use(query: (DmStore) -> T, then: (T) -> Unit) {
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

    internal fun history(name: String, limit: Int, then: (List<DmStore.Row>) -> Unit) = use({ it.last(name, limit) }, then)
}
