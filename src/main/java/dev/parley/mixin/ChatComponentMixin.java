package dev.parley.mixin;

import dev.parley.chat.ChatAccess;
import dev.parley.chat.ChatFilters;
import dev.parley.chat.DmTabs;
import net.minecraft.client.GuiMessage;
import dev.parley.ui.ChatApp;
import dev.parley.ui.ChatTabBar;
import net.minecraft.network.chat.Style;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.ChatFormatting;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import org.joml.Vector4f;

import java.util.List;
import java.util.function.Predicate;

/** Shows only the open DM tab's conversation while the chat is open on it, and keeps filtered lines out. */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin implements ChatAccess {
    @Shadow @Final private List<GuiMessage> allMessages;
    @Shadow @Final private List<GuiMessage.Line> trimmedMessages;

    @Shadow
    private double screenToChatX(double x) { return 0; }

    @Shadow
    private double screenToChatY(double y) { return 0; }

    @Shadow
    private int getMessageEndIndexAt(double chatX, double chatY) { return -1; }

    @Shadow
    public abstract void rescaleChat();

    @Shadow
    public abstract double getScale();

    // ---- moved right, out of the tabs' way

    /** The chat's own 4px from the left, after its scale: the tabs' room added. */
    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V", ordinal = 0), index = 0)
    private float parley$moveRight(float x) {
        return x + (float) (ChatTabBar.chatShift() / getScale());
    }

    /** The mouse over the chat, where it moved: hovering and clicking its lines. */
    @Inject(method = "screenToChatX", at = @At("RETURN"), cancellable = true)
    private void parley$mouseMoved(double x, CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(cir.getReturnValue() - ChatTabBar.chatShift() / getScale());
    }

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

    // ---- where the chat really is drawn, which other mods may move: the tabs go over it

    private GuiGraphics parley$graphics;
    private float parley$left, parley$right, parley$bottom, parley$top;
    private boolean parley$drawn;

    /** Drawn by the chat app instead. */
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void parley$drawnByApp(GuiGraphics g, int tick, int mx, int my, CallbackInfo ci) {
        if (ChatApp.hidesVanilla()) ci.cancel();
    }

    @Inject(method = "getClickedComponentStyleAt", at = @At("HEAD"), cancellable = true)
    private void parley$noStyleUnderApp(double x, double y, CallbackInfoReturnable<Style> cir) {
        if (ChatApp.focused()) cir.setReturnValue(null);
    }

    @Inject(method = "getMessageTagAt", at = @At("HEAD"), cancellable = true)
    private void parley$noTagUnderApp(double x, double y, CallbackInfoReturnable<GuiMessageTag> cir) {
        if (ChatApp.focused()) cir.setReturnValue(null);
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void parley$startFrame(GuiGraphics g, int tick, int mx, int my, CallbackInfo ci) {
        parley$graphics = g;
        parley$drawn = false;
        parley$right = Float.NEGATIVE_INFINITY;
    }

    /** Each line's background, newest and lowest first: the first is the chat's bottom, the last its top. */
    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 0), index = 3)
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

    /** Each line's background's right end: the chat's right edge. */
    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 0), index = 2)
    private int parley$lineRight(int x2) {
        if (parley$graphics != null) parley$right = Math.max(parley$right, parley$screen(x2, 0).x());
        return x2;
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 0), index = 1)
    private int parley$lineTop(int y1) {
        if (parley$graphics != null) parley$top = Math.min(parley$top, parley$screen(0, y1).y());
        return y1;
    }

    /** Where a point of the chat lands on screen, through its scale and whatever moved it. */
    private Vector4f parley$screen(float x, float y) {
        return parley$graphics.pose().last().pose().transform(new Vector4f(x, y, 0, 1));
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void parley$endFrame(GuiGraphics g, int tick, int mx, int my, CallbackInfo ci) {
        if (parley$drawn) {
            ChatTabBar.chatDrawnAt(Math.round(parley$left), Math.round(parley$right), g.guiHeight() - Math.round(parley$bottom),
                    g.guiHeight() - Math.round(parley$top));
        } else {
            ChatTabBar.chatEmpty();
        }
        parley$graphics = null;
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

    // ---- ChatAccess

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
