package ol1v3.landsyn.net;

import net.minecraft.network.protocol.Packet;

/// The game packets that carry a {@link MapPayload}.
public final class Packets {
    private Packets() {
    }

    public static Packet<?> toClient(MapPayload payload) {
        //? if >=1.21 {
        return new net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket(payload);
        //?} else {
        /*net.minecraft.network.FriendlyByteBuf buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        payload.write(buf);
        return new net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket(MapPayload.ID, buf);
        *///?}
    }

    public static Packet<?> toServer(MapPayload payload) {
        //? if >=1.21 {
        return new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(payload);
        //?} else {
        /*net.minecraft.network.FriendlyByteBuf buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        payload.write(buf);
        return new net.minecraft.network.protocol.game.ServerboundCustomPayloadPacket(MapPayload.ID, buf);
        *///?}
    }
}
