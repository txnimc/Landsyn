package ol1v3.landsyn.mixin;

//? if <1.21 {
/*import net.minecraft.network.protocol.game.ServerboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import ol1v3.landsyn.net.MapPayload;
import ol1v3.landsyn.server.ServerNet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/// Map messages from clients on the map's channel, read on the network thread and handed to the server thread.
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class LegacyPayloadMixin {
    @Inject(method = "handleCustomPayload", at = @At("HEAD"), cancellable = true)
    private void landsyn$handle(ServerboundCustomPayloadPacket packet, CallbackInfo ci) {
        if (!MapPayload.ID.equals(packet.getIdentifier())) return;
        ci.cancel();
        MapPayload payload = MapPayload.read(packet.getData());
        ServerPlayer player = ((ServerGamePacketListenerImpl) (Object) this).player;
        player.server.execute(() -> ServerNet.handle(player, payload));
    }
}
*///?}
