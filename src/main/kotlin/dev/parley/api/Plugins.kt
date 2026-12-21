package dev.parley.api

import dev.pane.PopupMenu
import dev.parley.Parley
import dev.parley.chat.ChatFilters
import dev.parley.chat.ChatLine
import net.fabricmc.loader.api.FabricLoader

/**
 * The [ParleyApi] as Parley implements it, what plugins and scripts registered through it, and the plugins started.
 * Finding plugins is the one place the loader is asked: the `parley` entrypoint of each mod.
 */
internal object Plugins : ParleyApi {
    /** Other mods' server chats, after the presets. */
    private val profiles = ArrayList<ServerProfile>()

    /** Channels plugins and scripts add, after the config's own. */
    val channels = ArrayList<Channel>()

    private val playerMenus = ArrayList<(String) -> List<MenuItem>>()
    private val serverMenus = ArrayList<() -> List<MenuItem>>()
    private val ownLines = ArrayList<(String) -> Boolean>()
    private val lineListeners = ArrayList<(LineEvent) -> Unit>()
    private val dmListeners = ArrayList<(String, String) -> Unit>()
    private val sentListeners = ArrayList<() -> Unit>()
    private val tabHiders = ArrayList<() -> Boolean>()

    /** The mods whose plugin was found: their name, and whether it started. */
    val started = ArrayList<Pair<String, Boolean>>()

    /** Starts every plugin; one that fails is logged and skipped. */
    fun start() {
        for (container in FabricLoader.getInstance().getEntrypointContainers("parley", ParleyPlugin::class.java)) {
            val ok = runCatching { container.entrypoint.onParley(this) }
                .onFailure { Parley.LOG.error("The plugin of {} failed to start", container.provider.metadata.id, it) }
                .isSuccess
            started += container.provider.metadata.name to ok
        }
    }

    // ---- what plugins register

    override fun profile(profile: ServerProfile) {
        profiles += profile
    }

    override fun channel(channel: Channel) {
        channels += channel
    }

    override fun playerMenu(items: (String) -> List<MenuItem>) {
        playerMenus += items
    }

    override fun serverMenu(items: () -> List<MenuItem>) {
        serverMenus += items
    }

    override fun ownLines(owns: (String) -> Boolean) {
        ownLines += owns
    }

    override fun hideLines(pattern: Regex) {
        ChatFilters.plugins += pattern.toPattern()
    }

    override fun onLine(listener: (LineEvent) -> Unit) {
        lineListeners += listener
    }

    override fun onDm(listener: (String, String) -> Unit) {
        dmListeners += listener
    }

    override fun onSent(listener: () -> Unit) {
        sentListeners += listener
    }

    override fun hideTabList(hides: () -> Boolean) {
        tabHiders += hides
    }

    // ---- what Parley asks of them

    /** The plugin's profile for a server by its [address], lowercased. */
    fun profile(address: String): ServerProfile? = profiles.firstOrNull { it.matches(address) }

    /** Items for a player's right-click menu, wherever it opens. */
    fun playerItems(name: String): List<PopupMenu.Item> = playerMenus.flatMap { m -> m(name).map(::item) }

    /** Items for # Server's right-click menu. */
    fun serverItems(): List<PopupMenu.Item> = serverMenus.flatMap { m -> m().map(::item) }

    /** Whether a line, formatting stripped, is a plugin's own: no player's whatever it looks like. */
    fun owns(text: String): Boolean = ownLines.any { it(text) }

    /** Whether a plugin shows something else on the player list's key. */
    @JvmStatic
    fun hidesTabList(): Boolean = tabHiders.any { it() }

    /** You sent a chat message (not a command). */
    @JvmStatic
    fun sent() = notify(sentListeners) { it() }

    /** A DM came in from [from]. */
    fun dm(from: String, message: String) = notify(dmListeners) { it(from, message) }

    /** A new line, to the plugins listening. */
    fun line(text: String, chat: ChatLine?) {
        if (lineListeners.isEmpty()) return
        val event = LineEvent(text, chat)
        notify(lineListeners) { it(event) }
    }

    /** A listener that throws is logged and skipped, not let into the chat. */
    private fun <T> notify(listeners: List<T>, call: (T) -> Unit) {
        for (l in listeners.toList()) runCatching { call(l) }.onFailure { Parley.LOG.warn("A plugin's listener failed", it) }
    }

    private fun item(i: MenuItem) = PopupMenu.Item(i.label, i.icon, checked = i.checked, danger = i.danger) { i.action() }
}
