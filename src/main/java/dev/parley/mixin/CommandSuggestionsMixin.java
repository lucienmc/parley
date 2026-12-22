package dev.parley.mixin;

import dev.parley.ui.ChatApp;
import dev.parley.ui.ChatFrame;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if <1.20 {
/*import com.mojang.blaze3d.vertex.PoseStack;
*///?} else if <26 {
import net.minecraft.client.gui.GuiGraphics;
//?} else {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?}

/**
 * The completion list and the usage line are placed from the input's position when they are made, between
 * frames, where another mod may have put the input back: it goes into the chat app's pane first.
 */
@Mixin(CommandSuggestions.class)
public abstract class CommandSuggestionsMixin {
    @Shadow @Final private Screen screen;
    @Shadow @Final EditBox input;
    @Shadow private CommandSuggestions.SuggestionsList suggestions;

    private void parley$placeInput() {
        if (screen instanceof ChatScreen) ChatApp.layout(screen.width, screen.height, input);
    }

    @Inject(method = "showSuggestions", at = @At("HEAD"))
    private void parley$beforeList(boolean narrate, CallbackInfo ci) {
        parley$placeInput();
    }

    /** Vanilla anchors the list just over its own input's place: over the chat app's field, which is higher, instead. */
    @Inject(method = "showSuggestions", at = @At("TAIL"))
    private void parley$liftList(boolean narrate, CallbackInfo ci) {
        if (!(screen instanceof ChatScreen) || suggestions == null || !ChatApp.ownInput()) return;
        Rect2i rect = ((SuggestionsListAccess) (Object) suggestions).parley$rect();
        // and in a window, up to its bottom
        rect.setY(rect.getY() - ChatApp.SUGGESTIONS_LIFT - (screen.height - ChatFrame.y - ChatFrame.h));
    }

    @Inject(method = "updateCommandInfo", at = @At("HEAD"))
    private void parley$beforeUsage(CallbackInfo ci) {
        parley$placeInput();
    }

    /** Over the messages and banners, whose text would show through the list at the same depth; under cards and menus (400). */
    //? if <1.20 {
    /*@Inject(method = "render", at = @At("HEAD"))
    private void parley$raise(PoseStack raw, int mx, int my, CallbackInfo ci) {
    *///?} else if <26 {
    @Inject(method = "render", at = @At("HEAD"))
    private void parley$raise(GuiGraphics raw, int mx, int my, CallbackInfo ci) {
    //?} else {
    /*@Inject(method = "extractRenderState", at = @At("HEAD"))
    private void parley$raise(GuiGraphicsExtractor raw, CallbackInfo ci) {
    *///?}
        if (!(screen instanceof ChatScreen)) return;
        //? if <1.20 || >=1.21.6 {
        /*dev.pane.compat.GuiGraphics g = new dev.pane.compat.GuiGraphics(raw);
        *///?} else {
        GuiGraphics g = raw;
        //?}
        g.pose().pushPose();
        g.pose().translate(0f, 0f, 300f);
    }

    //? if <1.20 {
    /*@Inject(method = "render", at = @At("RETURN"))
    private void parley$lower(PoseStack raw, int mx, int my, CallbackInfo ci) {
    *///?} else if <26 {
    @Inject(method = "render", at = @At("RETURN"))
    private void parley$lower(GuiGraphics raw, int mx, int my, CallbackInfo ci) {
    //?} else {
    /*@Inject(method = "extractRenderState", at = @At("RETURN"))
    private void parley$lower(GuiGraphicsExtractor raw, CallbackInfo ci) {
    *///?}
        if (!(screen instanceof ChatScreen)) return;
        //? if <1.20 || >=1.21.6 {
        /*dev.pane.compat.GuiGraphics g = new dev.pane.compat.GuiGraphics(raw);
        *///?} else {
        GuiGraphics g = raw;
        //?}
        g.pose().popPose();
    }
}
