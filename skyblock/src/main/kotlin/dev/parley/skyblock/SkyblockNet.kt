package dev.parley.skyblock

import dev.parley.Parley
import dev.parley.ParleyConfig
import dev.parley.ParleyConfig.ChatFilter
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.minecraft.client.Minecraft

/** skyblock.net in Parley: how its chat looks ([SkyblockProfile]), which of its servers we are on, Parley's settings as it wants them. */
object SkyblockNet : ClientModInitializer {
    /** skyblock.net's servers we can tell apart, by the player lists api.skyblock.net publishes. */
    val lists = PlayerLists("https://api.skyblock.net/gamemode/{server}", listOf("economy", "skyblock", "mobarena"))

    /** Which of the network's servers we are on: economy, skyblock or mobarena; null for another, or while unknown. */
    fun subServer(): String? = lists.current

    /** Whether we are connected to skyblock.net. */
    fun onNetwork(): Boolean = Minecraft.getInstance().currentServer?.ip?.lowercase()?.let(SkyblockProfile::matches) == true

    override fun onInitializeClient() {
        // Parley starts in no set order with this: its config is read once all have
        ClientLifecycleEvents.CLIENT_STARTED.register { register() }
        ClientTickEvents.END_CLIENT_TICK.register { mc -> lists.tick(mc, mc.level != null && onNetwork()) }
    }

    private fun register() {
        Parley.register(SkyblockProfile)
        Parley.defaults = ::defaults
        // a first start, with nothing to take over: skyblock.net's filters and Local
        if (Parley.config.created) {
            val d = defaults()
            Parley.config.chatFilters = d.chatFilters
            Parley.config.chatTabs = d.chatTabs
            Parley.config.globalSwitch = d.globalSwitch
            Parley.config.save()
            Parley.reload()
        }
    }

    /** Parley's settings as skyblock.net wants them: its spam filtered, Local chat, /global for Global. */
    fun defaults(): ParleyConfig = ParleyConfig().apply {
        globalSwitch = "global"
        replacements = arrayListOf("""\b[Ll]ex\b => Lexi""")
        chatTabs = arrayListOf(ParleyConfig.ChatTab("Local", "L", true, """^\[L\] """, "local", true, "skyblock, economy"))
        chatFilters = arrayListOf(
            ChatFilter("Votes", true, """^\[Vote\] \S+ (voted at |was .*lucky and received )"""),
            ChatFilter(
                "Raffle",
                true,
                """^(\[SBRaffle\] (?!You )|\[Skyblock\] (Enter the (SB|Skyblock) Raffle|Purchase .*[Rr]affle [Tt]icket))""",
            ),
            ChatFilter("Island welcome", true, """^=+ Welcome to \S+'s Island =+$"""),
            ChatFilter("Mob Arena", true, """^\[MobArena\] \S+ arena (is starting in \d+ mins?|has begun|has now ended)! /mobarena$"""),
            ChatFilter("SkyWars", true, """^\[SkyWars\] """),
        )
    }
}
