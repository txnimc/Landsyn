package ol1v3.landsyn.mixin.client;

//? if <1.21 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import ol1v3.landsyn.client.ClientMap;
import ol1v3.landsyn.net.MapPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/// Map messages from the server on the map's channel, read on the network thread and handed to the client thread.
@Mixin(ClientPacketListener.class)
public abstract class LegacyClientPayloadMixin {
    @Inject(method = "handleCustomPayload", at = @At("HEAD"), cancellable = true)
    private void landsyn$handle(ClientboundCustomPayloadPacket packet, CallbackInfo ci) {
        if (!MapPayload.ID.equals(packet.getIdentifier())) return;
        ci.cancel();
        MapPayload payload = MapPayload.read(packet.getData());
        Minecraft.getInstance().execute(() -> ClientMap.handle(payload));
    }
}
*///?}
