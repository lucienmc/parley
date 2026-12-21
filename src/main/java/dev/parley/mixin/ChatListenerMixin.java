package dev.parley.mixin;

import com.mojang.authlib.GameProfile;
import dev.parley.chat.PacketSenders;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.PlayerChatMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Who sent a player's chat message, as the packet says: kept to be matched with its line (PacketSenders). */
@Mixin(ChatListener.class)
public abstract class ChatListenerMixin {
    @Inject(method = "handlePlayerChatMessage", at = @At("HEAD"))
    private void parley$sender(PlayerChatMessage message, GameProfile sender, ChatType.Bound bound, CallbackInfo ci) {
        PacketSenders.note(sender.getName(), message.signedContent(), System.currentTimeMillis());
    }
}
