package dev.parley.compat

import dev.pane.Input
import net.minecraft.ChatFormatting
import net.minecraft.client.GuiMessage
import net.minecraft.client.GuiMessageTag
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.Holder
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.TextColor
import net.minecraft.sounds.SoundEvent
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.scores.Objective
import net.minecraft.world.scores.Scoreboard
import java.io.File
//? if <1.21.6 {
import com.mojang.blaze3d.systems.RenderSystem
//?}
//? if <1.21.9 {
import net.minecraft.network.chat.HoverEvent
//?} else {
/*import com.google.gson.JsonParser
import com.mojang.serialization.JsonOps
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.network.chat.HoverEvent
*///?}
//? if >=1.20.5 && <1.21.9 {
/*import net.minecraft.core.RegistryAccess
*///?}
//? if <26 {
import net.minecraft.Util
//?}
//? if <1.21.6 {
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback
//?} else {
/*import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.minecraft.resources.ResourceLocation
*///?}

/**
 * The game's chat and players, asked the same way on every game version Parley is built for: what moved or changed
 * shape between them (how a component is kept as JSON, what a hover or click holds, how chat is sent) is here, so
 * the rest of Parley is written once.
 */
object Game {
    private val mc get() = Minecraft.getInstance()

    // from 1.19.3 the registries are in a class of their own
    //? if <1.19.3 {
    /*private val items get() = net.minecraft.core.Registry.ITEM
    *///?} else {
    private val items get() = net.minecraft.core.registries.BuiltInRegistries.ITEM
    //?}

    /** The item of that id ("diamond", "mod:thing"); null for none. */
    fun item(id: String): net.minecraft.world.item.Item? =
        net.minecraft.resources.ResourceLocation.tryParse(id)?.let { items.getOptional(it).orElse(null) }

    /** Every item's id, the game's own without its namespace, in the game's order. */
    fun itemIds(): List<String> = items.map { items.getKey(it).toString().removePrefix("minecraft:") }.filter { it != "air" }

    /** An empty chat screen, as T opens it. */
    //? if <1.21.9 {
    fun chatScreen(): ChatScreen = ChatScreen("")
    //?} else {
    /*fun chatScreen(): ChatScreen = ChatScreen("", false)
    *///?}

    /** Whether F1 hid the HUD. */
    //? if <26 {
    fun hudHidden(): Boolean = mc.options.hideGui
    //?} else {
    /*fun hudHidden(): Boolean = mc.gui.hud.isHidden
    *///?}

    /** [text] shown in the chat as the client's own line, not sent. */
    fun show(text: Component) {
        //? if <26 {
        mc.gui.chat.addMessage(text)
        //?} else {
        /*mc.gui.hud.chat.addClientSystemMessage(text)
        *///?}
    }

    /** One of the chat's lines, [text] with [tag], as the chat keeps it. */
    //? if <26 {
    fun line(text: Component, tag: GuiMessageTag?): GuiMessage = GuiMessage(0, text, null, tag)
    //?} else {
    /*fun line(text: Component, tag: GuiMessageTag?): GuiMessage =
        GuiMessage(0, text, null, net.minecraft.client.multiplayer.chat.GuiMessageSource.SYSTEM_SERVER, tag)
    *///?}

    /** A sound played as the UI plays its own, at [pitch]. */
    //? if <1.19.3 {
    /*fun uiSound(sound: SoundEvent, pitch: Float) {
    *///?} else {
    fun uiSound(sound: Holder<SoundEvent>, pitch: Float) {
    //?}
        //? if <26 {
        mc.soundManager.play(SimpleSoundInstance.forUI(sound, pitch))
        //?} else {
        /*mc.soundManager.play(SimpleSoundInstance.forUI(sound, pitch, 0.25f))
        *///?}
    }

    /** The color a legacy code (§a) sets, null for a format that is not a color (§l). */
    //? if <26 {
    fun legacyColor(f: ChatFormatting): TextColor? = if (f.isColor) TextColor.fromLegacyFormat(f) else null
    //?} else {
    /*fun legacyColor(f: ChatFormatting): TextColor? = TextColor.fromLegacyFormat(f)
    *///?}

    // ---- players and sending

    /** The players in the player list, null when not connected. */
    //? if <1.19.3 {
    /*fun listed(): Collection<PlayerInfo>? = mc.connection?.onlinePlayers
    *///?} else {
    fun listed(): Collection<PlayerInfo>? = mc.connection?.listedOnlinePlayers
    //?}

    private val commandListeners = ArrayList<(String) -> Unit>()

    /** [listener] told of each command sent (no slash), typed or sent by a mod. */
    fun onCommand(listener: (String) -> Unit) {
        //? if <1.19.3 {
        /*commandListeners += listener
        *///?} else {
        net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.COMMAND.register { listener(it) }
        //?}
    }

    /** Text sent from the chat screen: a command in it told to [onCommand] where Fabric does not tell it. */
    @JvmStatic
    fun typed(text: String) {
        //? if <1.19.3 {
        /*if (text.startsWith("/")) commandListeners.forEach { it(text.substring(1)) }
        *///?}
    }

    /** [command] (no slash) sent to the server, as typed in the chat. */
    @JvmStatic
    fun sendCommand(command: String) {
        //? if <1.19.3 {
        /*val player = mc.player ?: return
        if (!player.commandUnsigned(command)) player.commandSigned(command, null)
        commandListeners.forEach { it(command) }
        *///?} else {
        mc.connection?.sendCommand(command)
        //?}
    }

    /** [text] sent to the chat, as typed. */
    fun sendChat(text: String) {
        //? if <1.19.3 {
        /*mc.player?.chatSigned(text, null)
        *///?} else {
        mc.connection?.sendChat(text)
        //?}
    }

    // ---- the scoreboard

    /** The objective shown in the player list, if any. */
    //? if <1.20.3 {
    fun listObjective(board: Scoreboard): Objective? = board.getDisplayObjective(Scoreboard.DISPLAY_SLOT_LIST)
    //?} else {
    /*fun listObjective(board: Scoreboard): Objective? = board.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.LIST)
    *///?}

    /** [name]'s score in [objective]: 0 for a player who has none, as the game's player list shows them. */
    //? if <1.20.3 {
    fun score(board: Scoreboard, name: String, objective: Objective): Int = board.getOrCreatePlayerScore(name, objective).score
    //?} else {
    /*fun score(board: Scoreboard, name: String, objective: Objective): Int =
        board.getPlayerScoreInfo(net.minecraft.world.scores.ScoreHolder.forNameOnly(name), objective)?.value() ?: 0
    *///?}

    // ---- the chat's size, from the game's options

    //? if <1.21.9 {
    /** The chat's width in pixels, unscaled. */
    fun chatWidth(): Int = mc.gui.chat.width

    /** The chat's text size. */
    fun chatScale(): Double = mc.gui.chat.scale
    //?} else {
    /*/** The chat's width in pixels, unscaled. */
    fun chatWidth(): Int = ChatComponent.getWidth(mc.options.chatWidth().get())

    /** The chat's text size. */
    fun chatScale(): Double = mc.options.chatScale().get()
    *///?}

    /** The open chat's height in pixels, unscaled. */
    fun chatHeight(): Int = net.minecraft.client.gui.components.ChatComponent.getHeight(mc.options.chatHeightFocused().get())

    // ---- text

    //? if <1.20.5 {
    /** A component as JSON, to keep it. */
    fun toJson(c: Component): String = Component.Serializer.toJson(c)

    /** A component kept as JSON, null if this version can't read it. */
    fun fromJson(json: String): Component? = runCatching { Component.Serializer.fromJson(json) }.getOrNull()
    //?} else if <1.21.9 {
    /*/** A component as JSON, to keep it. */
    fun toJson(c: Component): String = Component.Serializer.toJson(c, registries())

    /** A component kept as JSON, null if this version can't read it. */
    fun fromJson(json: String): Component? = runCatching { Component.Serializer.fromJson(json, registries()) }.getOrNull()

    private fun registries() = mc.level?.registryAccess() ?: RegistryAccess.EMPTY
    *///?} else {
    /*/** A component as JSON, to keep it. */
    fun toJson(c: Component): String = ComponentSerialization.CODEC.encodeStart(ops(), c).getOrThrow().toString()

    /** A component kept as JSON, null if this version can't read it. */
    fun fromJson(json: String): Component? =
        runCatching { ComponentSerialization.CODEC.parse(ops(), JsonParser.parseString(json)).getOrThrow() }.getOrNull()

    private fun ops() = mc.level?.registryAccess()?.createSerializationContext(JsonOps.INSTANCE) ?: JsonOps.INSTANCE
    *///?}

    /** The text shown when hovering [style], if it shows text. */
    //? if <1.21.9 {
    fun hoverText(style: Style): Component? = style.hoverEvent?.getValue(HoverEvent.Action.SHOW_TEXT)
    //?} else {
    /*fun hoverText(style: Style): Component? = (style.hoverEvent as? HoverEvent.ShowText)?.value()
    *///?}

    /** What a click does, as text: the link, the command, what is copied. Null for a click with no text. */
    //? if <1.21.9 {
    fun clickValue(click: ClickEvent): String? = click.value
    //?} else {
    /*fun clickValue(click: ClickEvent): String? = when (click) {
        is ClickEvent.OpenUrl -> click.uri().toString()
        is ClickEvent.RunCommand -> click.command()
        is ClickEvent.SuggestCommand -> click.command()
        is ClickEvent.CopyToClipboard -> click.value()
        is ClickEvent.OpenFile -> click.path()
        else -> null
    }
    *///?}

    /** Where a click on [style] goes, if it is a link. */
    //? if <1.21.9 {
    fun url(style: Style): String? = style.clickEvent?.takeIf { it.action == ClickEvent.Action.OPEN_URL }?.value
    //?} else {
    /*fun url(style: Style): String? = (style.clickEvent as? ClickEvent.OpenUrl)?.uri()?.toString()
    *///?}

    /** [style] opening [url] on a click, a valid address. */
    //? if <1.21.9 {
    fun opens(style: Style, url: String): Style = style.withClickEvent(ClickEvent(ClickEvent.Action.OPEN_URL, url))
    //?} else {
    /*fun opens(style: Style, url: String): Style = style.withClickEvent(ClickEvent.OpenUrl(java.net.URI.create(url)))
    *///?}

    /** The style of the character at [x] pixels into [line], null past its end. */
    fun styleAt(font: Font, line: FormattedCharSequence, x: Int): Style? {
        if (x < 0) return null
        var at = 0
        var found: Style? = null
        line.accept { _, style, codePoint ->
            at += font.width(FormattedCharSequence.codepoint(codePoint, style))
            if (x < at) {
                found = style
                false
            } else {
                true
            }
        }
        return found
    }

    /** A click on a part of the chat with [style]: what the game does with it (a link, a command). True if it did. */
    //? if <1.21.9 {
    fun click(style: Style): Boolean = Input.screen()?.handleComponentClicked(style) == true
    //?} else {
    /*fun click(style: Style): Boolean {
        val event = style.clickEvent ?: return false
        val screen = Input.screen() ?: return false
        Clicks.handle(event, screen)
        return true
    }

    /** Only to reach the game's own click handling, protected on Screen. */
    private class Clicks : Screen(Component.empty()) {
        companion object {
            fun handle(event: ClickEvent, screen: Screen) = defaultHandleClickEvent(event, Minecraft.getInstance(), screen)
        }
    }
    *///?}

    // ---- drawing and the desktop

    /** [draw] called each frame over the game, after the vanilla HUD; [name] tells it from others' on new versions. */
    fun hud(name: String, draw: (GuiGraphics) -> Unit) {
        //? if <1.20 {
        /*HudRenderCallback.EVENT.register { pose, _ -> draw(GuiGraphics(pose)) }
        *///?} else if <1.21.6 {
        HudRenderCallback.EVENT.register { g, _ -> draw(g) }
        //?} else if <26 {
        /*HudElementRegistry.addLast(ResourceLocation.fromNamespaceAndPath("parley", name)) { g, _ -> draw(GuiGraphics(g)) }
        *///?} else {
        /*HudElementRegistry.addLast(
            ResourceLocation.fromNamespaceAndPath("parley", name),
            object : HudElement {
                override fun extractRenderState(g: net.minecraft.client.gui.GuiGraphicsExtractor) = draw(GuiGraphics(g))
            },
        )
        *///?}
    }

    /** Blending on for what is drawn next (faded text), or back off. The GUI always blends from 1.21.6. */
    fun blend(on: Boolean) {
        //? if <1.21.6 {
        if (on) RenderSystem.enableBlend() else RenderSystem.disableBlend()
        //?}
    }

    /** A file or folder opened on the desktop. */
    //? if <26 {
    fun open(file: File) = Util.getPlatform().openFile(file)
    //?} else {
    /*fun open(file: File) {
        org.lwjgl.sdl.SDLMisc.SDL_OpenURL(file.toURI().toString())
    }
    *///?}
}
