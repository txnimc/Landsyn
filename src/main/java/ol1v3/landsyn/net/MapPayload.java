package ol1v3.landsyn.net;

//? if >=1.21 {
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import ol1v3.landsyn.Landsyn;

/// The mod's one custom payload, both ways: a message kind and its bytes. The codec is handed to the game's payload
/// codecs by mixins (no networking library), and the other side's handler reads the bytes back with {@link Msg}.
public record MapPayload(int kind, byte[] body) implements CustomPacketPayload {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "map");
    public static final CustomPacketPayload.Type<MapPayload> TYPE = new CustomPacketPayload.Type<>(ID);
    public static final StreamCodec<FriendlyByteBuf, MapPayload> CODEC = StreamCodec.of(
        (buf, payload) -> {
            buf.writeVarInt(payload.kind);
            buf.writeByteArray(payload.body);
        },
        buf -> new MapPayload(buf.readVarInt(), buf.readByteArray(4 * 1024 * 1024)));

    @Override
    public Type<MapPayload> type() {
        return TYPE;
    }
}
//?} else {
/*import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import ol1v3.landsyn.Landsyn;

/// The mod's one custom payload, both ways: a message kind and its bytes, on its own channel of the game's custom
/// payload packets (see {@link Packets}).
public record MapPayload(int kind, byte[] body) {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "map");

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(kind);
        buf.writeByteArray(body);
    }

    public static MapPayload read(FriendlyByteBuf buf) {
        return new MapPayload(buf.readVarInt(), buf.readByteArray(4 * 1024 * 1024));
    }
}
*///?}
