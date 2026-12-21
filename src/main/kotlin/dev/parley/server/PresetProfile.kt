package dev.parley.server

import dev.parley.Parley
import dev.parley.api.ServerProfile
import dev.parley.chat.ChatLine
import dev.parley.chat.Players
import java.nio.file.Path

/**
 * A [ServerProfile] read from a file: what [preset] says, and nothing more. [name] is its file's, [file] where it
 * was read, [from] the mod that ships it, or null for the player's own.
 */
class PresetProfile(val preset: ServerPreset, val name: String = preset.name, val file: Path? = null, val from: String? = null) : ServerProfile {
    private val sent = compile(preset.chat.sent)
    private val dm = compile(preset.chat.dm)
    private val line = compile(preset.chat.line)
    private val fromStrangers = compile(preset.serverLines.fromStrangers)
    private val switchAnswer = compile(preset.commands.switchAnswer)
    private val switchRefused = compile(preset.commands.switchRefused)

    /** Which of its network's servers we are on, if it says how to tell. */
    val lists: PlayerLists? = preset.servers?.takeIf { it.url.isNotBlank() && it.names.isNotEmpty() }
        ?.let { PlayerLists(it.url, it.names, it.players, it.updated) }

    private val addresses = preset.addresses.map { it.lowercase() }.filter { it.isNotBlank() }

    override fun matches(address: String): Boolean = addresses.any { it in address }

    override fun parse(text: String): ChatLine? {
        sent?.matchEntire(text)?.let { return line(ChatLine.Type.SENT, it, false) }
        dm?.matchEntire(text)?.let { return line(ChatLine.Type.CHAT, it, true) }
        line?.matchEntire(text)?.let { return line(ChatLine.Type.CHAT, it, false) }
        return null
    }

    private fun line(type: ChatLine.Type, m: MatchResult, dm: Boolean): ChatLine? {
        val name = group(m, "name") ?: return null
        val rank = group(m, "rank")?.trim()?.ifEmpty { null }
        return ChatLine(type, name, rank, group(m, "message"), dm)
    }

    override fun dmPrefix(name: String, reply: Boolean): String =
        preset.commands.reply?.takeIf { reply } ?: preset.commands.dm.replace("{name}", name)

    override fun dmMessage(text: String): String = if (preset.commands.doubleQuotes) doubleQuotes(text) else text

    override fun subServer(): String? = lists?.current

    override fun isServerLine(line: ChatLine): Boolean {
        val pattern = fromStrangers ?: return false
        val message = line.message ?: return false
        val name = line.username ?: return false
        return pattern.containsMatchIn(message) && !Players.everSeen(name)
    }

    override fun ignoreCommand(name: String): String? = preset.commands.ignore?.replace("{name}", name)

    override fun glossary(): List<String> = preset.glossary

    override val maxCommand: Int get() = preset.commands.maxLength

    override fun isSwitchAnswer(text: String): Boolean = switchAnswer?.containsMatchIn(text) == true

    override fun switchRefused(text: String): String? = switchRefused?.find(text)?.let { group(it, "command") }

    private fun compile(pattern: String?): Regex? = pattern?.takeIf { it.isNotBlank() }?.let {
        runCatching { Regex(it, RegexOption.DOT_MATCHES_ALL) }
            .onFailure { e -> Parley.LOG.warn("{}: not a valid regex, {}: {}", preset.name, it, e.message) }
            .getOrNull()
    }

    internal companion object {
        private val QUOTES = Regex("\"+")

        /** Each lone `"` doubled; quotes already doubled kept: a run of them made even. */
        fun doubleQuotes(text: String): String = QUOTES.replace(text) { if (it.value.length % 2 == 1) it.value + "\"" else it.value }

        private fun group(m: MatchResult, name: String): String? = runCatching { (m.groups as MatchNamedGroupCollection)[name]?.value }.getOrNull()
    }
}
