package ol1v3.landsyn.mixin;

// NeoForge takes payloads through its own registry (platform/neoforge), and would refuse these
//? if fabric && >=1.21 {
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import ol1v3.landsyn.net.MapPayload;
import ol1v3.landsyn.server.ServerNet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Map messages from clients, handed to the server thread. The game listener's own handleCustomPayload, which
// doesn't pass everything on to the common one's on every version.
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerImplMixin {
    @Inject(method = "handleCustomPayload", at = @At("HEAD"), cancellable = true)
    private void landsyn$handle(ServerboundCustomPayloadPacket packet, CallbackInfo ci) {
        if (!(packet.payload() instanceof MapPayload payload)) return;
        ci.cancel();
        ServerPlayer player = ((ServerGamePacketListenerImpl) (Object) this).player;
        player.level().getServer().execute(() -> ServerNet.handle(player, payload));
    }
}
//?}
