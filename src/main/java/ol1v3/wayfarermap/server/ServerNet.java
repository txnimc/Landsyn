package ol1v3.wayfarermap.server;

import java.io.DataInputStream;
import net.minecraft.server.level.ServerPlayer;
import ol1v3.wayfarermap.WayfarerMap;
import ol1v3.wayfarermap.data.Stroke;
import ol1v3.wayfarermap.net.MapPayload;
import ol1v3.wayfarermap.net.Msg;

/** Messages from clients, on the server thread. */
public final class ServerNet {
    private ServerNet() {
    }

    public static void handle(ServerPlayer player, MapPayload payload) {
        try {
            DataInputStream in = Msg.read(payload);
            switch (payload.kind()) {
                case Msg.C_HELLO -> ServerMaps.onHello(player, in.readInt());
                case Msg.C_ADD_PIN -> ServerMaps.onAddPin(player, in.readInt(), in.readInt(), in.readUnsignedByte(), in.readUTF());
                case Msg.C_REMOVE_PIN -> ServerMaps.onRemovePin(player, in.readInt());
                case Msg.C_SET_VISIBLE -> ServerMaps.onSetVisible(player, in.readBoolean());
                case Msg.C_CROSS_PIN -> ServerMaps.onCrossPin(player, in.readInt());
                case Msg.C_EDIT_PIN -> ServerMaps.onEditPin(player, in.readInt(), in.readInt(), in.readInt(), in.readUTF());
                case Msg.C_TRACK_PIN -> ServerMaps.onTrackPin(player, in.readInt());
                case Msg.C_DRAW -> ServerMaps.onDraw(player, Stroke.read(in));
                case Msg.C_ERASE -> ServerMaps.onErase(player, in.readInt());
                case Msg.C_TELEPORT -> ServerMaps.onTeleport(player, in.readInt(), in.readInt(), in.readUnsignedByte());
                case Msg.C_CARRY -> ServerMaps.onCarry(player, in);
                case Msg.C_PING -> ServerMaps.onPing(player, in.readFloat(), in.readFloat());
                default -> WayfarerMap.LOG.debug("Unknown map message {} from {}", payload.kind(), player.getName().getString());
            }
        } catch (Exception e) {
            WayfarerMap.LOG.warn("Bad map message {} from {}", payload.kind(), player.getName().getString(), e);
        }
    }
}
