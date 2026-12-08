package dev.parley.chat

import com.google.gson.JsonArray
import com.google.gson.JsonObject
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
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * A message translated into the game's language. By a local model when one is set ([ParleyConfig.translateModel],
 * served by Ollama on this computer: nothing leaves it), which also says what language the message was in; else by
 * DeepL with the user's own API key ([ParleyConfig.deeplKey]), on asking only. Kept for the session, by text.
 *
 * The local model takes one message at a time: those asked for go first, those translated on their own
 * ([Speakers]) wait their turn and are dropped once too old to be read.
 */
object Translate {
    /** [text] the translation, [from] the language it was in; [error] instead if it failed; all null while asked. */
    class Result(val text: String?, val from: String?, val error: String?)

    private val PENDING = Result(null, null, null)
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build()
    private val results = ConcurrentHashMap<String, Result>()

    /** Bumped when a translation comes back, so what shows them lays out again. */
    @Volatile
    var version = 0
        private set

    fun get(text: String): Result? = results[text]

    /** Whether translations are by the local model, which can translate as messages come. */
    fun local(): Boolean = Parley.config.translateModel.isNotBlank()

    /** The game's language: its code ("fr") and its name in English ("French"), for the model. */
    fun targetCode(): String = Minecraft.getInstance().options.languageCode.substringBefore('_').lowercase()

    private fun targetName(): String = Locale.forLanguageTag(targetCode()).getDisplayLanguage(Locale.ENGLISH).ifBlank { "English" }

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

    /**
     * Translates [text]. [auto]: not asked for, so it waits behind what is, and is given up when the model can't be
     * reached. [speaker]: who wrote it, told the language it was in.
     */
    fun request(text: String, auto: Boolean = false, speaker: String? = null) {
        val now = results[text]
        if (now != null && now.error == null) return
        if (local()) {
            if (auto && System.currentTimeMillis() < downUntil) return
            results[text] = PENDING
            if (!auto) version++
            queue(Job(text, auto, speaker, System.currentTimeMillis()))
        } else if (!auto) {
            deepl(text)
        }
    }

    // ---- the local model, one message at a time

    private class Job(val text: String, val auto: Boolean, val speaker: String?, val at: Long)

    private val waiting = ArrayDeque<Job>()
    private var busy = false

    /** Until when translating on its own is off: the model couldn't be reached. */
    @Volatile
    private var downUntil = 0L

    private const val DOWN_MS = 60_000L
    private const val STALE_MS = 15_000L
    private const val MAX_WAITING = 30

    private fun queue(job: Job) = synchronized(waiting) {
        if (job.auto) waiting.addLast(job) else waiting.addFirst(job)
        while (waiting.size > MAX_WAITING) waiting.removeLast().let { results.remove(it.text, PENDING) }
        if (!busy) next()
    }

    /** Starts the next job still worth doing; called holding [waiting]. */
    private fun next() {
        val now = System.currentTimeMillis()
        while (true) {
            val job = waiting.removeFirstOrNull() ?: run {
                busy = false
                return
            }
            if (job.auto && now - job.at > STALE_MS) {
                results.remove(job.text, PENDING)
                continue
            }
            busy = true
            ollama(job)
            return
        }
    }

    private fun ollama(job: Job) {
        val c = Parley.config
        val body = JsonObject().apply {
            addProperty("model", c.translateModel.trim())
            addProperty("stream", false)
            addProperty("format", "json")
            addProperty("keep_alive", "30m")
            add(
                "options",
                JsonObject().apply {
                    addProperty("temperature", 0)
                    // no layer on the GPU: Ollama loads it again on the processor
                    if (Parley.config.translateCpu) addProperty("num_gpu", 0)
                },
            )
            add("messages", Prompt.messages(targetName(), targetCode(), glossary(), job.text))
        }
        val req = HttpRequest.newBuilder(URI.create(c.translateUrl.trimEnd('/') + "/api/chat"))
            .timeout(Duration.ofSeconds(if (job.auto) 10 else 30))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build()
        http.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete { res, err ->
            val result = try {
                when {
                    err != null -> {
                        downUntil = System.currentTimeMillis() + DOWN_MS
                        Result(null, null, "the local model isn't running (ollama serve, at ${c.translateUrl})")
                    }
                    res.statusCode() == 404 -> Result(null, null, "no model ${c.translateModel} (ollama pull ${c.translateModel})")
                    res.statusCode() != 200 -> Result(null, null, "the local model answered ${res.statusCode()}")
                    else -> Prompt.parse(job.text, JsonParser.parseString(res.body()).asJsonObject["message"].asJsonObject["content"].asString)
                }
            } catch (e: Exception) {
                Parley.LOG.debug("Translation failed: {}", e.toString())
                Result(null, null, "unreadable answer")
            }
            if (job.speaker != null && result.from != null) Minecraft.getInstance().execute { Speakers.heard(job.speaker, result.from) }
            // given up quietly when not asked for
            if (job.auto && result.error != null) results.remove(job.text, PENDING) else done(job.text, result)
            synchronized(waiting) { next() }
        }
    }

    /** The server's words and the user's, kept as they are: "is = island", "tp". */
    private fun glossary(): List<String> = (Parley.profile().glossary() + Parley.config.glossary).filter { it.isNotBlank() }

    // ---- DeepL, on asking

    private fun deepl(text: String) {
        val key = Parley.config.deeplKey.trim()
        if (key.isEmpty()) {
            done(text, Result(null, null, "set a local model or your DeepL API key in the settings (Translation)"))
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

    /** What the local model is told and shown, and how its answer is read. The dataset script (dev/translate) uses the same. */
    object Prompt {
        fun system(target: String, code: String, glossary: List<String>): String = buildString {
            append("You translate Minecraft server chat messages into $target. ")
            append("Answer with JSON only: {\"lang\": the ISO 639-1 code of the message's language, \"text\": the translation}. ")
            append("If the message is already in $target, or is only names, numbers, commands or slang that reads the same, ")
            append("give lang \"$code\" and the message unchanged. ")
            append("Keep player names, /commands, numbers and prices ($40k, 1.5m) exactly as they are. ")
            append("Keep the tone: short, casual, lowercase if it was. Never add explanations.")
            if (glossary.isNotEmpty()) {
                append("\nGame words, kept as they are (meaning after =):\n")
                glossary.forEach { append("- ").append(it.trim()).append('\n') }
            }
        }

        /** A few examples, as earlier turns: what a short model needs more than rules. */
        private val EXAMPLES = listOf(
            "dus kelp onderop zorgt voor dat alles full block word" to """{"lang":"nl","text":"so kelp at the bottom makes everything a full block"}""",
            "quelqu'un vend des spawners ? je paye bien" to """{"lang":"fr","text":"anyone selling spawners? i pay well"}""",
            "alguien me hace tp a su is? /visit pls" to """{"lang":"es","text":"can someone tp me to their is? /visit pls"}""",
            "gg ty for the tp" to """{"lang":"en","text":"gg ty for the tp"}""",
        )

        fun messages(target: String, code: String, glossary: List<String>, text: String): JsonArray = JsonArray().apply {
            add(message("system", system(target, code, glossary)))
            // the examples answer into English: shown only when that is the target
            if (code == "en") {
                for ((q, a) in EXAMPLES) {
                    add(message("user", q))
                    add(message("assistant", a))
                }
            }
            add(message("user", text))
        }

        private fun message(role: String, content: String) = JsonObject().apply {
            addProperty("role", role)
            addProperty("content", content)
        }

        /** {"lang":"fr","text":"…"}: the same text back means it needed none. */
        fun parse(original: String, content: String): Result {
            val o = JsonParser.parseString(content).asJsonObject
            val lang = o["lang"]?.takeIf { it.isJsonPrimitive }?.asString?.lowercase()?.take(5)
            val text = o["text"]?.takeIf { it.isJsonPrimitive }?.asString?.trim()
            if (text.isNullOrEmpty()) return Result(null, lang, "empty answer")
            return Result(text, lang, null)
        }
    }
}
