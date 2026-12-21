package dev.parley.server

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import dev.parley.ParleyConfig

/**
 * A server's chat as a file: everything Parley needs to know about one server, read from JSON. A mod ships its own
 * as `parley/servers/<name>.json`; a player's own in `config/parley/servers/` take over one of the same name.
 */
class ServerPreset(
    /** What it is called where it is shown. */
    var name: String = "",
    /** Parts of the address it is for ("skyblock.net"), any of them, lowercased. */
    var addresses: List<String> = emptyList(),
    var chat: Chat = Chat(),
    var commands: Commands = Commands(),
    /** A player's line that is the server's after all: [fromStrangers] on its message, from no one ever in the player list. */
    var serverLines: ServerLines = ServerLines(),
    /** How to tell which of a network's servers we are on; null where there is one, or no way. */
    var servers: Servers? = null,
    /** Its chat's words a translation keeps as they are, with what they mean: "is = island". */
    var glossary: List<String> = emptyList(),
    /** Parley's settings as this server wants them, on a first start and for a reset. */
    var defaults: Defaults? = null,
) {
    /**
     * Regexes on a line, formatting stripped, with the named groups `name`, `message` and, if it has one, `rank`.
     * Tried in this order: a DM sent, a DM received, a player's line. A line none finds is the server's own.
     */
    class Chat(
        var sent: String? = null,
        var dm: String? = null,
        var line: String? = null,
    )

    /** Commands, without the "/": `{name}` is the player's. */
    class Commands(
        var dm: String = "msg {name} ",
        /** Answers who the server replies to, faster; null for none. */
        var reply: String? = null,
        var ignore: String? = null,
        var maxLength: Int = 256,
        /** The server drops a lone `"` from a DM's message (its commands read quotes): each one is sent doubled. */
        var doubleQuotes: Boolean = false,
        /** The server's answer to a channel switch Parley sends ("Enabled Global Chat."), kept out of the chat. */
        var switchAnswer: String? = null,
        /** Its refusal where the channel isn't, the switch's command in the group `command`: not sent there again. */
        var switchRefused: String? = null,
    )

    class ServerLines(var fromStrangers: String? = null)

    /** Lists of players, one JSON document per server at [url] (`{server}` in it), our UUID in its [players] array. */
    class Servers(
        var url: String = "",
        var names: List<String> = emptyList(),
        var players: String = "players",
        /** Its publishing time in seconds, so a list from before a server switch is not believed. */
        var updated: String? = null,
    )

    class Defaults(
        var globalSwitch: String? = null,
        var chatTabs: List<ParleyConfig.ChatTab> = emptyList(),
        var chatFilters: List<ParleyConfig.ChatFilter> = emptyList(),
        var replacements: List<String> = emptyList(),
    )

    companion object {
        private val GSON = Gson()
        private val PRETTY = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

        fun read(json: String): ServerPreset = GSON.fromJson(json, ServerPreset::class.java)

        /** The preset as the JSON a file holds, for one made in game. */
        fun write(preset: ServerPreset): String = PRETTY.toJson(preset)
    }
}
