package dev.parley.mixin;

import dev.parley.ui.TabListScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While Tab shows the player list: the wheel scrolls it, a click opens it as a screen to browse. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Inject(method = "onPress", at = @At("HEAD"), cancellable = true)
    private void parley$tabListClick(long window, int button, int action, int mods, CallbackInfo ci) {
        if (window == Minecraft.getInstance().getWindow().getWindow() && action == GLFW.GLFW_PRESS && TabListScreen.clicked()) ci.cancel();
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void parley$tabListScroll(long window, double dx, double dy, CallbackInfo ci) {
        if (window == Minecraft.getInstance().getWindow().getWindow() && dy != 0 && TabListScreen.wheel(dy)) ci.cancel();
    }
}
