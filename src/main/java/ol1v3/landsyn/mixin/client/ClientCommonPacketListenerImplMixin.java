package ol1v3.landsyn.mixin.client;

// NeoForge takes payloads through its own registry (platform/neoforge), and would refuse these
//? if fabric && >=1.21 {
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import ol1v3.landsyn.client.ClientMap;
import ol1v3.landsyn.net.MapPayload;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Map messages from the server, handed to the client thread.
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonPacketListenerImplMixin {
    @Shadow
    @Final
    protected Minecraft minecraft;

    @Inject(method = "handleCustomPayload(Lnet/minecraft/network/protocol/common/ClientboundCustomPayloadPacket;)V", at = @At("HEAD"), cancellable = true)
    private void landsyn$handle(ClientboundCustomPayloadPacket packet, CallbackInfo ci) {
        if (!(packet.payload() instanceof MapPayload payload)) return;
        ci.cancel();
        minecraft.execute(() -> ClientMap.handle(payload));
    }
}
//?}
