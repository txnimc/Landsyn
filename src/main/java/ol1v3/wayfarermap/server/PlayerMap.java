package ol1v3.wayfarermap.server;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import ol1v3.wayfarermap.data.ExploredArea;
import ol1v3.wayfarermap.data.Landmark;
import ol1v3.wayfarermap.data.Pin;

/** Everything the server keeps for one player's map. */
public final class PlayerMap {
    private static final int VERSION = 1;

    public final Map<String, ExploredArea> areas = new HashMap<>();
    public final Map<String, List<Pin>> pins = new HashMap<>();
    public final List<Landmark> landmarks = new ArrayList<>();
    public boolean visibleToOthers = true;
    public int nextPinId = 1;
    public boolean dirty;

    /** Transient: game time each chunk was last sampled, per dimension, so nearby chunks are refreshed now and then. */
    public final Map<String, Long2LongOpenHashMap> sampledAt = new HashMap<>();

    public ExploredArea area(String dimension) {
        return areas.computeIfAbsent(dimension, d -> new ExploredArea());
    }

    public List<Pin> pins(String dimension) {
        return pins.computeIfAbsent(dimension, d -> new ArrayList<>());
    }

    public Long2LongOpenHashMap sampled(String dimension) {
        return sampledAt.computeIfAbsent(dimension, d -> new Long2LongOpenHashMap());
    }

    public void write(DataOutput out) throws IOException {
        out.writeInt(VERSION);
        out.writeBoolean(visibleToOthers);
        out.writeInt(nextPinId);
        out.writeInt(areas.size());
        for (Map.Entry<String, ExploredArea> e : areas.entrySet()) {
            out.writeUTF(e.getKey());
            e.getValue().write(out);
        }
        out.writeInt(pins.size());
        for (Map.Entry<String, List<Pin>> e : pins.entrySet()) {
            out.writeUTF(e.getKey());
            out.writeInt(e.getValue().size());
            for (Pin pin : e.getValue()) pin.write(out);
        }
        out.writeInt(landmarks.size());
        for (Landmark landmark : landmarks) landmark.write(out);
    }

    public static PlayerMap read(DataInput in) throws IOException {
        PlayerMap map = new PlayerMap();
        int version = in.readInt();
        if (version > VERSION) throw new IOException("map saved by a newer version (" + version + ")");
        map.visibleToOthers = in.readBoolean();
        map.nextPinId = in.readInt();
        int areas = in.readInt();
        for (int i = 0; i < areas; i++) map.areas.put(in.readUTF(), ExploredArea.read(in));
        int pinDims = in.readInt();
        for (int i = 0; i < pinDims; i++) {
            String dim = in.readUTF();
            int count = in.readInt();
            List<Pin> list = new ArrayList<>(count);
            for (int j = 0; j < count; j++) list.add(Pin.read(in));
            map.pins.put(dim, list);
        }
        int landmarks = in.readInt();
        for (int i = 0; i < landmarks; i++) map.landmarks.add(Landmark.read(in));
        return map;
    }
}
