package dev.parley.mixin;

import net.minecraft.client.gui.components.CommandSuggestions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whether the completion list is open: null while it isn't. */
@Mixin(CommandSuggestions.class)
public interface CommandSuggestionsAccess {
    @Accessor("suggestions")
    CommandSuggestions.SuggestionsList parley$suggestions();
}
