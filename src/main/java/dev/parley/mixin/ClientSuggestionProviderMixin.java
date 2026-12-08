package dev.parley.mixin;

import dev.parley.chat.Players;
import java.util.Collection;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Chat completes offline players' names too, after those online: see Players. */
@Mixin(ClientSuggestionProvider.class)
public abstract class ClientSuggestionProviderMixin {
    @Inject(method = "getCustomTabSugggestions", at = @At("RETURN"), cancellable = true)
    private void parley$offlineNames(CallbackInfoReturnable<Collection<String>> cir) {
        cir.setReturnValue(Players.withOffline(cir.getReturnValue()));
    }
}
