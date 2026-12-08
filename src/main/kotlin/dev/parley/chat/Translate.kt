package dev.parley.chat

import com.google.gson.JsonParser
import dev.parley.Parley
import dev.parley.ParleyConfig
import net.minecraft.client.Minecraft
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

/**
 * A message translated into the game's language, on asking (right-click › Translate), by DeepL with the
 * user's own API key ([ParleyConfig.deeplKey]; a free one ends in ":fx" and goes to the free API). Only
 * the message's text is sent, and only then. Kept for the session, by text.
 */
object Translate {
    /** [text] the translation, [from] the language it was in; [error] instead if it failed; all null while asked. */
    class Result(val text: String?, val from: String?, val error: String?)

    private val PENDING = Result(null, null, null)
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()
    private val results = ConcurrentHashMap<String, Result>()

    /** Bumped when a translation comes back, so what shows them lays out again. */
    @Volatile
    var version = 0
        private set

    fun get(text: String): Result? = results[text]

    /** The game's language as DeepL names its targets: en_us → EN-US, pt_br → PT-BR, zh_tw → ZH-HANT, fr_fr → FR. */
    internal fun target(code: String): String {
        val (lang, region) = code.lowercase().split('_').let { it[0] to it.getOrNull(1) }
        return when (lang) {
            "en" -> if (region == "gb") "EN-GB" else "EN-US"
            "pt" -> if (region == "br") "PT-BR" else "PT-PT"
            "zh" -> if (region == "tw" || region == "hk") "ZH-HANT" else "ZH-HANS"
            else -> lang.uppercase()
        }
    }

    fun request(text: String) {
        val now = results[text]
        if (now != null && now.error == null) return
        val key = Parley.config.deeplKey.trim()
        if (key.isEmpty()) {
            done(text, Result(null, null, "add your DeepL API key in the config (Chat tabs › DeepL API key)"))
            return
        }
        results[text] = PENDING
        version++
        val host = if (key.endsWith(":fx")) "api-free.deepl.com" else "api.deepl.com"
        val form = "text=" + URLEncoder.encode(text, StandardCharsets.UTF_8) +
            "&target_lang=" + target(Minecraft.getInstance().options.languageCode)
        val req = HttpRequest.newBuilder(URI.create("https://$host/v2/translate"))
            .timeout(Duration.ofSeconds(10))
            .header("Authorization", "DeepL-Auth-Key $key")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form))
            .build()
        http.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete { res, err ->
            val result = try {
                when {
                    err != null -> Result(null, null, "no connection")
                    res.statusCode() == 403 -> Result(null, null, "DeepL refused the API key")
                    res.statusCode() == 456 -> Result(null, null, "this month's DeepL quota is used up")
                    res.statusCode() == 429 -> Result(null, null, "too many requests, try again in a bit")
                    res.statusCode() != 200 -> Result(null, null, "DeepL error ${res.statusCode()}")
                    else -> parse(res.body())
                }
            } catch (e: Exception) {
                Parley.LOG.debug("Translation failed: {}", e.toString())
                Result(null, null, "unreadable answer")
            }
            done(text, result)
        }
    }

    private fun done(text: String, result: Result) = Minecraft.getInstance().execute {
        results[text] = result
        version++
    }

    /** {"translations":[{"detected_source_language":"FR","text":"…"}]} */
    internal fun parse(body: String): Result {
        val t = JsonParser.parseString(body).asJsonObject.getAsJsonArray("translations")[0].asJsonObject
        return Result(t["text"].asString, t["detected_source_language"]?.asString?.lowercase(), null)
    }
}
