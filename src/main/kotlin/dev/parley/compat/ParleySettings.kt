package dev.parley.compat

import dev.parley.Parley
import dev.parley.ParleyConfig
import dev.parley.chat.ChatFilters
import dev.parley.chat.Replacements
import dev.parley.ui.ChannelColors
import me.shedaniel.clothconfig2.api.AbstractConfigListEntry
import me.shedaniel.clothconfig2.api.ConfigBuilder
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder
import me.shedaniel.clothconfig2.gui.entries.MultiElementListEntry
import me.shedaniel.clothconfig2.gui.entries.NestedListListEntry
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import java.util.Optional

/**
 * Parley's settings, built with Cloth Config: a screen of their own (Mod Menu), or categories in another mod's
 * screen ([addTo], then [save] when it saves). Only loaded when Cloth Config is installed.
 */
object ParleySettings {
    fun available(): Boolean = FabricLoader.getInstance().isModLoaded("cloth-config")

    private fun text(s: String): Component = Component.literal(s)

    private fun error(why: String?): Optional<Component> = Optional.ofNullable(why?.let(::text))

    private fun adsName(v: Enum<*>): Component = text(
        when (v as ParleyConfig.AdsMode) {
            ParleyConfig.AdsMode.CHANNEL -> "Own channel"
            ParleyConfig.AdsMode.HIDE -> "Hidden"
            ParleyConfig.AdsMode.OFF -> "Left in chat"
        },
    )

    private fun whose(v: Enum<*>): Component = text(
        when (v as ParleyConfig.DmAlerts) {
            ParleyConfig.DmAlerts.EVERYONE -> "Everyone"
            ParleyConfig.DmAlerts.FAVORITES -> "Favorites only"
            ParleyConfig.DmAlerts.NOBODY -> "Nobody"
        },
    )

    /** A filter's own entries; edits a copy, put in the config on saving. */
    private fun filterCell(e: ConfigEntryBuilder, f: ParleyConfig.ChatFilter): MultiElementListEntry<ParleyConfig.ChatFilter> {
        val entries = listOf<AbstractConfigListEntry<*>>(
            e.startStrField(text("Name"), f.name).setSaveConsumer { f.name = it.trim() }.build(),
            e.startBooleanToggle(text("Hide"), f.enabled).setSaveConsumer { f.enabled = it }.build(),
            e.startStrField(text("Regex"), f.pattern)
                .setTooltip(text("^ and $ for the line's start and end, (?i) to ignore case"))
                .setErrorSupplier { error(ChatFilters.invalid(it)) }
                .setSaveConsumer { f.pattern = it }
                .build(),
        )
        return MultiElementListEntry(text(f.name.ifBlank { "Filter" }), f, entries, false)
    }

    /** A custom tab's own entries; edits a copy, put in the config on saving. */
    private fun tabCell(e: ConfigEntryBuilder, t: ParleyConfig.ChatTab): MultiElementListEntry<ParleyConfig.ChatTab> {
        val entries = listOf<AbstractConfigListEntry<*>>(
            e.startStrField(text("Name"), t.name).setSaveConsumer { t.name = it.trim() }.build(),
            e.startStrField(text("Letter"), t.short)
                .setTooltip(text("Shown for it while playing; its name's first letter if empty"))
                .setSaveConsumer { t.short = it.trim().take(2) }
                .build(),
            e.startBooleanToggle(text("Shown"), t.enabled).setSaveConsumer { t.enabled = it }.build(),
            e.startStrField(text("Lines (regex)"), t.pattern)
                .setTooltip(text("The lines it shows, found anywhere in the line, formatting stripped"))
                .setErrorSupplier { error(ChatFilters.invalid(it)) }
                .setSaveConsumer { t.pattern = it }
                .build(),
            e.startStrField(text("Switch with"), t.switch)
                .setTooltip(text("Sent as /<this> on opening it, so that what is typed in it goes there; empty to send nothing"))
                .setSaveConsumer { t.switch = it.trim().removePrefix("/") }
                .build(),
            e.startStrField(text("Servers"), t.servers)
                .setTooltip(text("Where it is there, comma-separated, as the server names them; empty for every server"))
                .setSaveConsumer { t.servers = it.trim() }
                .build(),
            e.startSelector(text("Color"), ChannelColors.names.toTypedArray(), t.color)
                .setNameProvider { text(ChannelColors.label(it)) }
                .setTooltip(text("The stripe of its lines in the chat while playing, and its # in the sidebar"))
                .setSaveConsumer { t.color = it }
                .build(),
            e.startBooleanToggle(text("Unread badge"), t.badge)
                .setTooltip(text("How many of its lines came while it wasn't open"))
                .setSaveConsumer { t.badge = it }
                .build(),
        )
        return MultiElementListEntry(text(t.name.ifBlank { "Tab" }), t, entries, false)
    }

    /** Its own screen. */
    fun create(parent: Screen?): Screen {
        val builder = ConfigBuilder.create()
            .setParentScreen(parent)
            .setTitle(text("Parley"))
            .setSavingRunnable(::save)
        addTo(builder, builder.entryBuilder())
        return builder.build()
    }

    /** The config saved, and what is made from it again. */
    fun save() {
        Parley.config.save()
        Parley.reload()
    }

    /** Its categories: DMs, Chat tabs, Chat filters. */
    fun addTo(builder: ConfigBuilder, e: ConfigEntryBuilder) {
        val c = Parley.config
        val d = Parley.defaults()

        builder.getOrCreateCategory(text("DMs")).apply {
            addEntry(
                e.startEnumSelector(text("Notify for"), ParleyConfig.DmAlerts::class.java, c.dmAlerts)
                    .setDefaultValue(d.dmAlerts)
                    .setEnumNameProvider(::whose)
                    .setTooltip(text("Whose DMs pop up as a toast. Right-click a chat tab to favorite its player, or set it for them alone"))
                    .setSaveConsumer { c.dmAlerts = it }
                    .build(),
            )
            addEntry(
                e.startBooleanToggle(text("Latest DMs in the closed chat"), c.dmOverlay)
                    .setDefaultValue(d.dmOverlay)
                    .setTooltip(text("While the chat is closed, among its lines and fading like them. Open, they stay in their tabs"))
                    .setSaveConsumer { c.dmOverlay = it }
                    .build(),
            )
            addEntry(e.startBooleanToggle(text("Sound"), c.dmSound).setDefaultValue(d.dmSound).setSaveConsumer { c.dmSound = it }.build())
            addEntry(
                e.startEnumSelector(text("Desktop notification for"), ParleyConfig.DmAlerts::class.java, c.dmDesktopFor)
                    .setDefaultValue(d.dmDesktopFor)
                    .setEnumNameProvider(::whose)
                    .setTooltip(text("Also from your system, while the game isn't the focused window. Right-click a chat tab to set it for them alone"))
                    .setSaveConsumer { c.dmDesktopFor = it }
                    .build(),
            )
        }

        builder.getOrCreateCategory(text("Chat look")).apply {
            addEntry(
                e.startBooleanToggle(text("Open chat in a window"), c.chatWindow)
                    .setDefaultValue(d.chatWindow)
                    .setTooltip(text("In the middle of the screen, the game around it, instead of the whole screen"))
                    .setSaveConsumer { c.chatWindow = it }
                    .build(),
            )
            addEntry(
                e.startIntSlider(text("Window width"), c.chatWindowWidth, 40, 100)
                    .setDefaultValue(d.chatWindowWidth)
                    .setTextGetter { text("$it%") }
                    .setTooltip(text("Of the screen's width"))
                    .setSaveConsumer { c.chatWindowWidth = it }
                    .build(),
            )
            addEntry(
                e.startIntSlider(text("Window height"), c.chatWindowHeight, 40, 100)
                    .setDefaultValue(d.chatWindowHeight)
                    .setTextGetter { text("$it%") }
                    .setTooltip(text("Of the screen's height"))
                    .setSaveConsumer { c.chatWindowHeight = it }
                    .build(),
            )
            addEntry(
                e.startIntSlider(text("Text size (open chat)"), c.textSize, 50, 200)
                    .setDefaultValue(d.textSize)
                    .setTextGetter { text("$it%") }
                    .setTooltip(text("The messages in the open chat app, in percent of the game's text"))
                    .setSaveConsumer { c.textSize = it }
                    .build(),
            )
            addEntry(
                e.startIntSlider(text("Text size (while playing)"), c.compactSize, 0, 200)
                    .setDefaultValue(d.compactSize)
                    .setTextGetter { if (it == 0) text("Game's chat scale") else text("$it%") }
                    .setTooltip(text("The compact chat's lines; 0 follows the game's Chat Text Size"))
                    .setSaveConsumer { c.compactSize = it }
                    .build(),
            )
            addEntry(
                e.startIntSlider(text("Width (while playing)"), c.compactWidth, 0, 400)
                    .setDefaultValue(d.compactWidth)
                    .setTextGetter { if (it == 0) text("Game's chat width") else text("$it px") }
                    .setSaveConsumer { c.compactWidth = it }
                    .build(),
            )
            addEntry(
                e.startIntSlider(text("Lines (while playing)"), c.compactLines, 0, 40)
                    .setDefaultValue(d.compactLines)
                    .setTextGetter { if (it == 0) text("Game's chat height") else text("$it") }
                    .setSaveConsumer { c.compactLines = it }
                    .build(),
            )
            addEntry(
                e.startIntSlider(text("Lines stay for"), c.compactSeconds, 2, 60)
                    .setDefaultValue(d.compactSeconds)
                    .setTextGetter { text("${it}s") }
                    .setTooltip(text("How long a line stays in the compact chat before fading"))
                    .setSaveConsumer { c.compactSeconds = it }
                    .build(),
            )
        }

        builder.getOrCreateCategory(text("Chat tabs")).apply {
            addEntry(
                e.startStrField(text("Global switches with"), c.globalSwitch)
                    .setDefaultValue(d.globalSwitch)
                    .setTooltip(text("Sent as /<this> on opening Global, so that what is typed in it goes to everyone; empty to send nothing"))
                    .setSaveConsumer { c.globalSwitch = it.trim().removePrefix("/") }
                    .build(),
            )
            addEntry(
                e.startBooleanToggle(text("Online dot on players' tabs"), c.dmOnlineDots)
                    .setDefaultValue(d.dmOnlineDots)
                    .setTooltip(text("Green while they are in the server's player list (Tab), grey otherwise"))
                    .setSaveConsumer { c.dmOnlineDots = it }
                    .build(),
            )
            addEntry(
                e.startBooleanToggle(text("Chat app"), c.chatApp)
                    .setDefaultValue(d.chatApp)
                    .setTooltip(
                        text("The open chat as Discord shows it: faces, names in their rank's color, times,"),
                        text("messages grouped by who wrote them. Ctrl+F searches. Off: the game's own chat"),
                    )
                    .setSaveConsumer { c.chatApp = it }
                    .build(),
            )
            addEntry(
                e.startBooleanToggle(text("Compact chat while playing"), c.compactChat)
                    .setDefaultValue(d.compactChat)
                    .setTooltip(text("With the chat app: the latest lines with a face for each player, fading as the chat's do"))
                    .setSaveConsumer { c.compactChat = it }
                    .build(),
            )
            addEntry(
                e.startBooleanToggle(text("Server messages in their own channel"), c.serverChannel)
                    .setDefaultValue(d.serverChannel)
                    .setTooltip(
                        text("Lines no player wrote go to # Server, so Global is players' chat."),
                        text("Answers to a command you just sent stay where you are"),
                    )
                    .setSaveConsumer { c.serverChannel = it }
                    .build(),
            )
            addEntry(
                e.startBooleanToggle(text("Keep the chat open after sending"), c.keepChatOpen)
                    .setDefaultValue(d.keepChatOpen)
                    .setTooltip(text("Messages leave it open for the next, as Discord does; commands still close it"))
                    .setSaveConsumer { c.keepChatOpen = it }
                    .build(),
            )
            addEntry(
                e.startBooleanToggle(text("DM widget while playing"), c.dmWidget)
                    .setDefaultValue(d.dmWidget)
                    .setTooltip(text("Bottom left: who sent DMs you haven't read, then your favorites, green while online"))
                    .setSaveConsumer { c.dmWidget = it }
                    .build(),
            )
            addEntry(
                e.startBooleanToggle(text("Members list while chatting"), c.membersList)
                    .setDefaultValue(d.membersList)
                    .setTooltip(text("The players online, on the chat's right while it is open. Click one to message them"))
                    .setSaveConsumer { c.membersList = it }
                    .build(),
            )
            addEntry(
                e.startEnumSelector(text("Spam"), ParleyConfig.AdsMode::class.java, c.ads)
                    .setDefaultValue(d.ads)
                    .setEnumNameProvider(::adsName)
                    .setTooltip(
                        text("Player chat said twice by one player, or three times by anyone, within the hour."),
                        text("Numbers and signs don't count, so a changed price is still the same message"),
                    )
                    .setSaveConsumer { c.ads = it }
                    .build(),
            )
            addEntry(
                e.startBooleanToggle(text("Better player list"), c.betterTabList)
                    .setDefaultValue(d.betterTabList)
                    .setTooltip(
                        text("The player list (Tab): ping in ms, favorites and players you DM first,"),
                        text("their nicks, and how many players are online"),
                    )
                    .setSaveConsumer { c.betterTabList = it }
                    .build(),
            )
            addEntry(
                e.startBooleanToggle(text("Answer DMs with /r"), c.dmReplyWithR)
                    .setDefaultValue(d.dmReplyWithR)
                    .setTooltip(
                        text("In a player's tab, /r instead of /msg while they are who you last talked with"),
                        text("since connecting, where the server has a reply command. Off: always the DM command"),
                    )
                    .setSaveConsumer { c.dmReplyWithR = it }
                    .build(),
            )
            addEntry(
                NestedListListEntry<ParleyConfig.ChatTab, MultiElementListEntry<ParleyConfig.ChatTab>>(
                    text("Custom tabs"),
                    c.chatTabs,
                    true,
                    { Optional.of(arrayOf(text("Tabs between Global and the players': the lines they show, and the channel they switch to."))) },
                    { c.chatTabs = ArrayList(it) },
                    { d.chatTabs },
                    text("Reset"),
                    true,
                    false,
                    { t, _ -> tabCell(e, t?.copy() ?: ParleyConfig.ChatTab("New tab", "", true, "", "", true, "")) },
                ),
            )
        }

        builder.getOrCreateCategory(text("Chat filters")).apply {
            addEntry(
                NestedListListEntry<ParleyConfig.ChatFilter, MultiElementListEntry<ParleyConfig.ChatFilter>>(
                    text("Hidden lines"),
                    c.chatFilters,
                    true,
                    {
                        Optional.of(
                            arrayOf(
                                text("Server lines hidden from the chat, still in the log."),
                                text("+ for a new filter, its regex found anywhere in the line, formatting stripped."),
                            ),
                        )
                    },
                    { c.chatFilters = ArrayList(it) },
                    { d.chatFilters },
                    text("Reset"),
                    true,
                    false,
                    { f, _ -> filterCell(e, f?.copy() ?: ParleyConfig.ChatFilter("New filter", true, "")) },
                ),
            )
            addEntry(
                e.startStrList(text("Action bar lines"), c.actionBarLines)
                    .setDefaultValue(d.actionBarLines)
                    .setTooltip(
                        text("Server lines shown over the hotbar instead of the chat: a regex each."),
                        text("Right-click one in the chat › Show in action bar adds it here"),
                    )
                    .setCellErrorSupplier { error(ChatFilters.invalid(it)) }
                    .setSaveConsumer { c.actionBarLines = ArrayList(it) }
                    .build(),
            )
            addEntry(
                e.startStrList(text("Replacements"), c.replacements)
                    .setDefaultValue(d.replacements)
                    .setTooltip(
                        text("Corrections to what you send, in chat, tabs and /msg:"),
                        text("regex" + Replacements.ARROW + "replacement"),
                    )
                    .setCellErrorSupplier { error(Replacements.invalid(it)) }
                    .setExpanded(true)
                    .setSaveConsumer { c.replacements = ArrayList(it) }
                    .build(),
            )
        }

        builder.getOrCreateCategory(text("Translation")).apply {
            addEntry(
                e.startStrField(text("Local model"), c.translateModel)
                    .setDefaultValue(d.translateModel)
                    .setTooltip(
                        text("An Ollama model on this computer, as \"qwen2.5:3b\": nothing leaves it."),
                        text("Install Ollama, then: ollama pull qwen2.5:3b. Empty: DeepL, on asking only"),
                    )
                    .setSaveConsumer { c.translateModel = it.trim() }
                    .build(),
            )
            addEntry(
                e.startBooleanToggle(text("Translate messages as they come"), c.autoTranslate)
                    .setDefaultValue(d.autoTranslate)
                    .setTooltip(
                        text("With a local model: players' messages in another language than the game's,"),
                        text("translated under them. Who writes what is learned as they talk"),
                    )
                    .setSaveConsumer { c.autoTranslate = it }
                    .build(),
            )
            addEntry(
                e.startStrList(text("Glossary"), c.glossary)
                    .setDefaultValue(d.glossary)
                    .setTooltip(
                        text("Words kept as they are, with what they mean: \"is = island\"."),
                        text("On top of the server's own"),
                    )
                    .setSaveConsumer { c.glossary = ArrayList(it) }
                    .build(),
            )
            addEntry(
                e.startStrField(text("Ollama address"), c.translateUrl)
                    .setDefaultValue(d.translateUrl)
                    .setSaveConsumer { c.translateUrl = it.trim() }
                    .build(),
            )
            addEntry(
                e.startBooleanToggle(text("Translate on CPU"), c.translateCpu)
                    .setDefaultValue(d.translateCpu)
                    .setTooltip(
                        text("The local model on the processor: no graphics memory, no effect on frames;"),
                        text("1 to 3 s a line instead of 0.2 s; it loads again when switched"),
                    )
                    .setSaveConsumer { c.translateCpu = it }
                    .build(),
            )
            addEntry(
                e.startStrField(text("DeepL API key"), c.deeplKey)
                    .setDefaultValue(d.deeplKey)
                    .setTooltip(
                        text("Without a local model, for Translate when you right-click a message. A free key:"),
                        text("deepl.com/pro-api, DeepL API Free, 500,000 characters a month. Only that message is sent"),
                    )
                    .setSaveConsumer { c.deeplKey = it.trim() }
                    .build(),
            )
        }
    }
}
