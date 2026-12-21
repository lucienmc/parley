package dev.parley.chat

import dev.parley.Parley
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.Charset
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * What a link's page says it is: its title and description, read from the page itself while the mouse is on the link.
 * Off unless the settings say so, as the site then sees this computer's address. Kept for the session.
 */
object LinkPreviews {
    /** A page's [title] and [description], either null if it has none; [done] once read, or failed. */
    class Preview(val title: String?, val description: String?, val done: Boolean = true)

    private val PENDING = Preview(null, null, done = false)
    private val NONE = Preview(null, null)

    /** As much of a page as is read: its head is at its start. */
    private const val MAX_BYTES = 512 * 1024
    private const val MAX_REDIRECTS = 4
    private const val MAX_KEPT = 200
    private val TIMEOUT = Duration.ofSeconds(5)

    private val pages = ConcurrentHashMap<String, Preview>()
    private val threads = Executors.newFixedThreadPool(2) { r -> Thread(r, "Parley link preview").also { it.isDaemon = true } }
    private val http by lazy { HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build() }

    /** [url]'s preview, asked for the first time; null with previews off. */
    fun get(url: String): Preview? {
        if (!Parley.config.linkPreviews) return null
        pages[url]?.let { return it }
        if (pages.size >= MAX_KEPT) pages.clear()
        pages[url] = PENDING
        threads.execute { pages[url] = runCatching { fetch(url) }.getOrNull() ?: NONE }
        return PENDING
    }

    private fun fetch(url: String): Preview? {
        var at = URI(url)
        repeat(MAX_REDIRECTS) {
            if (Links.host(at.toString()) == null || !public(at.host)) return null
            val request = HttpRequest.newBuilder(at).timeout(TIMEOUT)
                .header("User-Agent", "Mozilla/5.0 (compatible; link preview)").header("Accept", "text/html").build()
            val response = http.send(request, HttpResponse.BodyHandlers.ofInputStream())
            response.body().use { body ->
                if (response.statusCode() in 300..399) {
                    at = at.resolve(response.headers().firstValue("Location").orElse(null) ?: return null)
                    return@repeat
                }
                val type = response.headers().firstValue("Content-Type").orElse("")
                if (response.statusCode() != 200 || !type.contains("html", ignoreCase = true)) return null
                // the request's own timeout ends with the headers: a page that never ends is cut here
                CompletableFuture.delayedExecutor(TIMEOUT.seconds, TimeUnit.SECONDS).execute { runCatching { body.close() } }
                val charset = Regex("""(?i)charset="?([\w-]+)""").find(type)?.let { runCatching { Charset.forName(it.groupValues[1]) }.getOrNull() }
                return parse(String(body.readNBytes(MAX_BYTES), charset ?: Charsets.UTF_8))
            }
        }
        return null
    }

    /** Whether [host] is out on the internet: a link in the chat has no business with this computer or its network. */
    internal fun public(host: String): Boolean = InetAddress.getAllByName(host).all { a ->
        val b = a.address
        !a.isLoopbackAddress && !a.isAnyLocalAddress && !a.isLinkLocalAddress && !a.isSiteLocalAddress && !a.isMulticastAddress &&
            // IPv6's private addresses (fc00::/7), and those shared by a provider's customers (100.64.0.0/10)
            !(b.size == 16 && (b[0].toInt() and 0xFE) == 0xFC) &&
            !(b.size == 4 && b[0].toInt() == 100 && (b[1].toInt() and 0xC0) == 64)
    }

    private val META = Regex("""(?is)<meta\s[^>]*>""")
    private val ATTRIBUTE = Regex("""(?s)([\w:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
    private val TITLE = Regex("""(?is)<title[^>]*>(.*?)</title>""")

    /** The title and description in a page's HTML: those it gives to share it by, else its own. */
    internal fun parse(html: String): Preview {
        val meta = HashMap<String, String>()
        for (tag in META.findAll(html)) {
            val attributes = ATTRIBUTE.findAll(tag.value).associate { it.groupValues[1].lowercase() to it.groupValues[2].ifEmpty { it.groupValues[3] } }
            val key = (attributes["property"] ?: attributes["name"] ?: continue).lowercase()
            meta.putIfAbsent(key, attributes["content"] ?: continue)
        }
        fun first(vararg keys: String) = keys.firstNotNullOfOrNull { k -> meta[k]?.let(::clean)?.ifEmpty { null } }
        return Preview(
            first("og:title", "twitter:title") ?: TITLE.find(html)?.let { clean(it.groupValues[1]) }?.ifEmpty { null },
            first("og:description", "twitter:description", "description"),
        )
    }

    private val ENTITY = Regex("""&(#x[0-9a-fA-F]{1,6}|#\d{1,7}|amp|lt|gt|quot|apos|nbsp);""")

    /** Plain text on one line: entities read, no § codes. */
    private fun clean(text: String): String = ENTITY.replace(text) { m ->
        val e = m.groupValues[1]
        when (e) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            "nbsp" -> " "
            else -> {
                val code = if (e[1] == 'x') e.substring(2).toInt(16) else e.substring(1).toInt()
                if (Character.isValidCodePoint(code)) String(Character.toChars(code)) else ""
            }
        }
    }.replace("§", "").replace(Regex("""[\s\p{Cntrl}]+"""), " ").trim().take(400)
}
