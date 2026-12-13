package dev.parley.skyblock

import com.google.gson.JsonParser
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import org.slf4j.LoggerFactory
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Which of a network's servers we are on, from the player lists it publishes: one JSON document per server at [url]
 * ("{server}" in it for the name), our UUID in its [players] array, [updated] its time in seconds. Nothing in here
 * is one network's: what it is told is, so it can come from a config file.
 */
class PlayerLists(
    val url: String,
    val servers: List<String>,
    val players: String = "players",
    val updated: String? = "updateTs",
) {
    /** The server we were found on; null for none, or while unknown (just after a switch). */
    @Volatile
    var current: String? = null
        private set

    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()

    @Volatile
    private var switchedAt = 0L
    private var lastLevel: ClientLevel? = null
    private var nextRound = 0L

    /** Looks again now and then while [here]: often just after a server switch, as a list may not have us yet. */
    fun tick(mc: Minecraft, here: Boolean) {
        val now = System.currentTimeMillis()
        // a switch on the network gives us a new level: we no longer know where we are
        if (mc.level !== lastLevel) {
            lastLevel = mc.level
            current = null
            switchedAt = now
            nextRound = minOf(nextRound, now + SEARCH_MS)
        }
        val own = mc.player?.uuid?.toString()
        if (!here || own == null || now < nextRound) return
        nextRound = now + if (current == null && now - switchedAt < 120_000) SEARCH_MS else REFRESH_MS
        for (server in servers) look(server, own)
    }

    private fun look(server: String, own: String) {
        val since = switchedAt
        val req = HttpRequest.newBuilder(URI.create(url.replace("{server}", server)))
            .timeout(Duration.ofSeconds(10))
            .header("Accept", "application/json")
            .build()
        http.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete { res, err ->
            try {
                if (err != null || res.statusCode() != 200 || since != switchedAt) return@whenComplete
                val list = read(res.body())
                // only a list published after the switch can tell where we are now
                if (list.updatedAt != null && list.updatedAt < since - 2_000) return@whenComplete
                if (own in list.uuids) {
                    current = server
                } else if (current == server) {
                    current = null
                }
            } catch (e: Exception) {
                LOG.debug("Could not read {}'s players: {}", server, e.toString())
            }
        }
    }

    class Published(val uuids: Set<String>, val updatedAt: Long?)

    /** A server's document: its players' UUIDs, and when it was published (ms), if it says. */
    fun read(body: String): Published {
        val o = JsonParser.parseString(body).asJsonObject
        val uuids = if (o.has(players)) o.getAsJsonArray(players).map { it.asString }.toSet() else emptySet()
        val at = updated?.takeIf { o.has(it) }?.let { o[it].asLong * 1000 }
        return Published(uuids, at)
    }

    private companion object {
        val LOG = LoggerFactory.getLogger("parley-skyblock")
        const val REFRESH_MS = 15_000L
        const val SEARCH_MS = 4_000L
    }
}
