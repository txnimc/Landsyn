package ol1v3.wayfarermap.server;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import ol1v3.wayfarermap.WayfarerMap;
import ol1v3.wayfarermap.data.ExploredArea;

/**
 * The charts kept on each cartography table: every player who shares their map with a table adds to it and learns
 * what others left there. One file per table in {@code <world>/wayfarer_map/tables/}, read when first used.
 */
public final class CartographyTables {
    private static final Map<String, Map<String, ExploredArea>> TABLES = new HashMap<>();
    private static final Set<String> DIRTY = new HashSet<>();
    /** Saved as its negative before the count, so that files from before there was a version (a count) read as 1. */
    private static final int VERSION = 2;
    private static final Set<String> UNSAVED = new HashSet<>();

    private CartographyTables() {
    }

    static void clear() {
        TABLES.clear();
        DIRTY.clear();
        UNSAVED.clear();
    }

    private static String key(ServerLevel level, BlockPos pos) {
        String dim = level.dimension().identifier().toString().replace(':', '_').replace('/', '_');
        return dim + "_" + pos.getX() + "_" + pos.getY() + "_" + pos.getZ();
    }

    public static Map<String, ExploredArea> get(ServerLevel level, BlockPos pos) {
        return TABLES.computeIfAbsent(key(level, pos), CartographyTables::load);
    }

    public static void markDirty(ServerLevel level, BlockPos pos) {
        DIRTY.add(key(level, pos));
    }

    private static Path file(String key) {
        return ServerMaps.dataDir().resolve("tables").resolve(key + ".dat");
    }

    private static Map<String, ExploredArea> load(String key) {
        Map<String, ExploredArea> areas = new HashMap<>();
        Path file = file(key);
        if (!Files.isRegularFile(file)) return areas;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            int first = in.readInt(), version = first < 0 ? -first : 1;
            if (version > VERSION) throw new java.io.IOException("saved by a newer version (" + version + ")");
            int count = first < 0 ? in.readInt() : first;
            for (int i = 0; i < count; i++) areas.put(in.readUTF(), ExploredArea.read(in));
        } catch (Exception e) {
            areas.clear();
            // moved, so the next save can't write over it; if it can't be moved, this table is not saved
            Path aside = file.resolveSibling(key + ".dat.unread-" + System.currentTimeMillis());
            try {
                Files.move(file, aside);
                WayfarerMap.LOG.error("Could not read cartography table {}: starting it empty, the old file is kept as {}", key, aside.getFileName(), e);
            } catch (Exception moving) {
                UNSAVED.add(key);
                WayfarerMap.LOG.error("Could not read cartography table {} nor move it aside: it is not saved", key, e);
            }
        }
        return areas;
    }

    static void saveAll() {
        for (String key : DIRTY) {
            Map<String, ExploredArea> areas = TABLES.get(key);
            if (areas == null || UNSAVED.contains(key)) continue;
            Path file = file(key);
            try {
                Files.createDirectories(file.getParent());
                Path temp = file.resolveSibling(key + ".dat.tmp");
                try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temp))))) {
                    out.writeInt(-VERSION);
                    out.writeInt(areas.size());
                    for (Map.Entry<String, ExploredArea> e : areas.entrySet()) {
                        out.writeUTF(e.getKey());
                        e.getValue().write(out);
                    }
                }
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception e) {
                WayfarerMap.LOG.error("Could not save cartography table {}", key, e);
            }
        }
        DIRTY.clear();
    }
}
