package ol1v3.wayfarermap.server;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import ol1v3.wayfarermap.WayfarerMap;
import ol1v3.wayfarermap.data.ChunkKey;
import ol1v3.wayfarermap.data.ExploredArea;

/**
 * How high the land is just beyond what a player has explored, so a mountain's shape goes on past the edge of the
 * map: four heights a chunk, read from the chunk where it is loaded, else worked out by the world generator on a
 * thread of its own (a fraction of a millisecond a height). Never saved: it is quick to find again.
 */
public final class Outskirts {
    /** How many chunks out. The client lets the land sink back into the paper over the last of them. */
    public static final int REACH = 6;
    private static final int BATCH = 256;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Wayfarer Map heights");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    /** One player's, in the dimension they are in. */
    public static final class Surroundings {
        /** Chunk to four heights, see {@link #pack}. */
        public final Long2IntOpenHashMap heights = new Long2IntOpenHashMap();
        private final LongLinkedOpenHashSet wanted = new LongLinkedOpenHashSet();
        private final ConcurrentLinkedQueue<long[]> found = new ConcurrentLinkedQueue<>();
        private volatile boolean working;
        private volatile boolean dropped;

        /** Looks for everything missing around all of the map, what is nearest to the player first. */
        public void scan(ExploredArea area, int chunkX, int chunkZ) {
            for (long key : area.chunks.keySet()) {
                int x = ChunkKey.x(key), z = ChunkKey.z(key);
                if (area.get(x - 1, z) == null || area.get(x + 1, z) == null || area.get(x, z - 1) == null || area.get(x, z + 1) == null) around(area, x, z);
            }
            LongArrayList sorted = new LongArrayList(wanted);
            sorted.sort((a, b) -> Long.compare(distance(a, chunkX, chunkZ), distance(b, chunkX, chunkZ)));
            wanted.clear();
            wanted.addAll(sorted);
        }

        private static long distance(long key, int x, int z) {
            long dx = ChunkKey.x(key) - x, dz = ChunkKey.z(key) - z;
            return dx * dx + dz * dz;
        }

        /** A chunk was explored: what is around it is wanted next. */
        public void explored(ExploredArea area, int x, int z) {
            heights.remove(ChunkKey.of(x, z));
            wanted.remove(ChunkKey.of(x, z));
            around(area, x, z);
        }

        private void around(ExploredArea area, int x, int z) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                for (int dx = -REACH; dx <= REACH; dx++) {
                    if (dx * dx + dz * dz > REACH * REACH) continue;
                    long key = ChunkKey.of(x + dx, z + dz);
                    if (!area.chunks.containsKey(key) && !heights.containsKey(key)) wanted.addAndMoveToFirst(key);
                }
            }
        }

        public void drop() {
            dropped = true;
        }

        /** Takes in what the worker found and hands it more; returns the chunks that are new. */
        public LongArrayList work(Level level, ExploredArea area) {
            LongArrayList fresh = new LongArrayList();
            long[] pair;
            while ((pair = found.poll()) != null) keep(area, pair[0], (int) pair[1], fresh);
            if (working || wanted.isEmpty()) return fresh;
            LongArrayList far = new LongArrayList();
            for (int i = 0; i < BATCH && !wanted.isEmpty(); i++) {
                long key = wanted.removeFirstLong();
                LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkKey.x(key), ChunkKey.z(key));
                if (chunk == null) far.add(key);
                else keep(area, key, pack(level.getMinY(), (x, z) -> chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15), key), fresh);
            }
            if (far.isEmpty()) return fresh;
            if (!(level instanceof ServerLevel world)) {
                // a client has no generator: it looks again later, in case the chunk is loaded by then
                for (long key : far) wanted.add(key);
                return fresh;
            }
            working = true;
            var generator = world.getChunkSource().getGenerator();
            var random = world.getChunkSource().randomState();
            int minY = level.getMinY();
            WORKER.execute(() -> {
                try {
                    for (int i = 0; i < far.size() && !dropped; i++) {
                        long key = far.getLong(i);
                        found.add(new long[] {key, pack(minY, (x, z) -> generator.getFirstOccupiedHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, random), key)});
                    }
                } catch (Throwable t) {
                    WayfarerMap.LOG.warn("Could not work out the land around a map", t);
                } finally {
                    working = false;
                }
            });
            return fresh;
        }

        private void keep(ExploredArea area, long key, int packed, LongArrayList fresh) {
            if (area.chunks.containsKey(key)) return;
            heights.put(key, packed);
            fresh.add(key);
        }
    }

    private interface Height {
        int at(int x, int z);
    }

    private Outskirts() {
    }

    /** The heights at (4, 4), (12, 4), (4, 12) and (12, 12), a byte each, halved, above the bottom of the world. */
    private static int pack(int minY, Height height, long key) {
        int bits = 0;
        for (int i = 0; i < 4; i++) {
            int y = height.at(ChunkKey.x(key) * 16 + 4 + (i & 1) * 8, ChunkKey.z(key) * 16 + 4 + (i >> 1) * 8);
            bits |= Math.clamp((y - minY) >> 1, 0, 255) << i * 8;
        }
        return bits;
    }
}
