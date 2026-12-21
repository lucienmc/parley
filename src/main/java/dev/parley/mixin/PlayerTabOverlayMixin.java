package dev.parley.mixin;

import dev.parley.api.Plugins;
import dev.parley.ui.TabList;
import dev.parley.ui.TabListScreen;
import dev.pane.Input;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if <1.20 {
/*import com.mojang.blaze3d.vertex.PoseStack;
*///?} else {
import java.util.List;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//?}
//? if >=1.20 && <26 {
import net.minecraft.client.gui.GuiGraphics;
//?} else if >=26 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?}

/** The player list: Parley's own (TabList) in place of the game's. */
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    //? if <1.20 {
    /*@Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
            at = @At("HEAD"), cancellable = true)
    private void parley$render(PoseStack raw, int width, Scoreboard board, Objective objective, CallbackInfo ci) {
    *///?} else if <26 {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void parley$render(GuiGraphics raw, int width, Scoreboard board, Objective objective, CallbackInfo ci) {
    //?} else {
    /*@Inject(method = "extractContents", at = @At("HEAD"), cancellable = true)
    private void parley$render(GuiGraphicsExtractor raw, int width, Scoreboard board, Objective objective, CallbackInfo ci) {
    *///?}
        // another mod draws its own screen on Tab (ParleyApi.hideTabList): no player list behind it
        if (Plugins.hidesTabList()) {
            ci.cancel();
            return;
        }
        // held open as a screen: drawn there, not twice
        if (Input.INSTANCE.screen() instanceof TabListScreen) {
            ci.cancel();
            return;
        }
        //? if <1.20 || >=1.21.6 {
        /*dev.pane.compat.GuiGraphics g = new dev.pane.compat.GuiGraphics(raw);
        *///?} else {
        GuiGraphics g = raw;
        //?}
        PlayerTabOverlay self = (PlayerTabOverlay) (Object) this;
        PlayerTabOverlayAccess access = (PlayerTabOverlayAccess) self;
        TabList.render(g, Minecraft.getInstance().font, width, TabList.players(self), self::getNameForDisplay,
            access.parley$header(), access.parley$footer(), board, objective);
        ci.cancel();
    }

    //? if >=1.20 {
    @Inject(method = "getPlayerInfos", at = @At("RETURN"), cancellable = true)
    private void parley$sort(CallbackInfoReturnable<List<PlayerInfo>> cir) {
        cir.setReturnValue(TabList.sort(cir.getReturnValue()));
    }
    //?}
}
