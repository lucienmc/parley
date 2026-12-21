package dev.parley.compat

import dev.pane.PixelIcon
import dev.pane.Theme
import dev.pane.settings.Lines
import dev.pane.settings.Setting
import dev.pane.settings.Settings
import dev.pane.settings.SettingsScreen
import dev.pane.settings.Text
import dev.pane.settings.Toggle
import dev.pane.settings.settings
import dev.parley.Parley
import dev.parley.ParleyConfig
import dev.parley.ParleyConfig.AdsMode
import dev.parley.ParleyConfig.ChatFilter
import dev.parley.ParleyConfig.ChatTab
import dev.parley.ParleyConfig.DmAlerts
import dev.parley.api.Plugins
import dev.parley.chat.ChatFilters
import dev.parley.chat.DmTabs
import dev.parley.chat.History
import dev.parley.chat.Notes
import dev.parley.chat.Replacements
import dev.parley.chat.Storage
import dev.parley.script.Scripts
import dev.parley.server.PresetProfile
import dev.parley.server.Presets
import dev.parley.ui.ChannelColors
import dev.parley.ui.ChannelIcon
import dev.parley.ui.ChatApp
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import java.nio.file.Files
import java.nio.file.Path

/** Parley's settings, in Pane's settings kit: a screen of their own ([create]), or pages in a hub's ([settings]). */
object ParleySettings {
    private fun whose(v: DmAlerts) = when (v) {
        DmAlerts.EVERYONE -> "Everyone"
        DmAlerts.FAVORITES -> "Favorites"
        DmAlerts.NOBODY -> "Nobody"
    }

    private fun spam(v: AdsMode) = when (v) {
        AdsMode.CHANNEL -> "Own channel"
        AdsMode.HIDE -> "Hidden"
        AdsMode.OFF -> "Left in chat"
    }

    private fun percent(v: Int) = "$v%"

    private fun look(v: ParleyConfig.ChatLook) = when (v) {
        ParleyConfig.ChatLook.APP -> "Chat app"
        ParleyConfig.ChatLook.GAME -> "Minecraft"
    }

    /** What only the chat app's style has: shown for it alone. */
    private fun app() = Parley.config.chatLook == ParleyConfig.ChatLook.APP

    private fun layout(v: ParleyConfig.MessageLayout) = when (v) {
        ParleyConfig.MessageLayout.GROUPED -> "Grouped, with faces"
        ParleyConfig.MessageLayout.COMPACT -> "One line each"
    }

    /** The tag of a setting that sends something to the server when on. */
    private fun Setting.sends() {
        tag = "Sends"
        tagColor = Theme.YELLOW
    }

    /** The tag of a setting that makes a sound or a notification. */
    private fun Setting.alerts() {
        tag = "Alerts"
        tagColor = Theme.ORANGE
    }

    /** The tag of a setting that sends text off this computer. */
    private fun Setting.online() {
        tag = "Online"
        tagColor = Theme.CYAN
    }

    private fun muteMode(m: ParleyConfig.MuteMode) = when (m) {
        ParleyConfig.MuteMode.OBSCURE -> "Obscured"
        ParleyConfig.MuteMode.HIDE -> "Hidden"
    }

    private fun days(d: Int) = when (d) {
        0 -> "Always"
        365 -> "A year"
        else -> "$d days"
    }

    private fun open(path: Path) = Game.open(path.toFile())

    private fun regexCheck(s: String): String? = ChatFilters.invalid(s)?.let { "Not a valid regex: $it" }

    /** Its own screen. */
    fun create(parent: Screen?): Screen = SettingsScreen(settings(), parent)

    /** The config saved, and what is made from it again. */
    fun save() {
        // lines added and left empty
        for (list in listOf(Parley.config.favorites, Parley.config.muted, Parley.config.serverSenders)) {
            list.replaceAll { it.trim() }
            list.removeIf { it.isEmpty() }
        }
        Parley.config.save()
        Parley.reload()
    }

    /** Its pages: made fresh each time, so the presets' defaults are read again. */
    fun settings(): Settings = settings("Parley", Theme.ACCENT, { Parley.config }, { Parley.defaults() }) {
        onChange = { Parley.reload() }
        onSave = ::save

        page("Chat", PixelIcon.CHAT) {
            section {
                toggle("Chat app", ParleyConfig::chatApp) {
                    description = "The open chat as Discord shows it: faces, names in their rank's color, times, messages " +
                        "grouped by who wrote them. Ctrl+F searches. Off: the game's own chat"
                }
                toggle("Compact chat while playing", ParleyConfig::compactChat) {
                    description = "The latest lines with a face for each player, fading as the chat's do"
                    shownIf = { Parley.config.chatApp }
                }
                toggle("Keep the chat open after sending", ParleyConfig::keepChatOpen) {
                    description = "Messages leave it open for the next, as Discord does; commands still close it"
                }
                toggle("Members list while chatting", ParleyConfig::membersList) {
                    description = "The players online, on the chat's right while it is open. Hover one for their card, click for the whole card"
                }
                toggle("Members list groups in their rank's color", ParleyConfig::membersTint) {
                    description = "Each group's background tinted with its rank's color"
                    shownIf = { Parley.config.membersList }
                }
                choice("Muted players' messages", ParleyConfig::muteMode, ::muteMode) {
                    description = "Mute someone from their card or a right-click. Their messages are never deleted, only kept from view; " +
                        "obscured ones show on a click"
                    keywords = listOf("mute", "ignore", "block", "hide")
                }
            }
            section("Links") {
                toggle("Link previews", ParleyConfig::linkPreviews) {
                    online()
                    description = "The page's title and description on hovering a link, read from the site, which then " +
                        "sees your IP address. Off: only the address it opens"
                    keywords = listOf("url", "website", "embed", "privacy")
                }
            }
            section("Sorting lines") {
                toggle("Server messages in their own channel", ParleyConfig::serverChannel) {
                    description = "Lines no player wrote go to # Server, so Global is players' chat. Answers to a command " +
                        "you just sent stay where you are"
                }
                choice("Spam", ParleyConfig::ads, ::spam) {
                    description = "Player chat said twice by one player, or three times by anyone, within the hour. " +
                        "Numbers and signs don't count, so a changed price is still the same message"
                }
            }
            section("History") {
                custom("", 34, { g, x, y, _ ->
                    val font = Minecraft.getInstance().font
                    val u = Storage.usage()
                    fun row(label: String, value: String, ry: Int) {
                        g.drawString(font, label, x, ry, Theme.MUTED, false)
                        g.drawString(font, value, x + 150, ry, Theme.TEXT, false)
                    }
                    if (Parley.account == null) {
                        row("This account", "join a server to see it", y + 1)
                    } else {
                        row("This account", Storage.size(u.file), y + 1)
                        row("Kept", "%,d chat lines · %,d DMs".format(u.chat, u.dms), y + 12)
                    }
                    row("All accounts", Storage.size(u.total), y + 23)
                }) {
                    keywords = listOf("size", "storage", "logs", "history", "database", "sqlite", "disk")
                }
                choice("Keep chat lines", ParleyConfig::chatKeepDays, listOf(0, 365, 90, 30, 7)) {
                    name = ::days
                    description = "Older ones go when you next join. DMs are kept always"
                    keywords = listOf("logs", "history", "retention", "delete")
                }
                action("Delete chat lines", "Delete", {
                    History.run { it.forget(Long.MAX_VALUE, dms = false) }
                    ChatApp.clearHistory()
                    Storage.stale()
                }) {
                    description = "This account's, all of them. DMs stay"
                    confirm = true
                }
                action("Delete DMs too", "Delete", {
                    History.run { it.forget(Long.MAX_VALUE, dms = true) }
                    ChatApp.clearHistory()
                    Storage.stale()
                }) {
                    description = "This account's chat lines and conversations, all of them. Open tabs stay"
                    confirm = true
                }
                action("Where it's kept", "Open folder", { Game.open(Parley.dataRoot.toFile()) }) {
                    description = "The game folder's parley/: a folder per account, history.db (SQLite) in each"
                    keywords = listOf("logs", "history", "database", "sqlite")
                }
            }
        }

        page("Look", PixelIcon.LOOK) {
            section {
                choice("Style", ParleyConfig::chatLook, ::look) {
                    description = "Chat app: over the screen, channels on the left, members on the right. Minecraft: " +
                        "the game's own chat, in its place, with tabs over the lines, faces, cards and menus"
                    shownIf = { Parley.config.chatApp }
                    keywords = listOf("theme", "preset", "vanilla", "discord", "integrated", "look")
                }
            }
            section("Open chat") {
                choice("Messages", ParleyConfig::messageLayout, ::layout) {
                    description = "Grouped: a player's messages in a row under their face, name and time. One line each: " +
                        "the time, a small face and the name before every message, so more fit"
                    shownIf = ::app
                    keywords = listOf("compact", "cozy", "density", "irc")
                }
                toggle("Open chat in a window", ParleyConfig::chatWindow) {
                    description = "Smaller, in the middle of the screen, the game around it not dimmed"
                    shownIf = ::app
                }
                toggle("Lists at the screen's sides", ParleyConfig::chatWindowSnap) {
                    description = "Channels on the left edge, players on the right, full height; the window only has the messages"
                    shownIf = { app() && Parley.config.chatWindow }
                    keywords = listOf("snap", "dock", "sidebar", "members")
                }
                slider("Window width", ParleyConfig::windowWidth, 360..1200) {
                    step = 10
                    description = "In pixels of the game's interface: it follows the GUI scale, and never leaves the screen"
                    shownIf = { app() && Parley.config.chatWindow }
                }
                slider("Window height", ParleyConfig::windowHeight, 200..800) {
                    step = 10
                    description = "As its width"
                    shownIf = { app() && Parley.config.chatWindow }
                }
                slider("Background opacity", ParleyConfig::chatOpacity, 0..100) {
                    step = 5
                    format = ::percent
                    description = "Lower to see more of the game through the open chat"
                    shownIf = ::app
                    keywords = listOf("transparency", "see-through", "alpha")
                }
                slider("Text size", ParleyConfig::textSize, 50..200) {
                    step = 5
                    format = ::percent
                    description = "The messages in the open chat app, of the game's text"
                    shownIf = ::app
                }
            }
            section("While playing") {
                slider("Text size", ParleyConfig::compactSize, 0..200) {
                    step = 5
                    format = { if (it == 0) "Game's" else "$it%" }
                    description = "The compact chat's lines; at 0, the game's Chat Text Size"
                }
                slider("Width", ParleyConfig::compactWidth, 0..400) {
                    step = 10
                    format = { if (it == 0) "Game's" else "$it px" }
                    description = "At 0, the game's chat width"
                }
                slider("Lines", ParleyConfig::compactLines, 0..40) {
                    format = { if (it == 0) "Game's" else "$it" }
                    description = "At 0, as many as the game's chat height holds"
                }
                slider("Lines stay for", ParleyConfig::compactSeconds, 2..60) {
                    format = { "$it s" }
                    description = "Before fading"
                }
            }
        }

        page("DMs", PixelIcon.DMS) {
            section("Alerts") {
                choice("Toast for", ParleyConfig::dmAlerts, ::whose) {
                    alerts()
                    description = "Whose DMs pop up as a toast. Right-click a player's tab to favorite them, or to set it for them alone"
                }
                choice("Desktop notification for", ParleyConfig::dmDesktopFor, ::whose) {
                    alerts()
                    description = "From your system too, while the game isn't the window in front"
                }
                toggle("Sound", ParleyConfig::dmSound) { alerts() }
            }
            section("While playing") {
                toggle("Latest DMs in the closed chat", ParleyConfig::dmOverlay) {
                    description = "Among its lines, fading like them. Open, they stay in their tabs"
                }
                toggle("DM widget", ParleyConfig::dmWidget) {
                    description = "Bottom left: who sent DMs you haven't read, then your favorites, green while online"
                }
            }
            section("Tabs") {
                toggle("Online dot on players' tabs", ParleyConfig::dmOnlineDots) {
                    description = "Green while they are in the server's player list (Tab), grey otherwise"
                }
                toggle("Answer with the reply command", ParleyConfig::dmReplyWithR) {
                    sends()
                    description = "In a player's tab, the server's reply command (/r) instead of /msg while they are who " +
                        "you last talked with, where the server has one"
                    keywords = listOf("/r", "msg")
                }
            }
        }

        // no reset on these: it would drop everyone in one click
        page("Players", PixelIcon.STAR) {
            section {
                add(Lines("Favorites", { Parley.config.favorites }, null)) {
                    description = "Their tabs are always there, first. The star on a player's card adds them too"
                    hint = "Player name"
                    noun = "favorite"
                }
                add(Lines("Muted", { Parley.config.muted }, null)) {
                    description = "No alerts for their DMs, their messages obscured or hidden (Chat page). Nothing is deleted"
                    hint = "Player name"
                    noun = "muted player"
                    keywords = listOf("ignore", "block")
                }
            }
            section("Names and notes") {
                val named = (Parley.config.nicks.keys + Parley.config.notes.keys).sorted()
                if (named.isEmpty()) {
                    custom("", 12, { g, x, y, _ ->
                        g.drawString(Minecraft.getInstance().font, "None yet: give one on a player's card", x, y + 2, Theme.MUTED, false)
                    })
                }
                for (name in named) {
                    add(Text("$name: shown as", { DmTabs.nick(name).orEmpty() }, { DmTabs.setNick(name, it) }, null)) {
                        hint = "Their name"
                        keywords = listOf("nick", "nickname")
                    }
                    add(Text("$name: note", { Notes.get(name).orEmpty() }, { Notes.set(name, it) }, null)) {
                        hint = "Only you see it"
                        wide = true
                    }
                }
            }
        }

        page("Channels", PixelIcon.CHANNELS) {
            section {
                text("Global switches with", ParleyConfig::globalSwitch) {
                    sends()
                    description = "Sent as /<this> on opening Global, so what is typed in it goes to everyone; empty: nothing"
                    hint = "global"
                    cleaner = { it.trim().removePrefix("/") }
                }
            }
            section("Built-in channels") {
                swatches("Global", ParleyConfig::globalColor, ChannelColors.all) {
                    description = "Its icon in the sidebar, the open chat's tint, and everyone's lines' stripe while playing"
                    none = "Default"
                    keywords = listOf("color", "colour")
                }
                swatches("Server", ParleyConfig::serverColor, ChannelColors.all) {
                    description = "Its icon in the sidebar, the open chat's tint, and the server's own lines' stripe while playing"
                    none = "Default"
                    keywords = listOf("color", "colour", "system")
                }
                swatches("Spam", ParleyConfig::spamColor, ChannelColors.all) {
                    description = "Its icon in the sidebar, the open chat's tint, and ads' stripe while playing, when they have a channel"
                    none = "Default"
                    keywords = listOf("color", "colour", "ads", "system")
                }
            }
            section("Unread counts in yellow") {
                toggle("Global", ParleyConfig::globalBadge) {
                    description = "How many lines came while you were elsewhere, in yellow; off, dim"
                }
                toggle("Server", ParleyConfig::serverBadge) {
                    description = "Its unread count in yellow; off, dim. A teleport request is yellow anyway"
                }
                toggle("Spam", ParleyConfig::spamBadge) {
                    description = "Its unread count in yellow; off, dim"
                }
            }
            section("Your channels") {
                entries("Channels", ParleyConfig::chatTabs, { ChatTab("New channel", "", true, "", "", true, "") }, {
                    description = "Between Global and the players' tabs: the lines they show, and the channel they switch to"
                    title = { it.name }
                    enabled = ChatTab::enabled
                    noun = "channel"
                    key = { listOf(it.name, it.short, it.enabled, it.pattern, it.switch, it.badge, it.servers, it.color, it.icon) }
                    copy = { it.copy() }
                }) {
                    text("Name", ChatTab::name) { cleaner = { it.trim() } }
                    text("Letter", ChatTab::short) {
                        description = "Shown for it while playing; its name's first letter if empty"
                        maxLength = 2
                        cleaner = { it.trim() }
                    }
                    text("Icon", ChatTab::icon) {
                        description = "In place of the letter: an item's name, as diamond_sword, or an icon's, as star. Right-click the channel › Edit channel has them all to pick from"
                        hint = "diamond_sword"
                        cleaner = { ChannelIcon.clean(it) }
                        check = { if (ChannelIcon.known(ChannelIcon.clean(it))) null else "No icon or item by that name" }
                    }
                    regex("Lines it shows", ChatTab::pattern) {
                        description = "Found anywhere in the line, formatting stripped: ^\\[L\\] for lines starting with [L]"
                        check = ::regexCheck
                    }
                    text("Switch with", ChatTab::switch) {
                        sends()
                        description = "Sent as /<this> on opening it; empty: nothing"
                        cleaner = { it.trim().removePrefix("/") }
                    }
                    text("Servers", ChatTab::servers) {
                        description = "Where it is there, comma-separated, as the server names them; empty: everywhere"
                        cleaner = { it.trim() }
                    }
                    swatches("Color", ChatTab::color, ChannelColors.all) {
                        description = "Its lines' stripe while playing, its letter in the sidebar, and the open chat's tint"
                        none = "Automatic"
                    }
                    toggle("Unread badge", ChatTab::badge) {
                        description = "How many of its lines came while it wasn't open"
                    }
                }
            }
        }

        page("Filters", PixelIcon.FILTER) {
            section {
                entries("Hidden lines", ParleyConfig::chatFilters, { ChatFilter("New filter", true, "") }, {
                    description = "Server lines hidden from the chat, still in the log. Right-click a line in the chat › " +
                        "Hide lines like this makes one"
                    title = { it.name }
                    enabled = ChatFilter::enabled
                    noun = "filter"
                    key = { Triple(it.name, it.enabled, it.pattern) }
                    copy = { it.copy() }
                }) {
                    text("Name", ChatFilter::name) { cleaner = { it.trim() } }
                    regex("Regex", ChatFilter::pattern) {
                        description = "Found anywhere in the line, formatting stripped: ^ and $ for its start and end, (?i) to ignore case"
                        check = ::regexCheck
                    }
                }
                lines("Action bar lines", ParleyConfig::actionBarLines) {
                    description = "Server lines shown over the hotbar instead of the chat, a regex each. Right-click one " +
                        "in the chat › Show in action bar adds it"
                    check = ::regexCheck
                }
                add(Lines("Server senders", { Parley.config.serverSenders }, null)) {
                    description = "What looks like a player but is the server, as [Info] Tip: its lines go to # Server. " +
                        "Right-click one in the chat › Sort as › Server message adds it"
                    hint = "[Info] Tip"
                    noun = "sender"
                }
                lines("Replacements", ParleyConfig::replacements) {
                    description = "Corrections to what you send, in chat, tabs and /msg: regex" + Replacements.ARROW + "replacement"
                    noun = "replacement"
                    hint = "regex" + Replacements.ARROW + "replacement"
                    check = { if (it.isBlank()) null else Replacements.invalid(it) }
                }
            }
        }

        page("Servers", PixelIcon.SERVERS) {
            section("Here") {
                custom("", 12, { g, x, y, _ ->
                    val font = Minecraft.getInstance().font
                    val here = Parley.profile() as? PresetProfile
                    val text = when {
                        Minecraft.getInstance().currentServer == null -> "Not on a server"
                        here == null -> "No preset for this server: the game's own chat format"
                        else -> "${here.preset.name.ifBlank { here.name }}, " + (here.from?.let { "from $it" } ?: "your own")
                    }
                    g.drawString(font, text, x, y + 2, if (here != null) Theme.TEXT else Theme.MUTED, false)
                })
            }
            section("Presets") {
                for (p in Presets.all) {
                    val title = p.preset.name.ifBlank { p.name }
                    val where = p.preset.addresses.joinToString().ifBlank { "no address" }
                    if (p.from == null) {
                        action(title, "Open", { p.file?.let(::open) }) { description = "Yours · $where" }
                    } else {
                        action(title, "Edit a copy", { Presets.copyToEdit(p)?.let(::open) }) {
                            description = "From ${p.from} · $where. A copy in your folder takes its place, once read again"
                        }
                    }
                }
                action("Your presets", "Open folder", {
                    runCatching { Files.createDirectories(Presets.userDir) }
                    open(Presets.userDir)
                }) {
                    description = "config/parley/servers: a server's chat as a JSON file, chat formats, commands, channels, filters"
                    keywords = listOf("json", "preset", "folder")
                }
                action("Read them again", "Reload", {
                    Presets.load()
                    Parley.reload()
                }) {
                    description = "After editing one: the chat reads its lines with the new formats at once"
                }
            }
        }

        page("Translation", PixelIcon.TRANSLATE) {
            section("On this computer") {
                text("Local model", ParleyConfig::translateModel) {
                    description = "An Ollama model, as qwen2.5:3b: nothing leaves your computer. Install Ollama, then " +
                        "ollama pull qwen2.5:3b. Empty: DeepL, on asking only"
                    hint = "qwen2.5:3b"
                    cleaner = { it.trim() }
                    keywords = listOf("ollama")
                }
                toggle("Translate messages as they come", ParleyConfig::autoTranslate) {
                    description = "Players' messages in another language than the game's, translated under them. Who " +
                        "writes what is learned as they talk"
                    shownIf = { Parley.config.translateModel.isNotBlank() }
                }
                toggle("On the processor", ParleyConfig::translateCpu) {
                    description = "No graphics memory, no effect on frames; 1 to 3 s a line instead of 0.2 s. It loads again when switched"
                    shownIf = { Parley.config.translateModel.isNotBlank() }
                    keywords = listOf("cpu")
                }
                text("Ollama address", ParleyConfig::translateUrl) {
                    cleaner = { it.trim() }
                    shownIf = { Parley.config.translateModel.isNotBlank() }
                }
            }
            section("DeepL") {
                text("DeepL API key", ParleyConfig::deeplKey) {
                    online()
                    description = "Without a local model, for Translate when you right-click a message; only that message " +
                        "is sent. A free key: deepl.com/pro-api, DeepL API Free, 500,000 characters a month"
                    cleaner = { it.trim() }
                }
            }
            section("Words") {
                lines("Glossary", ParleyConfig::glossary) {
                    description = "Words kept as they are, with what they mean, on top of the server's own"
                    hint = "is = island"
                    noun = "word"
                }
            }
        }

        page("Plugins", PixelIcon.PLUGINS) {
            section("Mods") {
                val mods = Plugins.started
                custom("", maxOf(1, mods.size) * 11 + 1, { g, x, y, _ ->
                    val font = Minecraft.getInstance().font
                    if (mods.isEmpty()) g.drawString(font, "No mod adds to Parley", x, y + 1, Theme.MUTED, false)
                    for ((i, m) in mods.withIndex()) {
                        val (name, ok) = m
                        g.drawString(font, name, x, y + 1 + i * 11, Theme.TEXT, false)
                        val state = if (ok) "running" else "failed to start, see the log"
                        g.drawString(font, state, x + 150, y + 1 + i * 11, if (ok) Theme.GREEN else Theme.RED, false)
                    }
                }) {
                    keywords = listOf("plugin", "mod", "api")
                }
            }
            section("Scripts") {
                action("Your scripts", "Open folder", { open(Scripts.folder()) }) {
                    description = "config/parley/scripts: a .js file each, a plugin in JavaScript with no Java visible. " +
                        "Examples come with Parley's source"
                    keywords = listOf("js", "javascript", "script", "folder")
                }
                action("Read them again", "Reload", { Scripts.reload() }) {
                    description = "After editing one, as /parley reload does"
                }
                for (file in Scripts.files()) {
                    val failed = Scripts.errors.lastOrNull { it.first == file }?.second
                    custom(file, 10, { g, x, y, _ ->
                        val font = Minecraft.getInstance().font
                        val (text, color) = when {
                            Scripts.running(file) -> "Running" to Theme.GREEN
                            failed != null -> Theme.fit(font, "Failed: $failed", 360) to Theme.RED
                            else -> "Not read yet: Reload" to Theme.FAINT
                        }
                        g.drawString(font, text, x, y, color, false)
                    })
                    add(Toggle("$file may send commands and chat", { Scripts.allows(file, "send") }, { Scripts.allow(file, "send", it) }, { false })) {
                        sends()
                        description = "parley.send: as if you typed it. Off, the script's sends are refused and logged"
                    }
                    add(Toggle("$file may write in the chat", { Scripts.allows(file, "notify") }, { Scripts.allow(file, "notify", it) }, { false })) {
                        description = "parley.notify: a grey line of its own, only you see it"
                    }
                }
            }
        }
    }
}
