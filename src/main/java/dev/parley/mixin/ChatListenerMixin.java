package dev.parley.mixin;

import dev.parley.chat.PacketSenders;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.PlayerChatMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
//? if <1.19.3 {
/*import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.time.Instant;
*///?} else {
import com.mojang.authlib.GameProfile;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//?}

/** Who sent a player's chat message, as the packet says: kept to be matched with its line (PacketSenders). */
@Mixin(ChatListener.class)
public abstract class ChatListenerMixin {
    //? if <1.19.3 {
    /*@Inject(method = "processPlayerChatMessage", at = @At("HEAD"))
    private void parley$sender(ChatType.Bound bound, PlayerChatMessage message, Component decorated, PlayerInfo sender, boolean onlyShowSecure,
                               Instant received, CallbackInfoReturnable<Boolean> cir) {
        if (sender != null) PacketSenders.note(sender.getProfile().getName(), message.signedContent().plain(), System.currentTimeMillis());
    }
    *///?} else {
    @Inject(method = "handlePlayerChatMessage", at = @At("HEAD"))
    private void parley$sender(PlayerChatMessage message, GameProfile sender, ChatType.Bound bound, CallbackInfo ci) {
        //? if <1.21.9 {
        PacketSenders.note(sender.getName(), message.signedContent(), System.currentTimeMillis());
        //?} else {
        /*PacketSenders.note(sender.name(), message.signedContent(), System.currentTimeMillis());
        *///?}
    }
    //?}
}
