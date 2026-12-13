package dev.parley.mixin;

import dev.parley.chat.ChatKeys;
import dev.parley.ui.ChannelPalette;
import dev.parley.ui.ChatApp;
import dev.parley.ui.UserCards;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The chat tab shortcuts' characters, dropped before the chat screen or any other mod sees them. */
@Mixin(value = KeyboardHandler.class, priority = 100)
public abstract class KeyboardHandlerMixin {
    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void parley$tabShortcutChar(long window, int codePoint, int mods, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (window == mc.getWindow().getWindow() && mc.screen instanceof ChatScreen
                && (ChatKeys.swallow(codePoint, mods) || ChannelPalette.charTyped(codePoint, mods) || ChatApp.searchChar(codePoint, mods) || UserCards.charTyped(codePoint, mods))) {
            ci.cancel();
        }
    }
}
