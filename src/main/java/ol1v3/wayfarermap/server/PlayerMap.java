package ol1v3.wayfarermap.server;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import ol1v3.wayfarermap.WayfarerMap;
import ol1v3.wayfarermap.data.ExploredArea;
import ol1v3.wayfarermap.data.Landmark;
import ol1v3.wayfarermap.data.ChunkSummary;
import ol1v3.wayfarermap.data.Pin;
import ol1v3.wayfarermap.data.PinType;
import ol1v3.wayfarermap.data.Rumour;
import ol1v3.wayfarermap.data.Stroke;
import org.jspecify.annotations.Nullable;

/** Everything the server keeps for one player's map. */
public final class PlayerMap {
    private static final int VERSION = 6;

    public final Map<String, ExploredArea> areas = new HashMap<>();
    public final Map<String, List<Pin>> pins = new HashMap<>();
    /** Lines drawn in ink, per dimension. */
    public final Map<String, List<Stroke>> ink = new HashMap<>();
    public final List<Landmark> landmarks = new ArrayList<>();
    public final List<Rumour> rumours = new ArrayList<>();
    /** Land seen from a height but not walked, per dimension: chunk to {@link Glimpses#pack}. */
    public final Map<String, Long2IntOpenHashMap> glimpses = new HashMap<>();
    /** The last death whose grave was visited, as text; a new death reads differently. */
    public String deathSeen = "";
    /** Where the last boat or mount was left; null while riding or when there is none. */
    public @Nullable Mooring mooring;
    /** Where the player last slept; only used where the client keeps the map itself, a server knows better. */
    public @Nullable Home home;
    public boolean visibleToOthers = true;
    public int nextPinId = 1;
    /** The pin shown on the locator bar, 0 for none. */
    public int trackedPin;
    public boolean dirty;
    /** Transient: where an unreadable or newer map file was moved when this one was started instead, to say so once. */
    public @Nullable Path setAside;
    /** Transient: true when a file that could not be read is still where this map would be saved. */
    boolean unsaved;

    /** A map saved by a newer version of the mod. */
    static final class NewerMap extends IOException {
        NewerMap(int version) {
            super("map saved by a newer version (" + version + ", this one reads up to " + VERSION + ")");
        }
    }

    /** Transient: game time each chunk was last sampled, per dimension, so nearby chunks are refreshed now and then. */
    public final Map<String, Long2LongOpenHashMap> sampledAt = new HashMap<>();

    /** Transient: the vehicle being ridden right now, and how far the look around from a height has got. */
    @Nullable Mooring riding;
    int lookCursor;
    int lastPing = -100;

    public record Home(String dimension, int x, int z) {
    }

    /** A boat or mount left behind; {@code kind} is boat or mount. */
    public record Mooring(String dimension, int x, int z, String kind, UUID entity) {
    }

    // ---- pins ----

    public boolean addPin(String dim, int x, int z, int type, String label) {
        if (pins(dim).size() >= 500) return false;
        return pins(dim).add(new Pin(nextPinId++, x, z, PinType.of(type).ordinal(), clean(label), false)) && change();
    }

    public boolean removePin(String dim, int id) {
        if (!pins(dim).removeIf(pin -> pin.id() == id)) return false;
        if (trackedPin == id) trackedPin = 0;
        return change();
    }

    public boolean crossPin(String dim, int id) {
        pins(dim).replaceAll(pin -> pin.id() == id ? pin.withCrossed(!pin.crossed()) : pin);
        return change();
    }

    /** Moves and renames. */
    public boolean editPin(String dim, int id, int x, int z, String label) {
        pins(dim).replaceAll(pin -> pin.id() == id ? new Pin(id, x, z, pin.type(), clean(label), pin.crossed()) : pin);
        return change();
    }

    public boolean trackPin(int id) {
        trackedPin = id;
        return change();
    }

    /** Keeps a line and gives it its number; null when there are too many already. */
    public @Nullable Stroke draw(String dim, Stroke line) {
        List<Stroke> lines = ink(dim);
        if (!line.sound() || lines.size() >= MOST_INK) return null;
        Stroke kept = line.withId(nextPinId++);
        lines.add(kept);
        dirty = true;
        return kept;
    }

    public boolean erase(String dim, int id) {
        return ink(dim).removeIf(line -> line.id() == id) && change();
    }

    private static final int MOST_INK = 3000;

    private static String clean(String label) {
        return label.length() > 40 ? label.substring(0, 40) : label;
    }

    private boolean change() {
        dirty = true;
        return true;
    }

    /** Adds a rumour unless the player already knows the place. */
    public boolean addRumour(String id, String dimension, int x, int z, int sketchX, int sketchZ, String icon, String label) {
        for (Rumour r : rumours) if (r.id().equals(id)) return false;
        for (Landmark l : landmarks) if (l.id().equals(id)) return false;
        return rumours.add(new Rumour(id, dimension, x, z, sketchX, sketchZ, icon, label)) && change();
    }

    public void reveal(Landmark landmark) {
        landmarks.removeIf(l -> l.id().equals(landmark.id()));
        landmarks.add(landmark);
        dirty = true;
    }

    public Long2IntOpenHashMap glimpses(String dimension) {
        return glimpses.computeIfAbsent(dimension, d -> new Long2IntOpenHashMap());
    }

    public ExploredArea area(String dimension) {
        return areas.computeIfAbsent(dimension, d -> new ExploredArea());
    }

    public List<Pin> pins(String dimension) {
        return pins.computeIfAbsent(dimension, d -> new ArrayList<>());
    }

    public List<Stroke> ink(String dimension) {
        return ink.computeIfAbsent(dimension, d -> new ArrayList<>());
    }

    public Long2LongOpenHashMap sampled(String dimension) {
        return sampledAt.computeIfAbsent(dimension, d -> new Long2LongOpenHashMap());
    }

    // ---- files ----

    public static PlayerMap load(Path file) {
        if (!Files.isRegularFile(file)) return new PlayerMap();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            return read(in);
        } catch (Exception e) {
            // moved, never copied: the new map is saved where it was and must not write over it
            boolean newer = e instanceof NewerMap;
            String stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
            Path aside = file.resolveSibling(file.getFileName() + (newer ? ".newer-" : ".broken-") + stamp);
            for (int n = 2; Files.exists(aside); n++) aside = file.resolveSibling(file.getFileName() + (newer ? ".newer-" : ".broken-") + stamp + "-" + n);
            PlayerMap fresh = new PlayerMap();
            try {
                Files.move(file, aside);
                fresh.setAside = aside;
                WayfarerMap.LOG.error("Could not read the map {}: starting a new one, the old file is kept as {}", file, aside.getFileName(), e);
            } catch (Exception moving) {
                // it can't be put aside, so it must not be saved over: this map stays in memory only
                fresh.unsaved = true;
                WayfarerMap.LOG.error("Could not read the map {}, nor move it aside: starting a new one that is not saved", file, e);
            }
            return fresh;
        }
    }

    /** Copies the map at once; packing and writing it can be left to another thread, in order. */
    public void save(Path file, boolean background) {
        if (unsaved) return;
        ByteArrayOutputStream copy = new ByteArrayOutputStream(1 << 16);
        try {
            write(new DataOutputStream(copy));
        } catch (IOException e) {
            WayfarerMap.LOG.error("Could not save the map {}", file, e);
            return;
        }
        dirty = false;
        var done = SAVER.submit(() -> store(copy, file));
        if (background) return;
        try {
            done.get();
        } catch (Exception e) {
            WayfarerMap.LOG.error("Could not save the map {}", file, e);
        }
    }

    private static final ExecutorService SAVER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Wayfarer Map saving");
        t.setDaemon(true);
        return t;
    });

    private static void store(ByteArrayOutputStream copy, Path file) {
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(temp))) {
                copy.writeTo(out);
            }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            WayfarerMap.LOG.error("Could not save the map {}", file, e);
        }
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
        out.writeInt(rumours.size());
        for (Rumour rumour : rumours) rumour.write(out);
        out.writeInt(glimpses.size());
        for (Map.Entry<String, Long2IntOpenHashMap> e : glimpses.entrySet()) {
            out.writeUTF(e.getKey());
            out.writeInt(e.getValue().size());
            for (Long2IntMap.Entry g : e.getValue().long2IntEntrySet()) {
                out.writeLong(g.getLongKey());
                out.writeInt(g.getIntValue());
            }
        }
        out.writeUTF(deathSeen);
        out.writeBoolean(mooring != null);
        if (mooring != null) {
            out.writeUTF(mooring.dimension);
            out.writeInt(mooring.x);
            out.writeInt(mooring.z);
            out.writeUTF(mooring.kind);
            out.writeLong(mooring.entity.getMostSignificantBits());
            out.writeLong(mooring.entity.getLeastSignificantBits());
        }
        out.writeInt(trackedPin);
        out.writeBoolean(home != null);
        if (home != null) {
            out.writeUTF(home.dimension);
            out.writeInt(home.x);
            out.writeInt(home.z);
        }
        out.writeInt(ink.size());
        for (Map.Entry<String, List<Stroke>> e : ink.entrySet()) {
            out.writeUTF(e.getKey());
            out.writeInt(e.getValue().size());
            for (Stroke line : e.getValue()) line.write(out);
        }
    }

    /** Maps before version 3 saw the block under the surface: the dirt below the grass. Right until walked past again. */
    private static void regrow(ChunkSummary chunk) {
        for (int i = ChunkSummary.OFF_SURFACE; i < ChunkSummary.OFF_WATER; i++)
            if (chunk.data[i] == net.minecraft.world.level.material.MapColor.DIRT.id) chunk.data[i] = (byte) net.minecraft.world.level.material.MapColor.GRASS.id;
    }

    public static PlayerMap read(DataInput in) throws IOException {
        PlayerMap map = new PlayerMap();
        int version = in.readInt();
        if (version > VERSION) throw new NewerMap(version);
        map.visibleToOthers = in.readBoolean();
        map.nextPinId = in.readInt();
        int areas = in.readInt();
        for (int i = 0; i < areas; i++) map.areas.put(in.readUTF(), ExploredArea.read(in));
        if (version < 3) for (ExploredArea area : map.areas.values()) for (ChunkSummary chunk : area.chunks.values()) regrow(chunk);
        int pinDims = in.readInt();
        for (int i = 0; i < pinDims; i++) {
            String dim = in.readUTF();
            int count = in.readInt();
            List<Pin> list = new ArrayList<>(count);
            for (int j = 0; j < count; j++) list.add(Pin.read(in, version >= 2));
            map.pins.put(dim, list);
        }
        int landmarks = in.readInt();
        for (int i = 0; i < landmarks; i++) map.landmarks.add(Landmark.read(in));
        if (version >= 2) {
            int rumours = in.readInt();
            for (int i = 0; i < rumours; i++) map.rumours.add(Rumour.read(in));
            int dims = in.readInt();
            for (int i = 0; i < dims; i++) {
                Long2IntOpenHashMap seen = map.glimpses(in.readUTF());
                int count = in.readInt();
                for (int j = 0; j < count; j++) seen.put(in.readLong(), in.readInt());
            }
            map.deathSeen = in.readUTF();
            if (in.readBoolean())
                map.mooring = new Mooring(in.readUTF(), in.readInt(), in.readInt(), in.readUTF(), new UUID(in.readLong(), in.readLong()));
        }
        if (version >= 4) map.trackedPin = in.readInt();
        if (version >= 5 && in.readBoolean()) map.home = new Home(in.readUTF(), in.readInt(), in.readInt());
        if (version >= 6) {
            int dims = in.readInt();
            for (int i = 0; i < dims; i++) {
                List<Stroke> lines = map.ink(in.readUTF());
                int count = in.readInt();
                for (int j = 0; j < count; j++) lines.add(Stroke.read(in));
            }
        }
        return map;
    }
}
