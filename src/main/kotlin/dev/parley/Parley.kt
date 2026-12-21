package dev.parley

import dev.pane.Input
import dev.pane.PopupMenu
import dev.parley.api.Plugins
import dev.parley.api.ServerProfile
import dev.parley.chat.ActionBarLines
import dev.parley.chat.ChatFilters
import dev.parley.chat.ChatHistory
import dev.parley.chat.ChatLine
import dev.parley.chat.DmAlerts
import dev.parley.chat.DmTabs
import dev.parley.chat.History
import dev.parley.chat.Players
import dev.parley.chat.Replacements
import dev.parley.chat.Speakers
import dev.parley.compat.Game
import dev.parley.compat.ParleySettings
import dev.parley.script.Scripts
import dev.parley.server.Presets
import dev.parley.server.VanillaProfile
import dev.parley.ui.ChatApp
import dev.parley.ui.ChatFrame
import dev.parley.ui.ChatTabBar
import dev.parley.ui.DmFeed
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Parley: the chat as a chat app. Tabs for DMs and channels, filters, spam, history, alerts, nicknames and notes,
 * the members list. Works on any server with vanilla's chat; a server's own is a preset file ([Presets]), or a
 * [ServerProfile] a plugin registers. Plugins add channels, menu items and listeners through [dev.parley.api.ParleyApi].
 */
object Parley : ClientModInitializer {
    @JvmField
    val LOG: Logger = LoggerFactory.getLogger("parley")

    private val loader get() = FabricLoader.getInstance()

    val config: ParleyConfig by lazy { ParleyConfig.load(loader.configDir.resolve("parley.json")) }

    /** The game folder's parley/: what is kept across accounts. Per account, see [accountDir]. */
    val dataRoot: Path by lazy {
        val root = loader.gameDir.resolve("parley")
        Files.createDirectories(root)
        root
    }

    // ---- the server and its chat

    /** The chat of the server we are on: a preset's ([Presets]), a plugin's, else vanilla's. */
    fun profile(): ServerProfile {
        val address = Minecraft.getInstance().currentServer?.ip?.lowercase() ?: return VanillaProfile
        return Presets.all.firstOrNull { it.matches(address) } ?: Plugins.profile(address) ?: VanillaProfile
    }

    /** The settings' defaults, which reset puts back: the server presets' channels and filters. */
    fun defaults(): ParleyConfig = Presets.defaults()

    /** Parley's settings, a screen of its own whatever other mods are there: from the chat's gear, Mod Menu, /parley. */
    fun settings(parent: Screen?): Screen = ParleySettings.create(parent)

    /** /parley was typed: the settings open next tick, once the chat it was typed in has closed. */
    private var openSettings = false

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
        PopupMenu.gameLook = ChatFrame::inGame
        Plugins.start()
        Scripts.reload()
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(
                ClientCommandManager.literal("parley").executes {
                    openSettings = true
                    1
                }.then(
                    ClientCommandManager.literal("reload").executes {
                        Scripts.reload()
                        it.source.sendFeedback(Component.literal(PREFIX + "Scripts read again: " + Scripts.errors.size + " failed"))
                        1
                    },
                ),
            )
        }
        ChatApp.register()
        ChatHistory.register()
        DmAlerts.register()
        ClientPlayConnectionEvents.JOIN.register { _, _, _ ->
            ChatApp.session = System.currentTimeMillis()
            DmTabs.connected()
        }
        Game.hud("dm_feed", DmFeed::render)
        Game.hud("compact_chat", ChatApp::renderHud)
        Game.hud("dm_widget", ChatTabBar::renderHud)
        ClientTickEvents.END_CLIENT_TICK.register { mc ->
            mc.player?.let { account = it.uuid.toString() }
            if (openSettings) {
                openSettings = false
                Input.open(settings(null))
            }
            History.tick()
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
    internal fun isOwnLine(text: String): Boolean = text.startsWith(PREFIX) || Plugins.owns(text)

    /** What Parley's own lines in the chat start with. */
    const val PREFIX = "[Parley] "

    /** Parses with the server's profile; another mod's own lines are no one's. */
    fun parse(text: String): ChatLine? = if (isOwnLine(text)) null else profile().parse(text)
}
