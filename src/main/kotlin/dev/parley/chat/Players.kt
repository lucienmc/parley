package dev.parley.chat

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dev.parley.Parley
import dev.parley.ui.NameColors
import net.minecraft.client.Minecraft
import java.nio.file.Files
import java.nio.file.Path

/**
 * The players met on a server: the color the player list (Tab) gave each, and when they were last in it.
 * So a player who left keeps their color, and can be listed offline and still be completed. Kept in
 * parley/players.json.
 */
object Players {
    class Known(var color: Int? = null, var seen: Long = 0, var colors: IntArray? = null)

    /** As long as a player who left is listed offline. */
    private const val OFFLINE_MS = 3 * 24 * 60 * 60_000L

    /** At most this many offline players listed, the latest seen first. */
    private const val OFFLINE_MAX = 150
    private const val SAVE_MS = 60_000L

    private var known: HashMap<String, Known>? = null
    private var dirty = false
    private var savedAt = 0L
    private var lastScan = 0L

    /** Once a second: who is in the player list, in what color. */
    fun tick(mc: Minecraft) {
        val now = System.currentTimeMillis()
        if (now - lastScan < 1_000 || !Parley.active()) return
        lastScan = now
        val players = mc.connection?.listedOnlinePlayers ?: return
        val known = known()
        for (info in players) {
            val name = info.profile.name
            spelled[name.lowercase()] = name
            val k = known.getOrPut(name.lowercase()) { Known() }
            // a gradient's letters too, so it stays one while they are offline
            val colors = NameColors.inList(name)
            if (colors != null) {
                k.color = colors[0]
                k.colors = if (NameColors.isGradient(colors)) colors else null
            }
            k.seen = now
        }
        dirty = true
        if (now - savedAt > SAVE_MS) save()
    }

    /** The color the player list last gave them, null if never seen or given none. */
    fun color(name: String): Int? = known()[name.lowercase()]?.color

    /** Each letter's color the player list last gave them: a gradient's, or the one color for all. */
    fun colors(name: String): IntArray? {
        val k = known()[name.lowercase()] ?: return null
        k.colors?.let { if (it.size == name.length) return it }
        return k.color?.let { c -> IntArray(name.length) { c } }
    }

    /** Whether they are in the player list now, or were once (kept between sessions). */
    fun everSeen(name: String): Boolean = isOnline(name) || known().containsKey(name.lowercase())

    fun isOnline(name: String): Boolean =
        Minecraft.getInstance().connection?.onlinePlayers?.any { it.profile.name.equals(name, ignoreCase = true) } == true

    /** Who to list offline: favorites, players with a tab open, and whoever left lately; not who is online. */
    fun offline(): List<String> {
        val mc = Minecraft.getInstance()
        val online = mc.connection?.onlinePlayers?.map { it.profile.name.lowercase() }?.toHashSet() ?: hashSetOf()
        online += mc.user.name.lowercase()
        val names = LinkedHashMap<String, String>()
        for (n in Parley.config.favorites) names.putIfAbsent(n.lowercase(), n)
        for (t in DmTabs.tabs()) names.putIfAbsent(t.name.lowercase(), t.name)
        val now = System.currentTimeMillis()
        known().entries.filter { now - it.value.seen < OFFLINE_MS }.sortedByDescending { it.value.seen }.take(OFFLINE_MAX)
            .forEach { names.putIfAbsent(it.key, display(it.key)) }
        return names.filterKeys { it !in online }.values.toList()
    }

    /** The name as it was spelled, kept apart from the lowercased key. */
    private val spelled = HashMap<String, String>()

    private fun display(key: String): String = spelled[key] ?: key

    /** What chat completes: the player list's names, then those listed offline. */
    @JvmStatic
    fun withOffline(names: Collection<String>): Collection<String> {
        if (!Parley.active()) return names
        val out = ArrayList(names)
        val have = names.map { it.lowercase() }.toHashSet()
        for (n in offline()) if (have.add(n.lowercase())) out += n
        return out
    }

    /** A completion's color: an offline player's name dimmed, kept apart from those online. */
    @JvmStatic
    fun suggestionColor(text: String, color: Int): Int {
        if (!Parley.active() || isOnline(text) || text.lowercase() !in known() && Parley.config.favorites.none { it.equals(text, true) }) {
            return color
        }
        return if (color == SELECTED) 0xFF8C8C2A.toInt() else 0xFF5A5A5A.toInt()
    }

    /** The suggestion list's color for the one selected. */
    private const val SELECTED = -256

    private fun known(): HashMap<String, Known> {
        known?.let { return it }
        val loaded = HashMap<String, Known>()
        val path = path()
        if (path != null && Files.exists(path)) {
            try {
                val type = object : TypeToken<HashMap<String, Known>>() {}.type
                val read: HashMap<String, Known>? = Gson().fromJson(Files.readString(path), type)
                read?.forEach { (name, k) ->
                    loaded[name.lowercase()] = k
                    spelled[name.lowercase()] = name
                }
            } catch (e: Exception) {
                Parley.LOG.warn("Could not read {}: {}", path, e.toString())
            }
        }
        known = loaded
        return loaded
    }

    private fun path(): Path? = runCatching { Parley.dataRoot.resolve("players.json") }.getOrNull()

    fun save() {
        if (!dirty) return
        val path = path() ?: return
        dirty = false
        savedAt = System.currentTimeMillis()
        // spelled as seen last, so completion offers the right case
        Minecraft.getInstance().connection?.onlinePlayers?.forEach { spelled[it.profile.name.lowercase()] = it.profile.name }
        val out = known().mapKeys { display(it.key) }
        try {
            Files.createDirectories(path.parent)
            Files.writeString(path, Gson().toJson(out))
        } catch (e: Exception) {
            Parley.LOG.warn("Could not save {}: {}", path, e.toString())
        }
    }
}
