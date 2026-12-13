package dev.parley.mixin;

import dev.parley.Parley;
import dev.parley.ui.TabList;
import dev.parley.ui.TabListScreen;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The player list: Parley's own (TabList) in place of the game's while "Better player list" is on. */
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void parley$render(GuiGraphics g, int width, Scoreboard board, Objective objective, CallbackInfo ci) {
        // another mod draws its own screen on Tab (Parley.hidesTabList): no player list behind it
        if (Parley.INSTANCE.getHidesTabList().invoke()) {
            ci.cancel();
            return;
        }
        if (!TabList.on()) return;
        // held open as a screen: drawn there, not twice
        if (Minecraft.getInstance().screen instanceof TabListScreen) {
            ci.cancel();
            return;
        }
        PlayerTabOverlay self = (PlayerTabOverlay) (Object) this;
        PlayerTabOverlayAccess access = (PlayerTabOverlayAccess) self;
        TabList.render(g, Minecraft.getInstance().font, width, access.parley$players(), self::getNameForDisplay,
            access.parley$header(), access.parley$footer(), board, objective);
        ci.cancel();
    }

    @Inject(method = "getPlayerInfos", at = @At("RETURN"), cancellable = true)
    private void parley$sort(CallbackInfoReturnable<List<PlayerInfo>> cir) {
        cir.setReturnValue(TabList.sort(cir.getReturnValue()));
    }
}
