package dev.parley.mixin;

import dev.parley.chat.Players;
import java.util.Collection;
//? if <26 {
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
//?} else {
/*import net.minecraft.client.multiplayer.ClientSuggestionContext;
*///?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Chat completes offline players' names too, after those online: see Players. */
//? if <26 {
@Mixin(ClientSuggestionProvider.class)
//?} else {
/*@Mixin(ClientSuggestionContext.class)
*///?}
public abstract class ClientSuggestionProviderMixin {
    //? if <26 {
    @Inject(method = "getCustomTabSugggestions", at = @At("RETURN"), cancellable = true)
    //?} else {
    /*@Inject(method = "customTabSuggestions", at = @At("RETURN"), cancellable = true)
    *///?}
    private void parley$offlineNames(CallbackInfoReturnable<Collection<String>> cir) {
        cir.setReturnValue(Players.withOffline(cir.getReturnValue()));
    }
}
