package dev.parley.api

import dev.pane.PopupMenu
import dev.parley.Channel
import dev.parley.Parley
import dev.parley.ServerProfile
import dev.parley.chat.ChatFilters
import dev.parley.chat.ChatLine
import net.fabricmc.loader.api.FabricLoader

/**
 * The [ParleyApi] as Parley implements it, and the plugins started with it. Finding plugins is the one place the
 * loader is asked: the `parley` entrypoint of each mod.
 */
internal object Plugins : ParleyApi {
    private val lines = ArrayList<(LineEvent) -> Unit>()

    /** Starts every plugin; one that fails is logged and skipped. */
    fun start() {
        for (container in FabricLoader.getInstance().getEntrypointContainers("parley", ParleyPlugin::class.java)) {
            runCatching { container.entrypoint.onParley(this) }
                .onFailure { Parley.LOG.error("The plugin of {} failed to start", container.provider.metadata.id, it) }
        }
    }

    @Suppress("DEPRECATION")
    override fun profile(profile: ServerProfile) = Parley.register(profile)

    @Suppress("DEPRECATION")
    override fun channel(channel: Channel) {
        Parley.channels += channel
    }

    @Suppress("DEPRECATION")
    override fun playerMenu(items: (String) -> List<MenuItem>) {
        Parley.playerMenu += { name -> items(name).map(::item) }
    }

    @Suppress("DEPRECATION")
    override fun serverMenu(items: () -> List<MenuItem>) {
        Parley.serverMenu += { items().map(::item) }
    }

    @Suppress("DEPRECATION")
    override fun ownLines(owns: (String) -> Boolean) {
        Parley.ownLines += owns
    }

    override fun hideLines(pattern: Regex) {
        ChatFilters.plugins += pattern.toPattern()
    }

    override fun onLine(listener: (LineEvent) -> Unit) {
        lines += listener
    }

    @Suppress("DEPRECATION")
    override fun onDm(listener: (String, String) -> Unit) {
        Parley.dmListeners += listener
    }

    @Suppress("DEPRECATION")
    override fun onSent(listener: () -> Unit) {
        Parley.sentListeners += listener
    }

    @Suppress("DEPRECATION")
    override fun hideTabList(hides: () -> Boolean) {
        val before = Parley.hidesTabList
        Parley.hidesTabList = { before() || hides() }
    }

    /** A new line, to the plugins listening; one that throws is logged, not let into the chat. */
    fun line(text: String, chat: ChatLine?) {
        if (lines.isEmpty()) return
        val event = LineEvent(text, chat)
        for (l in lines) runCatching { l(event) }.onFailure { Parley.LOG.warn("A plugin's line listener failed", it) }
    }

    private fun item(i: MenuItem) = PopupMenu.Item(i.label, i.icon, danger = i.danger) { i.action() }
}
