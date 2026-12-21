package dev.parley.mixin;

import dev.parley.chat.ChatAccess;
import dev.parley.chat.ChatFilters;
import dev.parley.chat.DmTabs;
import dev.parley.ui.ChatApp;
import dev.parley.ui.ChatTabBar;
import net.minecraft.ChatFormatting;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if <1.21.9 {
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//?} else {
/*import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.Font;
*///?}
//? if <1.20 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Vector4f;
*///?} else if <1.21.9 {
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Vector4f;
//?} else if <26 {
/*import net.minecraft.client.gui.GuiGraphics;
*///?} else {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
*///?}

import java.util.List;
import java.util.function.Predicate;

/**
 * Shows only the open DM tab's conversation while the chat is open on it, keeps filtered lines out, and moves the
 * game's own chat right of the tabs. How the chat adds and draws its lines changed in 1.21 and again in 1.21.9.
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin implements ChatAccess {
    @Shadow @Final private List<GuiMessage> allMessages;
    @Shadow @Final private List<GuiMessage.Line> trimmedMessages;

    @Shadow
    public abstract void rescaleChat();

    //? if <1.21.9 {
    @Shadow
    public abstract double getScale();
    //?} else {
    /*@Shadow
    private double getScale() { return 1; }
    *///?}

    // ---- new lines: filtered, recorded, and kept out of view when a DM tab is open

    //? if <1.21 {
    @Shadow
    private void addMessage(Component message, MessageSignature signature, int addedTime, GuiMessageTag tag, boolean onlyTrim) {}

    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;ILnet/minecraft/client/GuiMessageTag;Z)V",
            at = @At("HEAD"), cancellable = true)
    private void parley$keepOutOfTab(Component message, MessageSignature signature, int addedTime, GuiMessageTag tag,
                                    boolean onlyTrim, CallbackInfo ci) {
        // onlyTrim: the chat being redrawn, from messages it already has.
        // Filtered spam isn't kept at all, so it doesn't push real lines out of the chat's history
        if (!onlyTrim && ChatFilters.hides(message)) {
            ci.cancel();
            return;
        }
        if (!onlyTrim) {
            DmTabs.record(message, addedTime, tag);
            ChatApp.add(message, tag);
        }
        if (DmTabs.shows(message)) return;
        if (!onlyTrim) {
            // kept as vanilla keeps it, for other mods and the chat's next redraw, but not shown now.
            // Not trimmed here: the chat trims to its own limit on its next message, which mods may raise
            allMessages.add(0, new GuiMessage(addedTime, message, signature, tag));
        }
        ci.cancel();
    }

    @Inject(method = "refreshTrimmedMessage", at = @At("HEAD"), cancellable = true)
    private void parley$showTab(CallbackInfo ci) {
        if (!DmTabs.filtering()) return;
        trimmedMessages.clear();
        for (DmTabs.Stored m : DmTabs.selected().messages()) {
            addMessage(m.message(), null, m.addedTime(), m.tag(), true);
        }
        ci.cancel();
    }
    //?} else {
    /*@Shadow
    private void addMessageToDisplayQueue(GuiMessage message) {}

    // every new line comes through here; filtered spam isn't kept at all, so it doesn't push real lines out
    //? if <26 {
    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V",
            at = @At("HEAD"), cancellable = true)
    private void parley$newLine(Component message, MessageSignature signature, GuiMessageTag tag, CallbackInfo ci) {
    //?} else {
    /^@Inject(method = "addMessage", at = @At("HEAD"), cancellable = true)
    private void parley$newLine(Component message, MessageSignature signature, GuiMessageSource source, GuiMessageTag tag, CallbackInfo ci) {
    ^///?}
        if (ChatFilters.hides(message)) {
            ci.cancel();
            return;
        }
        DmTabs.record(message, Minecraft.getInstance().gui.getGuiTicks(), tag);
        ChatApp.add(message, tag);
    }

    // kept as vanilla keeps it, for other mods and the chat's next redraw, but not shown while a DM tab is open
    @Inject(method = "addMessageToDisplayQueue", at = @At("HEAD"), cancellable = true)
    private void parley$keepOutOfTab(GuiMessage message, CallbackInfo ci) {
        if (!DmTabs.shows(message.content())) ci.cancel();
    }

    @Inject(method = "refreshTrimmedMessages", at = @At("HEAD"), cancellable = true)
    private void parley$showTab(CallbackInfo ci) {
        if (!DmTabs.filtering()) return;
        trimmedMessages.clear();
        for (DmTabs.Stored m : DmTabs.selected().messages()) {
            //? if <26 {
            addMessageToDisplayQueue(new GuiMessage(m.addedTime(), m.message(), null, m.tag()));
            //?} else {
            /^addMessageToDisplayQueue(new GuiMessage(m.addedTime(), m.message(), null, GuiMessageSource.SYSTEM_SERVER, m.tag()));
            ^///?}
        }
        ci.cancel();
    }
    *///?}

    // ---- drawn by the chat app instead, or moved right, out of the tabs' way

    //? if <1.20 {
    /*@Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void parley$drawnByApp(PoseStack pose, int tick, CallbackInfo ci) {
    *///?} else if <1.21 {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void parley$drawnByApp(GuiGraphics g, int tick, int mx, int my, CallbackInfo ci) {
    //?} else if <1.21.9 {
    /*@Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void parley$drawnByApp(GuiGraphics g, int tick, int mx, int my, boolean focused, CallbackInfo ci) {
    *///?} else if <26 {
    /*@Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;IIIZZ)V", at = @At("HEAD"), cancellable = true)
    private void parley$drawnByApp(GuiGraphics g, Font font, int tick, int mx, int my, boolean focused, boolean restricted, CallbackInfo ci) {
    *///?} else {
    /*@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;ILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
            at = @At("HEAD"), cancellable = true)
    private void parley$drawnByApp(GuiGraphicsExtractor g, Font font, int tick, ChatComponent.DisplayMode mode, boolean restricted, CallbackInfo ci) {
    *///?}
        if (ChatApp.hidesVanilla()) ci.cancel();
    }

    //? if <1.21.9 {
    /** The chat's own 4px from the left (after its scale from 1.20): the tabs' room added. */
    //? if <1.20 {
    /*@ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(DDD)V", ordinal = 0), index = 0)
    private double parley$moveRight(double x) {
        return x + ChatTabBar.chatShift();
    }
    *///?} else {
    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V", ordinal = 0), index = 0)
    private float parley$moveRight(float x) {
        return x + (float) (ChatTabBar.chatShift() / getScale());
    }
    //?}

    /** The mouse over the chat, where it moved: hovering and clicking its lines. */
    @Inject(method = "screenToChatX", at = @At("RETURN"), cancellable = true)
    private void parley$mouseMoved(double x, CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(cir.getReturnValue() - ChatTabBar.chatShift() / getScale());
    }

    @Inject(method = "getClickedComponentStyleAt", at = @At("HEAD"), cancellable = true)
    private void parley$noStyleUnderApp(double x, double y, CallbackInfoReturnable<Style> cir) {
        if (ChatApp.focused()) cir.setReturnValue(null);
    }

    @Inject(method = "getMessageTagAt", at = @At("HEAD"), cancellable = true)
    private void parley$noTagUnderApp(double x, double y, CallbackInfoReturnable<GuiMessageTag> cir) {
        if (ChatApp.focused()) cir.setReturnValue(null);
    }
    //?} else {
    /*// drawing and finding what is clicked both go through this, each with its own pose: moved in both
    //? if <26 {
    @Inject(method = "render(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IIZ)V", at = @At("HEAD"))
    private void parley$moveRight(ChatComponent.ChatGraphicsAccess access, int height, int tick, boolean focused, CallbackInfo ci) {
    //?} else {
    /^@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
            at = @At("HEAD"))
    private void parley$moveRight(ChatComponent.ChatGraphicsAccess access, int height, int tick, ChatComponent.DisplayMode mode, CallbackInfo ci) {
    ^///?}
        float shift = ChatTabBar.chatShift();
        if (shift != 0) access.updatePose(pose -> pose.translate(shift, 0));
    }

    @Inject(method = "captureClickableText", at = @At("HEAD"), cancellable = true)
    private void parley$nothingClickedUnderApp(CallbackInfo ci) {
        if (ChatApp.focused()) ci.cancel();
    }
    *///?}

    // ---- where the chat really is drawn, which other mods may move: the tabs go over it

    //? if <1.21.9 {
    //? if <1.20 {
    /*private PoseStack parley$graphics;
    *///?} else {
    private GuiGraphics parley$graphics;
    //?}
    private float parley$left, parley$bottom, parley$top;
    private boolean parley$drawn;

    //? if <1.20 {
    /*@Inject(method = "render", at = @At("HEAD"))
    private void parley$startFrame(PoseStack g, int tick, CallbackInfo ci) {
    *///?} else if <1.21 {
    @Inject(method = "render", at = @At("HEAD"))
    private void parley$startFrame(GuiGraphics g, int tick, int mx, int my, CallbackInfo ci) {
    //?} else {
    /*@Inject(method = "render", at = @At("HEAD"))
    private void parley$startFrame(GuiGraphics g, int tick, int mx, int my, boolean focused, CallbackInfo ci) {
    *///?}
        parley$graphics = g;
        parley$drawn = false;
    }

    /** Each line's background, newest and lowest first: the first is the chat's bottom, the last its top. */
    //? if <1.20 {
    /*@ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;fill(Lcom/mojang/blaze3d/vertex/PoseStack;IIIII)V", ordinal = 0), index = 4)
    *///?} else {
    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 0), index = 3)
    //?}
    private int parley$lineBottom(int y2) {
        if (!parley$drawn && parley$graphics != null) {
            Vector4f corner = parley$screen(-4, y2);
            parley$left = corner.x();
            parley$bottom = corner.y();
            parley$top = corner.y();
            parley$drawn = true;
        }
        return y2;
    }

    //? if <1.20 {
    /*@ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;fill(Lcom/mojang/blaze3d/vertex/PoseStack;IIIII)V", ordinal = 0), index = 2)
    *///?} else {
    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 0), index = 1)
    //?}
    private int parley$lineTop(int y1) {
        if (parley$graphics != null) parley$top = Math.min(parley$top, parley$screen(0, y1).y());
        return y1;
    }

    /** Where a point of the chat lands on screen, through its scale and whatever moved it. */
    private Vector4f parley$screen(float x, float y) {
        //? if <1.20 {
        /*Vector4f v = new Vector4f(x, y, 0, 1);
        v.transform(parley$graphics.last().pose());
        return v;
        *///?} else {
        return parley$graphics.pose().last().pose().transform(new Vector4f(x, y, 0, 1));
        //?}
    }

    //? if <1.20 {
    /*@Inject(method = "render", at = @At("TAIL"))
    private void parley$endFrame(PoseStack g, int tick, CallbackInfo ci) {
        int height = Minecraft.getInstance().getWindow().getGuiScaledHeight();
    *///?} else if <1.21 {
    @Inject(method = "render", at = @At("TAIL"))
    private void parley$endFrame(GuiGraphics g, int tick, int mx, int my, CallbackInfo ci) {
        int height = g.guiHeight();
    //?} else {
    /*@Inject(method = "render", at = @At("TAIL"))
    private void parley$endFrame(GuiGraphics g, int tick, int mx, int my, boolean focused, CallbackInfo ci) {
        int height = g.guiHeight();
    *///?}
        if (parley$drawn) {
            ChatTabBar.chatDrawnAt(Math.round(parley$left), height - Math.round(parley$bottom), height - Math.round(parley$top));
        } else {
            ChatTabBar.chatEmpty();
        }
        parley$graphics = null;
    }
    //?} else {
    /*// the lines drawn, counted: the chat's bottom is 40 from the screen's, as the game places it
    //? if <26 {
    @ModifyExpressionValue(method = "render(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IIZ)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;forEachLine(Lnet/minecraft/client/gui/components/ChatComponent$AlphaCalculator;Lnet/minecraft/client/gui/components/ChatComponent$LineConsumer;)I", ordinal = 0))
    //?} else {
    /^@ModifyExpressionValue(method = "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;forEachLine(Lnet/minecraft/client/gui/components/ChatComponent$AlphaCalculator;Lnet/minecraft/client/gui/components/ChatComponent$LineConsumer;)I", ordinal = 0))
    ^///?}
    private int parley$linesDrawn(int lines) {
        if (lines <= 0) {
            ChatTabBar.chatEmpty();
        } else {
            double spacing = Minecraft.getInstance().options.chatLineSpacing().get();
            int lineH = (int) (9.0 * (spacing + 1.0));
            ChatTabBar.chatDrawnAt(ChatTabBar.chatShift(), 40, 40 + (int) Math.round(lines * lineH * getScale()));
        }
        return lines;
    }
    *///?}

    // ---- ChatAccess

    //? if >=1.20 && <1.21.9 {
    @Shadow
    private double screenToChatX(double x) { return 0; }

    @Shadow
    private double screenToChatY(double y) { return 0; }

    @Shadow
    private int getMessageEndIndexAt(double chatX, double chatY) { return -1; }

    @Override
    public GuiMessage parley$messageAt(double x, double y) {
        int end = getMessageEndIndexAt(screenToChatX(x), screenToChatY(y));
        if (end < 0 || end >= trimmedMessages.size()) return null;
        // a message's lines, newest first: from its last, marked endOfEntry, up to the next message's last
        int first = end;
        while (first + 1 < trimmedMessages.size() && !trimmedMessages.get(first + 1).endOfEntry()) first++;
        StringBuilder shown = new StringBuilder();
        for (int i = first; i >= end; i--) {
            trimmedMessages.get(i).content().accept((index, style, codePoint) -> {
                shown.appendCodePoint(codePoint);
                return true;
            });
        }
        // the lines were wrapped, so spaces may be lost: found by its time and its text without them
        int addedTime = trimmedMessages.get(end).addedTime();
        String key = parley$squash(shown.toString());
        for (GuiMessage m : allMessages) {
            if (m.addedTime() == addedTime && parley$squash(m.content().getString()).equals(key)) return m;
        }
        // drawn but not kept, as a DM tab's lines: the text is enough
        return new GuiMessage(addedTime, Component.literal(shown.toString()), null, null);
    }
    //?} else {
    /*// the game finds the line under the mouse differently on this version: not looked up here yet
    @Override
    public GuiMessage parley$messageAt(double x, double y) {
        return null;
    }
    *///?}

    private static String parley$squash(String text) {
        String stripped = ChatFormatting.stripFormatting(text);
        return stripped == null ? "" : stripped.replaceAll("\\s+", "");
    }

    @Override
    public List<GuiMessage> parley$messages() {
        return allMessages;
    }

    @Override
    public void parley$remove(Predicate<GuiMessage> which) {
        if (allMessages.removeIf(which)) rescaleChat();
    }
}
