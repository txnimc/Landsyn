package ol1v3.wayfarermap.mixin;

import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ol1v3.wayfarermap.net.PayloadCodecs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Teaches the game's server-to-client payload codecs the map payload (no networking library needed). */
@Mixin(ClientboundCustomPayloadPacket.class)
public abstract class ClientboundCustomPayloadPacketMixin {
    @ModifyArg(method = "<clinit>", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;codec(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload$FallbackProvider;Ljava/util/List;)Lnet/minecraft/network/codec/StreamCodec;"),
        index = 0)
    private static CustomPacketPayload.FallbackProvider<?> wayfarer_map$fallback(CustomPacketPayload.FallbackProvider<?> original) {
        return PayloadCodecs.wrap(original);
    }
}
