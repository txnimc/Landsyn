package ol1v3.wayfarermap.mixin.client;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import ol1v3.wayfarermap.client.ClientMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** On joining a world: forget the last one and ask the server for this one's map. */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Inject(method = "handleLogin", at = @At("TAIL"))
    private void wayfarer_map$login(ClientboundLoginPacket packet, CallbackInfo ci) {
        ClientMap.onDisconnect();
        ClientMap.sendHello();
    }
}
