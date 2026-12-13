package dev.parley

import dev.pane.PopupMenu
import dev.parley.chat.ActionBarLines
import dev.parley.chat.ChatFilters
import dev.parley.chat.ChatHistory
import dev.parley.chat.Speakers
import dev.parley.chat.ChatLine
import dev.parley.chat.DmAlerts
import dev.parley.chat.DmHistory
import dev.parley.chat.DmTabs
import dev.parley.chat.Players
import dev.parley.chat.Replacements
import dev.parley.compat.ParleySettings
import dev.parley.server.Presets
import dev.parley.ui.ChatApp
import dev.parley.ui.ChatTabBar
import dev.parley.ui.DmFeed
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Parley: the chat as a chat app. Tabs for DMs and channels, filters, spam, history, alerts, nicknames and notes,
 * the members list. Works on any server with vanilla's chat; a server's own is a preset file ([Presets]), or a
 * [ServerProfile] a mod registers. A mod can add [Channel]s, player menu items and listeners through this object.
 */
object Parley : ClientModInitializer {
    @JvmField
    val LOG: Logger = LoggerFactory.getLogger("parley")

    private val loader get() = FabricLoader.getInstance()

    /** Loaded on first use, so that a mod taking it over is read before that mod rewrites its own config. */
    val config: ParleyConfig by lazy {
        ParleyConfig.load(loader.configDir.resolve("parley.json"), loader.configDir.resolve("skynet.json"))
    }

    /** The game folder's parley/: what is kept across accounts. Per account, see [accountDir]. */
    val dataRoot: Path by lazy {
        val root = loader.gameDir.resolve("parley")
        Files.createDirectories(root)
        takeOver(loader.gameDir.resolve("skynet"), root)
        root
    }

    // ---- the API

    private val profiles = ArrayList<ServerProfile>()

    /** A server's chat, used while connected to an address it [ServerProfile.matches]. */
    fun register(profile: ServerProfile) {
        profiles += profile
    }

    /** The chat of the server we are on: a preset's ([Presets]), a registered profile's, else vanilla's. */
    fun profile(): ServerProfile {
        val address = Minecraft.getInstance().currentServer?.ip?.lowercase() ?: return VanillaProfile
        return Presets.all.firstOrNull { it.matches(address) } ?: profiles.firstOrNull { it.matches(address) } ?: VanillaProfile
    }

    /** Channels other mods add, after the config's own. */
    val channels = ArrayList<Channel>()

    /** Items another mod adds to a player's right-click menu, wherever it opens. */
    val playerMenu = ArrayList<(String) -> List<PopupMenu.Item>>()

    /** Items another mod adds to # Server's right-click menu. */
    val serverMenu = ArrayList<() -> List<PopupMenu.Item>>()

    /** Called with who sent a DM, and what, as it comes (not your own). */
    val dmListeners = ArrayList<(String, String) -> Unit>()

    /** Called when you send a chat message (not a command) from the chat. */
    val sentListeners = ArrayList<() -> Unit>()

    /** The settings' defaults, which reset puts back: the server presets' channels and filters. */
    fun defaults(): ParleyConfig = Presets.defaults()

    /** Parley's settings screen, from Mod Menu and the chat: another mod may show them among its own (a hub). */
    var settings: (Screen?) -> Screen = ParleySettings::create

    /** While true, the player list (Tab) isn't drawn: another mod shows something else on its key. */
    var hidesTabList: () -> Boolean = { false }

    /** Whether a line, formatting stripped, is no player's whatever it looks like: another mod's own ("[Skynet] …"). */
    val ownLines = ArrayList<(String) -> Boolean>()

    /** In a world, on a server or not: where the chat app, its tabs and DMs work. */
    @JvmStatic
    fun active(): Boolean = Minecraft.getInstance().connection != null

    // ---- the account

    /** UUID of the current (or last) account, null before the first login. */
    var account: String? = null
        private set

    /** The account's own folder, parley/<uuid>/. */
    fun accountDir(): Path {
        val dir = dataRoot.resolve(account!!)
        try {
            Files.createDirectories(dir)
        } catch (e: IOException) {
            LOG.error("Could not create {}", dir, e)
        }
        return dir
    }

    /** What is made from the config (filters, action bar lines, replacements, tabs) made again: after changing it. */
    fun reload() {
        val c = config
        ChatFilters.reload(c)
        ActionBarLines.reload(c)
        Replacements.reload(c)
        DmTabs.reload(c)
    }

    override fun onInitializeClient() {
        // the mods' presets are all there at this point: their jars are, whatever order mods start in
        Presets.load()
        reload()
        // a first start, with nothing to take over: the presets' channels and filters
        if (config.created && Presets.hasDefaults()) {
            val d = defaults()
            config.chatFilters = d.chatFilters
            config.chatTabs = d.chatTabs
            config.globalSwitch = d.globalSwitch
            config.save()
            reload()
        }
        ChatApp.register()
        ChatHistory.register()
        DmAlerts.register()
        ClientPlayConnectionEvents.JOIN.register { _, _, _ ->
            ChatApp.session = System.currentTimeMillis()
            DmTabs.connected()
        }
        HudRenderCallback.EVENT.register(DmFeed::render)
        HudRenderCallback.EVENT.register(ChatApp::renderHud)
        HudRenderCallback.EVENT.register(ChatTabBar::renderHud)
        ClientTickEvents.END_CLIENT_TICK.register { mc ->
            mc.player?.let { account = it.uuid.toString() }
            DmHistory.tick()
            DmAlerts.tick()
            Players.tick(mc)
            // the preset we are on finds which of its network's servers we are on
            val here = profile()
            for (p in Presets.all) p.lists?.tick(mc, p === here && mc.level != null)
            ChatHistory.tick(System.currentTimeMillis())
            Speakers.tick(System.currentTimeMillis())
        }
        ClientLifecycleEvents.CLIENT_STOPPING.register {
            ChatHistory.saveNow()
            Speakers.save()
        }
    }

    /** Whether a line, formatting stripped, is one Parley must not take for a player's. */
    internal fun isOwnLine(text: String): Boolean = text.startsWith(PREFIX) || ownLines.any { it(text) }

    /** What Parley's own lines in the chat start with. */
    const val PREFIX = "[Parley] "

    /** Parses with the server's profile; another mod's own lines are no one's. */
    fun parse(text: String): ChatLine? = if (isOwnLine(text)) null else profile().parse(text)

    /** What Skynet kept before Parley was a mod of its own: copied over once, the originals left. */
    private fun takeOver(from: Path, to: Path) {
        if (!Files.isDirectory(from)) return
        runCatching {
            for (name in listOf("ads.json", "players.json")) {
                val src = from.resolve(name)
                val dst = to.resolve(name)
                if (Files.exists(src) && !Files.exists(dst)) Files.copy(src, dst)
            }
            Files.list(from).use { dirs ->
                for (dir in dirs) {
                    if (!Files.isDirectory(dir) || !UUID.matches(dir.fileName.toString())) continue
                    Files.list(dir).use { files ->
                        for (f in files) {
                            val name = f.fileName.toString()
                            if (!(name.startsWith("dms.db") || name.startsWith("chat"))) continue
                            val dst = to.resolve(dir.fileName.toString()).resolve(name)
                            if (Files.exists(dst)) continue
                            Files.createDirectories(dst.parent)
                            Files.copy(f, dst)
                        }
                    }
                }
            }
        }.onFailure { LOG.warn("Could not take over Skynet's chat data: {}", it.toString()) }
    }

    private val UUID = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
}
