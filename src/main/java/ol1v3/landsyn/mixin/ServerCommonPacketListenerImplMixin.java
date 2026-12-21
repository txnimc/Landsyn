package ol1v3.landsyn.mixin;

// NeoForge takes payloads through its own registry (platform/neoforge), and would refuse these
//? fabric {
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import ol1v3.landsyn.net.MapPayload;
import ol1v3.landsyn.server.ServerNet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Map messages from clients, handed to the server thread.
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ServerCommonPacketListenerImplMixin {
    @Shadow
    @Final
    protected MinecraftServer server;

    @Inject(method = "handleCustomPayload", at = @At("HEAD"), cancellable = true)
    private void landsyn$handle(ServerboundCustomPayloadPacket packet, CallbackInfo ci) {
        if (!(packet.payload() instanceof MapPayload payload)) return;
        ci.cancel();
        if (!((Object) this instanceof ServerGamePacketListenerImpl game)) return;
        server.execute(() -> ServerNet.handle(game.player, payload));
    }
}
//?}
