package dev.parley.chat

import dev.pane.PopupMenu
import dev.parley.Parley
import dev.parley.ParleyConfig
import dev.parley.api.Channel
import dev.parley.api.Plugins
import dev.parley.compat.Game
import dev.parley.ui.ChannelColors
import dev.parley.ui.ChatTabBar
import dev.parley.ui.ChatPeek
import dev.parley.ui.DmFeed
import net.minecraft.ChatFormatting
import net.minecraft.client.GuiMessageTag
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/**
 * Chat tabs, one per player DMed. DMs live in their tab only, out of the chat's other
 * lines. While the chat is open on a tab, it shows that conversation, and what is typed goes to that player
 * with /msg. Conversations and open tabs are kept across sessions, see History.
 */
object DmTabs {
    /** A message as the chat was given it, to show again. A record, for the chat's mixin. */
    @JvmRecord
    data class Stored(val message: Component, val addedTime: Int, val tag: GuiMessageTag?, val at: Long = System.currentTimeMillis())

    /** A player's tab, or with [custom] one of the config's own tabs (Local…), which shows the lines [regex] finds. */
    class Tab internal constructor(
        @JvmField val name: String,
        internal val custom: ParleyConfig.ChatTab? = null,
        internal val regex: Regex? = null,
        /** Another mod's channel, see [dev.parley.api.ParleyApi.channel]. */
        internal val channel: Channel? = null,
    ) {
        val isCustom get() = custom != null

        /** Its letter while playing. */
        val short get() = custom?.short?.ifBlank { null } ?: name.take(1)

        internal val messages = ArrayDeque<Stored>()

        var unread = 0
            internal set(value) {
                field = value
                if (value == 0) urgent = false
            }

        /** Something unread there wants you (a teleport request): its badge red until read, whatever the setting. */
        var urgent = false
            internal set

        /** Oldest first. */
        fun messages(): Iterable<Stored> = messages
    }

    private const val KEPT = 100

    /** The config's own tabs, Local and the like. Global, everything but DMs, is no tab at all (null). */
    var customs: List<Tab> = emptyList()
        private set

    /** The config's tabs there on the server we are on: a tab set for some servers only waits until we're known to be on one. */
    fun here(): List<Tab> {
        val server = Parley.profile().subServer()
        return customs.filter { tab ->
            val servers = tab.custom!!.serverList()
            servers.isEmpty() || server in servers
        }
    }

    private fun isHere(tab: Tab): Boolean = when {
        tab === ads -> Ads.channel()
        tab === server -> serverOn()
        tab.channel != null -> tab.channel.shown()
        else -> !tab.isCustom || tab in here()
    }

    /** The server's own lines (warps, welcomes, chat games…), out of Global into a channel of their own. */
    @JvmField
    val server = Tab("Server", ParleyConfig.ChatTab("Server", "S", true, "", "", false, ""))

    fun serverOn(): Boolean = Parley.config.serverChannel

    private val channelTabs = HashMap<Channel, Tab>()

    /** Other mods' channels, each its tab, shown or not. */
    private fun channelTabs(): List<Tab> = Plugins.channels.map { c ->
        channelTabs.getOrPut(c) { Tab(c.name, ParleyConfig.ChatTab(c.name, c.short, true, "", "", false, ""), channel = c) }
    }

    /** Whether a line, formatting stripped, goes to another mod's channel only: not the chat's or Server's. */
    private fun channelOnly(text: String): Boolean = channelTabs().any { val c = it.channel!!; c.shown() && c.owns(text) && !c.news(text) }

    /** Another mod's channel came or went (shown now, or no longer): the chat redrawn. */
    fun channelsChanged() {
        if (isChatOpen) refresh()
    }

    /** Where ads go, see [Ads]: a channel of its own, which sends nothing on opening it. */
    @JvmField
    val ads = Tab("Spam", ParleyConfig.ChatTab("Spam", "S", true, "", "", false, ""))

    /** The channels as the player ordered them; else the config's tabs here, Server, other mods', then Ads. */
    fun channels(): List<Tab> {
        val all = here() + listOfNotNull(server.takeIf { serverOn() }) + channelTabs().filter { it.channel!!.shown() } + listOfNotNull(ads.takeIf { Ads.channel() })
        val order = Parley.config.channelOrder
        if (order.isEmpty()) return all
        val names = ChannelOrder.arrange(all.map { it.name }, order)
        return all.sortedBy { names.indexOf(it.name) }
    }

    /** The channel dropped before the [slot]th shown, or at the end; saved in the config. */
    fun moveChannel(tab: Tab, slot: Int) {
        val shown = channels()
        val from = shown.indexOf(tab)
        if (from < 0 || slot == from || slot == from + 1) return
        Parley.config.channelOrder = ChannelOrder.moved(shown.map { it.name }, Parley.config.channelOrder, from, slot).toMutableList()
        Parley.config.save()
    }

    /** The config's tabs, again after it changed: unread counts kept by name. */
    fun reload(config: ParleyConfig) {
        val before = customs.associateBy { it.name }
        customs = config.chatTabs.filter { it.enabled && it.name.isNotBlank() }.mapNotNull { t ->
            val regex = runCatching { Regex(t.pattern) }.getOrNull() ?: return@mapNotNull null
            Tab(t.name, t.copy(), regex).also { it.unread = before[t.name]?.unread ?: 0 }
        }
        val open = selected
        if (open != null && open.isCustom && open !== ads && open !== server && open.channel == null) selected = customs.firstOrNull { it.name == open.name }
        if (isChatOpen) refresh()
    }

    /**
     * What typed [text] is sent as from the open tab, a command without its /; null to send it as chat.
     * Global and the custom tabs: chat, the channel switched on opening them; a player: /r while they are who the
     * server replies to (it answers /r faster), else /msg and their name. Not /w: it takes "quoted" words as one
     * argument, quotes dropped. Shown at once in their tab, greyed, until the server's echo takes its place.
     */
    @JvmStatic
    fun outgoing(text: String): String? {
        if (!Parley.active()) return null
        val tab = selected() ?: return null
        // a channel with its own command: what is typed goes behind it
        tab.channel?.prefix()?.let { return ("$it " + text).take(MAX_COMMAND) }
        if (tab.isCustom) {
            ownSent = Sent(tab, text, System.currentTimeMillis())
            return null
        }
        val command = (dmPrefix(tab) + Parley.profile().dmMessage(text)).take(MAX_COMMAND)
        // as typed, which is what the server's echo shows
        pending += Pending(tab.name, text, System.currentTimeMillis())
        pendingVersion++
        return command
    }

    /**
     * Who the server sends /r to: the last player DMed or DMed by since connecting. Only from what this connection
     * saw, as the server forgets it when you reconnect.
     */
    private var partner: String? = null

    /** A new connection: the server knows no one to reply to yet. */
    fun connected() {
        partner = null
        pending.clear()
        pendingVersion++
    }

    /** What a DM to the tab's player is sent behind, without the /. */
    private fun dmPrefix(tab: Tab) = Parley.profile().dmPrefix(tab.name, Parley.config.dmReplyWithR && tab.name.equals(partner, ignoreCase = true))

    /** A DM sent, not yet echoed by the server. */
    class Pending(val tab: String, val text: String, val at: Long)

    private val pending = ArrayList<Pending>()

    /** Changes whenever [pending] does, so the chat redraws. */
    var pendingVersion = 0
        private set

    /** How long a DM waits for its echo before it is taken as not sent. */
    private const val PENDING_MS = 20_000L

    /** The tab's DMs still on their way, oldest first; ones waited on too long are dropped. */
    fun pending(tab: Tab): List<Pending> {
        val now = System.currentTimeMillis()
        if (pending.removeIf { now - it.at > PENDING_MS }) pendingVersion++
        return pending.filter { it.tab.equals(tab.name, ignoreCase = true) }
    }

    /** How long what is typed may be: in a player's tab, what the command leaves after "msg name ". */
    @JvmStatic
    fun room(typed: String): Int {
        val tab = selected()
        if (typed.startsWith("/") || tab == null) return MAX_COMMAND
        tab.channel?.prefix()?.let { return MAX_COMMAND - it.length - 1 }
        if (tab.isCustom) return MAX_COMMAND
        // what the server needs added to the message (doubled quotes) counts too
        return MAX_COMMAND - dmPrefix(tab).length - (Parley.profile().dmMessage(typed).length - typed.length)
    }

    /** What was last typed in a custom tab, so its echo, which comes once the chat has closed, isn't counted unread. */
    private class Sent(val tab: Tab, val text: String, val at: Long)

    private var ownSent: Sent? = null
    private const val ECHO_MS = 10_000L

    /** Whether [text], a line of [tab]'s, is the player's own: by their name, or as the echo of what they just sent there. */
    private fun isOwn(tab: Tab, text: String): Boolean {
        val line = ChatLine.parse(text.replaceFirst(tab.regex!!, ""))
        val me = Minecraft.getInstance().user.name
        if (line?.username != null && line.username.equals(me, ignoreCase = true)) return true
        val sent = ownSent ?: return false
        if (sent.tab !== tab || System.currentTimeMillis() - sent.at > ECHO_MS) return false
        if (!text.endsWith(sent.text)) return false
        ownSent = null
        return true
    }

    /** The longest command the server takes. */
    private val MAX_COMMAND get() = Parley.profile().maxCommand
    private val tabs = ArrayList<Tab>()
    private var selected: Tab? = null
    private var isChatOpen = false

    /** Global's own count: it is no tab. */
    private var globalUnread = 0

    /** The lines in the tab not seen yet, null for Global. */
    fun unread(tab: Tab?): Int = if (tab == null) globalUnread else tab.unread

    /** The tab read, null for Global. */
    private fun read(tab: Tab?) {
        if (tab == null) globalUnread = 0 else tab.unread = 0
    }

    /** Whether a line of Global's, formatting stripped, is news there: not your own, nor a muted player's. */
    private fun globalNews(text: String): Boolean {
        val line = ChatLine.parse(text)
        if (!belongs(text, false, ServerSenders.isPlayer(line), false, null)) return false
        val name = line?.username ?: return true
        return !name.equals(Minecraft.getInstance().user.name, ignoreCase = true) && !isMuted(name)
    }

    /** The line if it is a DM, received or sent; null otherwise. */
    private fun dm(message: Component): ChatLine? {
        if (!Parley.active()) return null
        val line = ChatFormatting.stripFormatting(message.string)?.let(ChatLine::parse)
        return line?.takeIf { it.dm || it.type == ChatLine.Type.SENT }
    }

    /** Keeps a DM in its player's tab, opening the tab if needed. Called for every new chat message. */
    @JvmStatic
    fun record(message: Component, addedTime: Int, tag: GuiMessageTag?) {
        if (Parley.active() && !restored(tag)) {
            ChatFormatting.stripFormatting(message.string)?.let { Plugins.line(it, ChatLine.parse(it)) }
        }
        val line = dm(message)
        if (line == null) {
            ChatPeek.add(message)
            if (!Parley.active()) return
            val text = ChatFormatting.stripFormatting(message.string) ?: return
            if (restored(tag)) return
            for (tab in channelTabs()) {
                val c = tab.channel!!
                if (!c.shown() || !c.owns(text)) continue
                if (!(tab === selected && isChatOpen)) tab.unread++
                if (!c.news(text)) return
            }
            if (Ads.channel() && Ads.isAd(text)) {
                if (!(ads === selected && isChatOpen)) ads.unread++
                return
            }
            if (serverOn() && !isPlayer(text) && !(server === selected && isChatOpen)) server.unread++
            for (tab in here()) {
                if (!tab.regex!!.containsMatchIn(text) || (tab === selected && isChatOpen)) continue
                if (!isOwn(tab, text)) tab.unread++
            }
            if (!(isChatOpen && selected() == null) && globalNews(text)) globalUnread++
            return
        }
        // A line a chat-history mod (Chat Patches) put back after a restart: already read, and already in
        // the tab's history from our own file, so it's neither news nor a new line to keep
        if (restored(tag)) return
        val tab = tab(line.username!!)
        partner = tab.name
        // the echo of a DM sent from its tab: in place of the greyed one
        if (line.type == ChatLine.Type.SENT) {
            val i = pending.indexOfFirst { it.tab.equals(tab.name, ignoreCase = true) && it.text.trim() == line.message?.trim() }
                .takeIf { it >= 0 } ?: pending.indexOfFirst { it.tab.equals(tab.name, ignoreCase = true) }
            if (i >= 0) {
                pending.removeAt(i)
                pendingVersion++
            }
        }
        tab.messages.addLast(Stored(message, addedTime, tag))
        if (tab.messages.size > KEPT) tab.messages.removeFirst()
        History.save(tab.name, Game.toJson(message))
        DmFeed.add(tab.name, message)
        // what you sent yourself isn't news
        if (line.type == ChatLine.Type.SENT) return
        // read as it comes, when the chat is open on its tab
        val seen = tab === selected && filtering()
        if (!seen) tab.unread++
        if (!seen) DmAlerts.received(tab.name, line.message!!, isFavorite(tab))
        Plugins.dm(tab.name, line.message!!)
    }

    /** Chat Patches tags the lines it restores from its chat log with this log tag. */
    internal fun restored(tag: GuiMessageTag?): Boolean = tag != null && tag.logTag() == "Restored"

    private fun tab(name: String): Tab = tabs().firstOrNull { it.name.equals(name, ignoreCase = true) } ?: open(name)

    /** A new tab, its earlier conversation brought back from the file. */
    private fun open(name: String): Tab {
        val tab = Tab(name)
        tabs += tab
        History.setOpen(name, true)
        // asked before anything new is saved to it, so it holds only what came before
        History.history(name, KEPT) { rows ->
            val now = Minecraft.getInstance().gui.guiTicks
            val earlier = rows.mapNotNull { row ->
                // null for a line this version can't read
                Game.fromJson(row.json)?.let { Stored(it, now, null, row.time) }
            }
            tab.messages.addAll(0, earlier)
            while (tab.messages.size > KEPT) tab.messages.removeFirst()
            if (tab === selected && filtering()) refresh()
        }
        return tab
    }

    /** Another account: its tabs come from its own file. */
    internal fun reset() {
        tabs.clear()
        selected = null
        globalUnread = 0
        customs.forEach { it.unread = 0 }
        ads.unread = 0
        server.unread = 0
        channelTabs().forEach { it.unread = 0 }
        if (isChatOpen) refresh()
    }

    /** The tabs the account had open, back as they were. */
    internal fun restore(names: List<String>) {
        for (name in names) tab(name)
    }

    /** Favorites first, then whoever DMed or was DMed, in that order. */
    @JvmStatic
    fun tabs(): List<Tab> {
        // favorites are there from the start, even before they DM
        for (name in Parley.config.favorites) {
            if (tabs.none { it.name.equals(name, ignoreCase = true) }) open(name)
        }
        tabs.sortBy { !isFavorite(it) }
        return tabs
    }

    /** The name given to the player's tab, if any. */
    fun nick(name: String): String? = Parley.config.nicks[name.lowercase()]

    /** What the tab shows: its nick, or the player's name. */
    fun label(tab: Tab): String = nick(tab.name) ?: tab.name

    /** Names the player, in their tab and the members list; blank takes the name away. Saved in the config. */
    fun setNick(name: String, nick: String) {
        val key = name.lowercase()
        if (nick.isBlank()) Parley.config.nicks -= key else Parley.config.nicks[key] = nick.trim()
        Parley.config.save()
    }

    /** Whether the player is in the server's player list, as Tab shows it. */
    fun isOnline(name: String): Boolean =
        Minecraft.getInstance().connection?.onlinePlayers?.any { it.profile.name.equals(name, ignoreCase = true) } == true

    /** Opens the player's tab, a new one if needed, and shows it. */
    fun message(name: String) = select(tab(name))

    /** The open player tab of that name, if any. */
    fun playerTab(name: String): Tab? = tabs.firstOrNull { it.name.equals(name, ignoreCase = true) }

    fun isFavorite(name: String): Boolean = Parley.config.favorites.any { it.equals(name, ignoreCase = true) }

    /** Pins the player, or unpins them, tab or not; saved in the config. */
    fun toggleFavorite(name: String) {
        val favorites = Parley.config.favorites
        if (!favorites.removeIf { it.equals(name, ignoreCase = true) }) favorites += name
        Parley.config.save()
    }

    fun isFavorite(tab: Tab): Boolean = Parley.config.favorites.any { it.equals(tab.name, ignoreCase = true) }

    /** Pins the tab's player, or unpins them; saved in the config. */
    fun toggleFavorite(tab: Tab) {
        val favorites = Parley.config.favorites
        if (!favorites.removeIf { it.equals(tab.name, ignoreCase = true) }) favorites += tab.name
        Parley.config.save()
    }

    /** The tab open, null for all chat; always null while not connected. */
    @JvmStatic
    fun selected(): Tab? = selected?.takeIf { Parley.active() && isHere(it) }

    /**
     * Opens a tab, null for global; Global and the custom tabs switch the server's chat channel to theirs, every
     * time, even onto the tab already open: the server's channel may have changed since (a /command, a new server).
     */
    fun select(tab: Tab?) {
        selected = tab
        read(tab)
        switchChannel(tab)
        refresh()
    }

    /** When the mod last sent a channel switch, whose "Enabled … Chat." answer stays out of the chat. */
    private var switchedAt = 0L
    private var switchSent = ""
    private const val SWITCH_ANSWER_MS = 5_000L

    /** Switch commands the server we are on refused, not sent again until another server: each one is a new level. */
    private val refusedHere = HashSet<String>()
    private var refusedOn: Any? = null

    private fun switchChannel(tab: Tab?) {
        if (!Parley.active() || tab?.isCustom == false) return
        val command = (if (tab == null) Parley.config.globalSwitch else tab.custom!!.switch).trim().removePrefix("/")
        if (command.isEmpty()) return
        val mc = Minecraft.getInstance()
        val connection = mc.player?.connection ?: return
        if (refusedOn !== mc.level) {
            refusedOn = mc.level
            refusedHere.clear()
        }
        if (command.substringBefore(' ').lowercase() in refusedHere) return
        Game.sendCommand(command)
        switchedAt = System.currentTimeMillis()
        switchSent = command.substringBefore(' ').lowercase()
    }

    /**
     * The server's answer to a channel switch the mod sent, hidden once; a refusal (a server without the channel:
     * no /global in the Nether) is remembered for this server. What they look like is the server's preset's.
     */
    @JvmStatic
    fun hidesSwitchAnswer(text: String): Boolean {
        if (System.currentTimeMillis() - switchedAt > SWITCH_ANSWER_MS) return false
        val profile = Parley.profile()
        val refused = profile.switchRefused(text)
        if (refused != null) {
            if (refused.lowercase() != switchSent) return false
            refusedHere += switchSent
        } else if (!profile.isSwitchAnswer(text)) {
            return false
        }
        switchedAt = 0L
        return true
    }

    /** Whether the tab's unread count stands out, in yellow: the config's own tabs each say, players unless muted; null for Global. */
    fun badge(tab: Tab?): Boolean = if (tab == null) {
        Parley.config.globalBadge
    } else if (tab.urgent) {
        true
    } else if (tab === server) {
        Parley.config.serverBadge
    } else if (tab === ads) {
        Parley.config.spamBadge
    } else if (tab.channel != null) {
        tab.channel.badge()
    } else tab.custom?.badge ?: !isMuted(tab.name)

    fun isMuted(name: String): Boolean = Parley.config.muted.any { it.equals(name, ignoreCase = true) }

    /** The player muted or not; saved in the config. */
    fun toggleMute(name: String) {
        val muted = Parley.config.muted
        if (!muted.removeIf { it.equals(name, ignoreCase = true) }) muted += name.lowercase()
        Parley.config.save()
    }

    /** Whether the tab is another mod's channel. */
    fun isChannel(tab: Tab?): Boolean = tab?.channel != null

    /** The channel's right-click menu, for another mod's channel. */
    fun channelMenu(tab: Tab) = tab.channel?.menu().orEmpty()

    /** Global, the config's tabs, then the players': as Ctrl+1-9 and Ctrl+Tab go through them. */
    fun order(): List<Tab?> = listOf<Tab?>(null) + channels() + tabs()

    /** Favorites stay, and the config's tabs. */
    fun close(tab: Tab) {
        if (tab.isCustom || isFavorite(tab)) return
        tabs -= tab
        // its conversation stays in the file, back when the tab opens again
        History.setOpen(tab.name, false)
        if (selected === tab) select(null)
    }

    /** The next tab, or the one before: Global, Local, then the players. */
    @JvmStatic
    fun cycle(by: Int) {
        val all = order()
        select(all[Math.floorMod(all.indexOf(selected()) + by, all.size)])
    }

    /** The nth tab, counted from 1: Global, Local, then the players. False if there's none. */
    @JvmStatic
    fun jump(n: Int): Boolean {
        val all = order()
        if (n < 1 || n > all.size) return false
        select(all[n - 1])
        return true
    }

    /** Whether the chat shows one conversation only: a tab is open, and so is the chat. */
    @JvmStatic
    fun filtering(): Boolean = isChatOpen && selected() != null

    /** Whether the chat shows this message now: DMs in their tab, the rest everywhere else. */
    @JvmStatic
    fun shows(message: Component): Boolean {
        val line = dm(message)
        val text = ChatFormatting.stripFormatting(message.string) ?: ""
        val ad = line == null && Ads.channel() && Ads.isAd(text)
        if (!filtering()) return line == null && !ad && !channelOnly(text)
        val tab = selected!!
        if (tab === ads) return ad
        tab.channel?.let { return line == null && it.owns(text) }
        if (channelOnly(text)) return false
        if (tab === server) return line == null && !isPlayer(text)
        if (tab.isCustom) return line == null && !ad && tab.regex!!.containsMatchIn(text)
        return line != null && tab.name.equals(line.username, ignoreCase = true)
    }

    /**
     * The channel a line of Global's or the compact chat's is from, formatting stripped: one of the config's here
     * (Local) or another mod's shown (Arena's news); null for none.
     */
    fun channelOf(text: String): Tab? =
        here().firstOrNull { it.regex!!.containsMatchIn(text) } ?: channelTabs().firstOrNull { val c = it.channel!!; c.shown() && c.owns(text) }

    /** A channel's color, see [ChannelColors]; null for Global, Server and Spam unless the settings give them one. */
    fun color(tab: Tab?): Int? = when {
        tab == null -> ChannelColors.named(Parley.config.globalColor)
        tab === server -> ChannelColors.named(Parley.config.serverColor)
        tab === ads -> ChannelColors.named(Parley.config.spamColor)
        tab.channel != null -> tab.channel.color()
        tab in customs -> ChannelColors.of(tab.custom!!.color, customs.indexOf(tab))
        else -> null
    }

    /** How many characters of the line, formatting stripped, are the channel's tag at its start ("[L] "), to leave out. */
    fun tagLength(tab: Tab, text: String): Int = tab.regex?.find(text)?.range?.takeIf { it.first == 0 }?.let { it.last + 1 } ?: 0

    /** Whether a line, formatting stripped, is one of the channels' here (Local's), so not Global's. */
    fun inChannel(text: String): Boolean = here().any { it.regex?.containsMatchIn(text) == true }

    /** A line in # Server wants you: its badge red until read, unless it is open and so read already. */
    fun urgent() {
        if (serverOn() && !(server === selected && isChatOpen)) server.urgent = true
    }

    /** Whether a line, formatting stripped, is a player's chat, not the server's own. */
    private fun isPlayer(text: String): Boolean = ServerSenders.isPlayer(ChatLine.parse(text))

    /**
     * Whether a line, formatting stripped, is the channel's: [tab] null for Global; never a player's tab.
     * [isPlayer] for a player's chat; [isReply] for a server line answering a command just sent, which stays
     * in Global as well as in Server, so the answer is where it was asked.
     */
    fun belongs(text: String, isDm: Boolean, isPlayer: Boolean, isReply: Boolean, tab: Tab?): Boolean {
        // hidden or in their channel, ads are out of the others
        val ad = !isDm && Ads.isAd(text)
        tab?.channel?.let { return !isDm && it.owns(text) }
        if (!isDm && channelOnly(text)) return false
        return when {
            // a channel's lines (Local's "[L] ") are in that channel, not here
            tab == null -> !isDm && !ad && (isPlayer || isReply || !serverOn()) && !inChannel(text)
            tab === server -> !isDm && !isPlayer
            tab === ads -> ad
            tab.isCustom -> !isDm && !ad && tab.regex!!.containsMatchIn(text)
            else -> false
        }
    }

    /** Whether a line of the other chat belongs in the peek over the tabs: not when the open tab shows it already. */
    fun peeks(message: Component): Boolean {
        val tab = selected() ?: return true
        val text = ChatFormatting.stripFormatting(message.string) ?: ""
        if (Ads.channel() && Ads.isAd(text)) return false
        tab.channel?.let { return !it.owns(text) }
        if (!tab.isCustom || tab === ads || tab === server) return true
        return !tab.regex!!.containsMatchIn(text)
    }

    /** The chat opened or closed: it shows the open tab, or everything again. */
    @JvmStatic
    fun chatOpen(open: Boolean) {
        val was = filtering()
        isChatOpen = open
        // what came while it was closed is read now, on the channel it opens on
        if (open) read(selected())
        if (!open) {
            PopupMenu.close()
            ChatTabBar.letGo()
        }
        if (was != filtering()) refresh()
    }

    private fun refresh() = Minecraft.getInstance().gui.chat.rescaleChat()
}
