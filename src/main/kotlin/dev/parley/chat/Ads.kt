package dev.parley.chat

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dev.parley.Parley
import dev.parley.ParleyConfig
import net.minecraft.client.Minecraft
import java.nio.file.Files
import java.nio.file.Path

/**
 * Ads: player chat said again and again, or marked so by hand. A message is cut down to its letters, so "SELLING 64 iron /is warp bob!!"
 * and "selling 32 iron - /is warp bob" are the same; said twice by one player, or three times by anyone, within
 * the hour, it is an ad from then on. Ads go to their own channel, or are hidden (see [Config.ads]), and stay
 * known for a week after they were last seen, in parley/ads.json. A message marked as not an ad is never
 * taken for one again: kept in the same file, its time negative.
 */
object Ads {
    private const val WINDOW_MS = 60 * 60_000L
    private const val KEEP_MS = 7 * 24 * 60 * 60_000L
    private const val BY_ONE = 2
    private const val BY_ANY = 3

    /** Letters in a message, below which it is chatter ("gg", "ty") however often it is said. */
    private const val MIN_LETTERS = 15

    fun channel(): Boolean = Parley.config.ads == ParleyConfig.AdsMode.CHANNEL

    fun hide(): Boolean = Parley.config.ads == ParleyConfig.AdsMode.HIDE

    private fun on(): Boolean = Parley.config.ads != ParleyConfig.AdsMode.OFF

    /** The words of a message, lowercase, without numbers or signs; null if too short to tell. */
    internal fun fingerprint(message: String): String? {
        val words = message.lowercase().replace(NOT_LETTERS, " ").trim().replace(SPACES, " ")
        return words.takeIf { it.count { c -> c != ' ' } >= MIN_LETTERS }
    }

    private val NOT_LETTERS = Regex("""[^\p{L} ]+""")
    private val SPACES = Regex("""\s+""")

    /** Who said each fingerprint lately, and when. */
    private val recent = HashMap<String, ArrayDeque<Pair<String, Long>>>()

    /** Ads known, to when they were last seen; negative for a message marked as no ad, when it was. */
    private var known: HashMap<String, Long>? = null

    private val me get() = Minecraft.getInstance().user.name

    /** The line's ad fingerprint, if it is player chat that could be one: not a DM, not your own. */
    private fun key(text: String): String? {
        val line = ChatLine.parse(text) ?: return null
        if (!ServerSenders.isPlayer(line) || line.username.equals(me, ignoreCase = true)) return null
        return fingerprint(line.message ?: return null)
    }

    /** Every new chat line, before it is shown. True if it is (now) an ad. */
    fun observe(text: String): Boolean {
        if (!on()) return false
        val key = key(text) ?: return false
        val sender = ChatLine.parse(text)?.username ?: return false
        return learn(key, sender, System.currentTimeMillis())
    }

    internal fun learn(key: String, sender: String, now: Long): Boolean {
        val known = known()
        val was = known[key]
        if (was != null) {
            if (was < 0) return false
            known[key] = now
            return true
        }
        val seen = recent.getOrPut(key) { ArrayDeque() }
        seen.addLast(sender.lowercase() to now)
        while (seen.isNotEmpty() && now - seen.first().second > WINDOW_MS) seen.removeFirst()
        val byOne = seen.groupingBy { it.first }.eachCount().values.max()
        if (byOne < BY_ONE && seen.size < BY_ANY) {
            if (recent.size > 2_000) recent.entries.removeIf { now - it.value.last().second > WINDOW_MS }
            return false
        }
        recent -= key
        known[key] = now
        save()
        return true
    }

    /** Whether the line is a known ad. */
    fun isAd(text: String): Boolean {
        if (!on()) return false
        val key = key(text) ?: return false
        return (known()[key] ?: 0) > 0
    }

    /** Whether the line is player chat that can be told an ad or not. */
    fun markable(text: String): Boolean = on() && key(text) != null

    /** An ad from now on, said again or not. */
    fun mark(text: String) {
        val key = key(text) ?: return
        known()[key] = System.currentTimeMillis()
        recent -= key
        save()
    }

    /** Never an ad, however often it is said. */
    fun unmark(text: String) {
        val key = key(text) ?: return
        known()[key] = -System.currentTimeMillis()
        recent -= key
        save()
    }

    // ---- kept across sessions

    internal var file: Path? = null

    private fun known(): HashMap<String, Long> {
        known?.let { return it }
        val loaded = HashMap<String, Long>()
        val path = path()
        if (path != null && Files.exists(path)) {
            try {
                val type = object : TypeToken<HashMap<String, Long>>() {}.type
                val read: HashMap<String, Long>? = Gson().fromJson(Files.readString(path), type)
                val now = System.currentTimeMillis()
                read?.forEach { (k, at) -> if (now - Math.abs(at) < KEEP_MS) loaded[k] = at }
            } catch (e: Exception) {
                Parley.LOG.warn("Could not read {}: {}", path, e.toString())
            }
        }
        known = loaded
        return loaded
    }

    private fun path(): Path? = file ?: runCatching { Parley.dataRoot.resolve("ads.json") }.getOrNull()

    private fun save() {
        val path = path() ?: return
        try {
            Files.createDirectories(path.parent)
            Files.writeString(path, Gson().toJson(known()))
        } catch (e: Exception) {
            Parley.LOG.warn("Could not save {}: {}", path, e.toString())
        }
    }

    /** How many ads are known. */
    fun count(): Int = known().values.count { it > 0 }

    /** Forgets every ad, after a wrong guess. */
    fun forget() {
        known().clear()
        recent.clear()
        save()
    }

    /** For tests: nothing known, nothing saved. */
    internal fun reset(file: Path?) {
        this.file = file
        known = null
        recent.clear()
    }
}
