package dev.parley.mixin;

import java.util.List;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PlayerTabOverlay.class)
public interface PlayerTabOverlayAccess {
    @Accessor("header")
    Component parley$header();

    @Accessor("footer")
    Component parley$footer();

    /** The players listed, in the server's order (and Parley's: see PlayerTabOverlayMixin). */
    @Invoker("getPlayerInfos")
    List<PlayerInfo> parley$players();
}
