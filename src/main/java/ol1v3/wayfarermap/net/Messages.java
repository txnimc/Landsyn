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
import ol1v3.wayfarermap.MapConfig;
import ol1v3.wayfarermap.api.MapRegion;
import ol1v3.wayfarermap.data.Pin;
import ol1v3.wayfarermap.data.Stroke;
import ol1v3.wayfarermap.server.PlayerMap;
import org.jspecify.annotations.Nullable;

/** The messages a map is shown with, whether it is kept by the server or by the client itself. */
public final class Messages {
    public static final int CHUNKS_PER_PACKET = 1500;

    private Messages() {
    }

    public static MapPayload hello(boolean sharing, MapConfig.Rules rules) {
        return Msg.build(Msg.S_HELLO, out -> {
            out.writeInt(Msg.PROTOCOL);
            out.writeBoolean(sharing);
            out.writeUTF(rules.item());
            out.writeBoolean(rules.dive());
            out.writeBoolean(rules.coordinates());
            out.writeBoolean(rules.drawing());
            out.writeBoolean(rules.importing());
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

    /**
     * A client's own map of this server, for the server to take over once it has the mod: the land of every sheet in
     * parts, then the pins and the ink of each dimension, then a last part saying it is all there.
     */
    public static List<MapPayload> carry(PlayerMap map) {
        List<MapPayload> parts = new ArrayList<>();
        for (Map.Entry<String, ExploredArea> e : map.areas.entrySet()) {
            String key = e.getKey();
            ExploredArea area = e.getValue();
            List<Long> all = new ArrayList<>(area.chunks.keySet());
            for (int from = 0; from < all.size(); from += 1000) {
                List<Long> keys = all.subList(from, Math.min(all.size(), from + 1000));
                MapPayload land = chunks(area, 0, keys);
                parts.add(Msg.build(Msg.C_CARRY, out -> {
                    out.writeByte(Msg.CARRY_LAND);
                    out.writeUTF(key);
                    out.write(land.body(), 1, land.body().length - 1);
                }));
            }
        }
        for (Map.Entry<String, List<Pin>> e : map.pins.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            parts.add(Msg.build(Msg.C_CARRY, out -> {
                out.writeByte(Msg.CARRY_PINS);
                out.writeUTF(e.getKey());
                out.writeInt(e.getValue().size());
                for (Pin pin : e.getValue()) pin.write(out);
            }));
        }
        for (Map.Entry<String, List<Stroke>> e : map.ink.entrySet()) {
            for (MapPayload part : ink(e.getValue(), false)) {
                parts.add(Msg.build(Msg.C_CARRY, out -> {
                    out.writeByte(Msg.CARRY_INK);
                    out.writeUTF(e.getKey());
                    out.write(part.body(), 1, part.body().length - 1);
                }));
            }
        }
        parts.add(Msg.build(Msg.C_CARRY, out -> out.writeByte(Msg.CARRY_DONE)));
        return parts;
    }

    public static MapPayload pins(List<Pin> pins, int tracked) {
        return Msg.build(Msg.S_PINS, out -> {
            out.writeInt(pins.size());
            for (Pin pin : pins) pin.write(out);
            out.writeInt(tracked);
        });
    }

    /** In parts that fit into a message. {@code all}: the first part replaces what was there. */
    public static List<MapPayload> ink(List<Stroke> lines, boolean all) {
        List<MapPayload> parts = new ArrayList<>();
        int at = 0;
        do {
            int from = at, size = 0;
            while (at < lines.size() && size < 60000) size += lines.get(at++).points().length * 4 + 6;
            List<Stroke> part = lines.subList(from, at);
            boolean first = all && from == 0;
            parts.add(Msg.build(Msg.S_INK, out -> {
                out.writeBoolean(first);
                out.writeInt(part.size());
                for (Stroke line : part) line.write(out);
            }));
        } while (at < lines.size());
        return parts;
    }

    /** All the regions of a dimension, in parts that fit into a message; the first part replaces what was there. */
    public static List<MapPayload> regions(List<MapRegion> regions) {
        List<MapPayload> parts = new ArrayList<>();
        int at = 0;
        do {
            int from = at, size = 0;
            while (at < regions.size() && size < 400000) for (float[] line : regions.get(at++).outlines()) size += line.length * 4 + 4;
            List<MapRegion> part = regions.subList(from, at);
            parts.add(Msg.build(Msg.S_REGIONS, out -> {
                out.writeBoolean(from == 0);
                out.writeInt(part.size());
                for (MapRegion region : part) region.write(out);
            }));
        } while (at < regions.size());
        return parts;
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
