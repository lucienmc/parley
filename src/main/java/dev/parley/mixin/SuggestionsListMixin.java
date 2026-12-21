package dev.parley.mixin;

import dev.parley.chat.Players;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** In the completion list, an offline player's name dimmed. */
@Mixin(targets = "net.minecraft.client.gui.components.CommandSuggestions$SuggestionsList")
public abstract class SuggestionsListMixin {
    //? if <1.20 {
    /*@ModifyArgs(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Font;drawShadow(Lcom/mojang/blaze3d/vertex/PoseStack;Ljava/lang/String;FFI)I"))
    *///?} else if <1.21.6 {
    @ModifyArgs(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)I"))
    //?} else if <26 {
    /*@ModifyArgs(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V"))
    *///?} else {
    /*@ModifyArgs(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V"))
    *///?}
    private void parley$offlineDimmed(Args args) {
        // the font and the text first, after the pose before 1.20; the color last
        String text = args.get(args.size() == 6 ? 2 : 1);
        int color = args.get(args.size() - 1);
        args.set(args.size() - 1, Players.suggestionColor(text, color));
    }
}
