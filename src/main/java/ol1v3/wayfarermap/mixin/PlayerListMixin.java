package ol1v3.wayfarermap.mixin;

import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import ol1v3.wayfarermap.server.ServerMaps;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
    @Inject(method = "placeNewPlayer", at = @At("TAIL"))
    private void wayfarer_map$join(Connection connection, ServerPlayer player, CommonListenerCookie cookie, CallbackInfo ci) {
        ServerMaps.onJoin(player);
    }

    @Inject(method = "remove", at = @At("HEAD"))
    private void wayfarer_map$leave(ServerPlayer player, CallbackInfo ci) {
        ServerMaps.onLeave(player);
    }
}
