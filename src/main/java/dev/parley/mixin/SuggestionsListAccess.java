package dev.parley.mixin;

import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The completion list's box, which it is both drawn in and clicked in. */
@Mixin(targets = "net.minecraft.client.gui.components.CommandSuggestions$SuggestionsList")
public interface SuggestionsListAccess {
    @Accessor("rect")
    Rect2i parley$rect();
}
