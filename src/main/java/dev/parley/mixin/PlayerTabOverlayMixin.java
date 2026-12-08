package dev.parley.mixin;

import dev.parley.Parley;

import dev.parley.ui.TabList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The player list, see TabList. */
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    /** While another mod draws its own screen on Tab (Parley.hidesTabList): no player list behind it. */
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void parley$replaced(GuiGraphics g, int width, net.minecraft.world.scores.Scoreboard board, net.minecraft.world.scores.Objective objective, CallbackInfo ci) {
        if (Parley.INSTANCE.getHidesTabList().invoke()) ci.cancel();
    }

    @Inject(method = "getPlayerInfos", at = @At("RETURN"), cancellable = true)
    private void parley$sort(CallbackInfoReturnable<List<PlayerInfo>> cir) {
        cir.setReturnValue(TabList.sort(cir.getReturnValue()));
    }

    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void parley$name(PlayerInfo info, CallbackInfoReturnable<Component> cir) {
        cir.setReturnValue(TabList.name(info, cir.getReturnValue()));
    }

    /** Each column's padding, which holds the ping: wider for its number. */
    @ModifyConstant(method = "render", constant = @Constant(intValue = 13))
    private int parley$pingRoom(int room) {
        return TabList.on() ? room + TabList.PING_EXTRA : room;
    }

    @Inject(method = "renderPingIcon", at = @At("HEAD"), cancellable = true)
    private void parley$ping(GuiGraphics g, int width, int x, int y, PlayerInfo info, CallbackInfo ci) {
        if (!TabList.on()) return;
        TabList.ping(g, width, x, y, info);
        ci.cancel();
    }

    @Redirect(
        method = "render",
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;footer:Lnet/minecraft/network/chat/Component;")
    )
    private Component parley$footer(PlayerTabOverlay self) {
        return TabList.footer(((PlayerTabOverlayAccess) self).parley$footer());
    }
}
