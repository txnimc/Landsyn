package ol1v3.wayfarermap.net;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import ol1v3.wayfarermap.data.ChunkKey;
import ol1v3.wayfarermap.data.ChunkSummary;
import ol1v3.wayfarermap.data.ExploredArea;
import ol1v3.wayfarermap.data.Landmark;
import ol1v3.wayfarermap.data.Pin;
import ol1v3.wayfarermap.server.PlayerMap;
import org.jspecify.annotations.Nullable;

/** The messages a map is shown with, whether it is kept by the server or by the client itself. */
public final class Messages {
    public static final int CHUNKS_PER_PACKET = 1500;

    private Messages() {
    }

    public static MapPayload hello(boolean sharing) {
        return Msg.build(Msg.S_HELLO, out -> {
            out.writeInt(Msg.PROTOCOL);
            out.writeBoolean(sharing);
        });
    }

    public static MapPayload reset(String dimension, boolean mappable, int minY) {
        return Msg.build(Msg.S_RESET, out -> {
            out.writeUTF(dimension);
            out.writeBoolean(mappable);
            out.writeInt(minY);
        });
    }

    /** {@code layer}: which sheet they are on, see {@link ol1v3.wayfarermap.server.Layers}. */
    public static MapPayload chunks(ExploredArea area, int layer, List<Long> keys) {
        Map<String, Integer> palette = new HashMap<>();
        List<String> names = new ArrayList<>();
        List<Long> known = new ArrayList<>(keys.size());
        for (long key : keys) {
            ChunkSummary s = area.chunks.get(key);
            if (s == null) continue;
            known.add(key);
            if (palette.putIfAbsent(s.biome, names.size()) == null) names.add(s.biome);
        }
        return Msg.build(Msg.S_CHUNKS, out -> {
            out.writeByte(layer);
            out.writeShort(names.size());
            for (String name : names) out.writeUTF(name);
            out.writeInt(known.size());
            for (long key : known) {
                ChunkSummary s = area.chunks.get(key);
                out.writeInt(ChunkKey.x(key));
                out.writeInt(ChunkKey.z(key));
                out.writeShort(palette.get(s.biome));
                out.write(s.data);
            }
        });
    }

    public static MapPayload pins(List<Pin> pins, int tracked) {
        return Msg.build(Msg.S_PINS, out -> {
            out.writeInt(pins.size());
            for (Pin pin : pins) pin.write(out);
            out.writeInt(tracked);
        });
    }

    public static MapPayload markers(@Nullable BlockPos home, List<Landmark> landmarks, List<Landmark> rumours, @Nullable BlockPos grave, PlayerMap.@Nullable Mooring mooring) {
        return Msg.build(Msg.S_MARKERS, out -> {
            out.writeBoolean(home != null);
            if (home != null) {
                out.writeInt(home.getX());
                out.writeInt(home.getZ());
            }
            out.writeInt(landmarks.size());
            for (Landmark landmark : landmarks) landmark.write(out);
            out.writeInt(rumours.size());
            for (Landmark rumour : rumours) rumour.write(out);
            out.writeBoolean(grave != null);
            if (grave != null) {
                out.writeInt(grave.getX());
                out.writeInt(grave.getZ());
            }
            out.writeBoolean(mooring != null);
            if (mooring != null) {
                out.writeInt(mooring.x());
                out.writeInt(mooring.z());
                out.writeUTF(mooring.kind());
            }
        });
    }
}
