package ol1v3.landsyn.net;

//? if >=1.21 {
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/// Puts the map payload's codec in front of the game's fallback for unknown payloads.
public final class PayloadCodecs {
    private PayloadCodecs() {
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static CustomPacketPayload.FallbackProvider wrap(CustomPacketPayload.FallbackProvider original) {
        return id -> MapPayload.ID.equals(id) ? (StreamCodec) MapPayload.CODEC : original.create(id);
    }
}
//?}
