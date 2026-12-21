package dev.parley

import com.google.gson.GsonBuilder
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** config/parley.json, also edited in game; [created] when there was none yet. */
class ParleyConfig {
    /** Whose DMs pop up as a toast, with a sound. */
    enum class DmAlerts { EVERYONE, FAVORITES, NOBODY }

    var dmAlerts = DmAlerts.EVERYONE
    var dmSound = true

    /** Whose DMs also make a desktop notification, while the game isn't the focused window. */
    var dmDesktopFor = DmAlerts.FAVORITES

    /** The latest DMs in the chat while it is closed, fading as chat lines do. */
    var dmOverlay = true

    /** Players whose chat tab is always there, first. */
    var favorites: MutableList<String> = ArrayList()

    /** Names given to players' tabs, by their lowercased name. */
    var nicks: MutableMap<String, String> = HashMap()

    /** Notes about players, by their lowercased name. */
    var notes: MutableMap<String, String> = HashMap()

    /** How you rate players, by their lowercased name: 1 chill, -1 a jerk. */
    var vibes: MutableMap<String, Int> = HashMap()

    /** Per player, by lowercased name: toasts on or off whatever [dmAlerts] says for them. */
    var dmToastsFor: MutableMap<String, Boolean> = HashMap()

    /** Per player, by lowercased name: desktop notifications on or off whatever [dmDesktopFor] says for them. */
    var dmDesktopForPlayer: MutableMap<String, Boolean> = HashMap()

    /** Sent as "/<this>" on opening the Global tab, so that plain chat goes to everyone; empty to send nothing. */
    var globalSwitch = ""

    /** A DM tab sends with /r while its player is who the server replies to this connection, which it answers faster. */
    var dmReplyWithR = true

    /** Players' tabs show a dot, green while they are in the server's player list. */
    var dmOnlineDots = true

    /** Ads, player chat said again and again: in their own channel, hidden, or left in the chat. */
    enum class AdsMode { CHANNEL, HIDE, OFF }

    var ads = AdsMode.CHANNEL

    /** The chat drawn as a chat app: Discord's look while open, see ChatApp. */
    var chatApp = true

    /**
     * How the chat app looks: [APP], columns over the screen; or [GAME], the game's own chat with more to it, where
     * the closed chat's lines are, with tabs over them.
     */
    enum class ChatLook { APP, GAME }

    var chatLook = ChatLook.APP

    /** While playing, the chat app's compact feed in place of the game's chat lines. */
    var compactChat = true

    /** A link's card shows its page's title and description, read from the site while the mouse is on it. */
    var linkPreviews = false

    /** Your DeepL API key, for Translate on a message; a free one (DeepL API Free) ends in ":fx". */
    var deeplKey = ""

    /** A local model for translating, served by Ollama on this computer ("qwen2.5:3b"); empty for DeepL. */
    var translateModel = ""

    /** Where Ollama listens. */
    var translateUrl = "http://localhost:11434"

    /** The local model on the processor only: no graphics memory, no effect on frames, slower (1 to 3 s a line). */
    var translateCpu = false

    /** With a local model: players' messages in another language translated as they come, under them. */
    var autoTranslate = true

    /** Words the model keeps as they are, with what they mean ("is = island"), on top of the server's. */
    var glossary: MutableList<String> = ArrayList()

    /** While playing, a widget in the bottom left corner: who sent DMs you haven't read, and your favorites online. */
    var dmWidget = true

    /** Server lines shown in the action bar instead of the chat: regexes on the line, colors stripped. */
    var actionBarLines: MutableList<String> = ArrayList()

    /** Senders ("[Info] Tip") whose chat-like lines are the server's, marked from a message's right-click menu. */
    var serverSenders: MutableList<String> = ArrayList()

    /** The server's own lines (warps, welcomes, chat games…) in a Server channel, out of Global. */
    var serverChannel = true

    /** While chatting, the players online on the chat's right, as a members list. */
    var membersList = true

    /** The open chat as a window in the screen's middle, the game around it, instead of the whole screen. */
    var chatWindow = false

    /** With the window, the channels and the members at the screen's sides, full height; the window only has the messages. */
    var chatWindowSnap = false

    /** That window's size, in the game's own pixels, so it follows the GUI scale; never more than the screen. */
    var windowWidth = 560

    /** How opaque the open chat's background is, in percent: lower to see more of the game through it. */
    var chatOpacity = 88
    var windowHeight = 340

    /** The open chat's messages, in percent of the game's text size: 50 to 200. */
    var textSize = 100

    /** How the open chat lays out messages: grouped under a header with faces, or one line each. */
    enum class MessageLayout { GROUPED, COMPACT }

    var messageLayout = MessageLayout.GROUPED

    /** The compact chat while playing, in percent of the game's text size; 0 for the game's chat scale. */
    var compactSize = 0

    /** The compact chat's width in pixels; 0 for the game's chat width. */
    var compactWidth = 0

    /** How many lines the compact chat shows at most; 0 for the game's chat height. */
    var compactLines = 0

    /** How long a line stays in the compact chat, in seconds. */
    var compactSeconds = 10

    /** Sending a message (not a command) leaves the chat open for the next. */
    var keepChatOpen = true

    /** The Spam channel's unread count in yellow; off, dim. */
    var spamBadge = false

    /** How many days the chat's lines are kept on disk; 0 for always. DMs are kept always. */
    var chatKeepDays = 0

    /** The built-in channels' colors, by [dev.parley.ui.ChannelColors]' names; empty for their own look. */
    var globalColor = ""

    var serverColor = ""

    var spamColor = ""

    /** Global's unread count in yellow; off, dim. */
    var globalBadge = false

    /** The Server channel's unread count in yellow; off, dim (yellow anyway for a teleport request). */
    var serverBadge = false

    /**
     * Players muted, by lowercased name: no toast, sound or red badge for their DMs, and their messages obscured
     * or hidden as [muteMode] says. Nothing of theirs is deleted.
     */
    var muted: MutableList<String> = ArrayList()

    enum class MuteMode { OBSCURE, HIDE }

    /** Muted players' messages: obscured, a click shows one; or hidden from view altogether. */
    var muteMode = MuteMode.OBSCURE

    /** Members list: its groups' backgrounds tinted with their rank's color. */
    var membersTint = true

    /** Members list folded to faces, by its corner button. */
    var membersNarrow = false

    /** Unfolded by it: names even where that leaves the messages less room than they'd keep. */
    var membersWide = false

    /** Members list groups folded, by their heading. */
    var membersFolded: MutableList<String> = ArrayList()

    /**
     * A chat tab of its own, between Global and the players': the lines its regex finds, formatting
     * stripped. Opening it sends "/<switch>", so that plain chat goes where it says.
     */
    class ChatTab(
        var name: String = "",
        var short: String = "",
        var enabled: Boolean = true,
        var pattern: String = "",
        var switch: String = "",
        var badge: Boolean = true,
        /** The network's servers it is there on, comma-separated (economy, skyblock); empty for all. */
        var servers: String = "",
        /** Its color, a name of [dev.parley.ui.ChannelColors]; empty for one picked by its place. */
        var color: String = "",
        /** What stands for it, see [dev.parley.ui.ChannelIcon]: an icon of Pane's or an item of the game's; empty for [short]. */
        var icon: String = "",
    ) {
        fun copy() = ChatTab(name, short, enabled, pattern, switch, badge, servers, color, icon)

        fun serverList(): List<String> = servers.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    }

    var chatTabs: MutableList<ChatTab> = ArrayList()

    /** The channels' names as dragged in the sidebar, Global aside, which is first; see [dev.parley.chat.ChannelOrder]. */
    var channelOrder: MutableList<String> = ArrayList()

    /** A kind of server line hidden from the chat: whatever its regex finds in the line, formatting stripped. */
    class ChatFilter(var name: String = "", var enabled: Boolean = true, var pattern: String = "") {
        fun copy() = ChatFilter(name, enabled, pattern)
    }

    /** Spam hidden from the chat, still in the log; edited in game. */
    var chatFilters: MutableList<ChatFilter> = ArrayList()

    /** "regex => replacement", applied to what you send: chat, DM tabs and /msg, /r. */
    var replacements: MutableList<String> = ArrayList()

    @Transient
    private var path: Path? = null

    /** Made with defaults: there was no file yet, so a server preset's channels and filters are put in. */
    @Transient
    var created = false
        private set

    fun save() {
        val path = path ?: return
        try {
            Files.writeString(path, GSON.toJson(this))
        } catch (e: IOException) {
            Parley.LOG.error("Could not save {}", path, e)
        }
    }

    companion object {
        private val GSON = GsonBuilder().setPrettyPrinting().create()

        fun load(path: Path): ParleyConfig {
            val created = !Files.exists(path)
            val config = if (created) {
                ParleyConfig()
            } else {
                try {
                    GSON.fromJson(Files.readString(path), ParleyConfig::class.java)
                } catch (e: Exception) {
                    Parley.LOG.error("Could not read {}, using defaults", path, e)
                    null
                } ?: ParleyConfig()
            }
            config.path = path
            config.created = created
            config.save()
            return config
        }
    }
}
