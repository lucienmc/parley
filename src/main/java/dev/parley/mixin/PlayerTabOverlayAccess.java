package dev.parley.mixin;

import java.util.List;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
//? if <1.20 {
/*import com.google.common.collect.Ordering;
*///?} else {
import org.spongepowered.asm.mixin.gen.Invoker;
//?}

@Mixin(PlayerTabOverlay.class)
public interface PlayerTabOverlayAccess {
    @Accessor("header")
    Component parley$header();

    @Accessor("footer")
    Component parley$footer();

    //? if <1.20 {
    /*/^* The game's order for the players listed: it sorts them as it draws, with no method of its own for it. ^/
    @Accessor("PLAYER_ORDERING")
    static Ordering<PlayerInfo> parley$ordering() {
        throw new AssertionError();
    }
    *///?} else {
    /** The players listed, in the server's order (and Parley's: see PlayerTabOverlayMixin). Through TabList.players. */
    @Invoker("getPlayerInfos")
    List<PlayerInfo> parley$players();
    //?}
}
