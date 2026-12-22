package ol1v3.landsyn.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import ol1v3.landsyn.Landsyn;
import ol1v3.landsyn.client.ClientMap;
import ol1v3.landsyn.client.palette.BiomePalette;
import ol1v3.landsyn.client.palette.Palettes;
import ol1v3.landsyn.data.ChunkKey;
import ol1v3.landsyn.data.ChunkSummary;
import ol1v3.landsyn.server.Layers;

/**
 * Painted region textures: painted on a worker thread when first seen or when their chunks change, uploaded on the
 * render thread, the least recently drawn ones freed beyond a budget. The old texture stays on screen until the new
 * painting is ready, so the map never flickers.
 */
public final class RegionCache {
    public static final class Region {
        public final int rx, rz;
        GpuImage paint, mask;
        float[] heights, trees;
        /** The highest ground, for how much screen the region can cover. */
        float top;
        /** From each of the four sides, see {@link #order}; made when first looked at from there. */
        private final TreeOrder[] orders = new TreeOrder[4];
        /** Its heights on the graphics card ({@link Relief}), and the heights they were made from. */
        com.mojang.renderpearl.api.buffers.GpuBuffer relief;
        float[] reliefOf;
        /** Its trees' corners on the graphics card, and their orders by side ({@link #order}). */
        com.mojang.renderpearl.api.buffers.GpuBuffer treeMesh;
        final com.mojang.renderpearl.api.buffers.GpuBuffer[] treeIndices = new com.mojang.renderpearl.api.buffers.GpuBuffer[4];
        float[] treesOf;
        boolean dirty = true;
        boolean painting;
        int stamp;

        Region(int rx, int rz) {
            this.rx = rx;
            this.rz = rz;
        }

        public com.mojang.renderpearl.api.textures.GpuTextureView paintView() {
            return paint.view;
        }

        public com.mojang.renderpearl.api.textures.GpuTextureView maskView() {
            return mask.view;
        }

        public boolean ready() {
            return paint != null;
        }

        /** The trees from the furthest to the nearest, for a {@link MapView} with these strips. */
        TreeOrder order(boolean stripsAlongZ, boolean nearerUp) {
            int side = (stripsAlongZ ? 2 : 0) + (nearerUp ? 0 : 1);
            if (orders[side] == null) orders[side] = TreeOrder.of(trees, stripsAlongZ ? 0 : 1, nearerUp);
            return orders[side];
        }

        void close() {
            if (paint != null) paint.close();
            if (mask != null) mask.close();
            paint = mask = null;
            if (relief != null) relief.close();
            relief = null;
            reliefOf = null;
            closeTrees();
            treesOf = null;
        }

        void closeTrees() {
            if (treeMesh != null) treeMesh.close();
            treeMesh = null;
            for (int i = 0; i < treeIndices.length; i++) {
                if (treeIndices[i] != null) treeIndices[i].close();
                treeIndices[i] = null;
            }
        }
    }

    /** Where in the list of trees each one starts, furthest first, and where in that each band begins (and the last ends). */
    record TreeOrder(int[] trees, int[] bands) {
        static TreeOrder of(float[] trees, int coordinate, boolean nearerUp) {
            float size = RegionPainter.REGION_BLOCKS;
            int count = trees.length / RegionPainter.TREE;
            // how near, in 1/64 blocks, above the index: sorts without boxing
            long[] keys = new long[count];
            for (int i = 0; i < count; i++) {
                float at = Math.clamp(trees[i * RegionPainter.TREE + coordinate], 0f, size - 0.1f);
                keys[i] = (long) ((nearerUp ? at : size - 0.1f - at) * 64) << 32 | i;
            }
            java.util.Arrays.sort(keys);
            int[] sorted = new int[count], bands = new int[MapMesh.BANDS + 1];
            int band = 0;
            for (int i = 0; i < count; i++) {
                int in = (int) ((keys[i] >>> 32) / 64f * MapMesh.BANDS / size);
                while (band < in) bands[++band] = i;
                sorted[i] = (int) keys[i] * RegionPainter.TREE;
            }
            while (band < MapMesh.BANDS) bands[++band] = count;
            return new TreeOrder(sorted, bands);
        }
    }

    private static final int BUDGET = 160;
    private static final int MAX_JOBS = Math.clamp(Runtime.getRuntime().availableProcessors() / 3, 2, 4);
    private static final Long2ObjectLinkedOpenHashMap<Region> REGIONS = new Long2ObjectLinkedOpenHashMap<>();
    private static final LongOpenHashSet EXISTING = new LongOpenHashSet();
    private record Done(long key, RegionPainter.Result result) {
    }

    private static final ConcurrentLinkedQueue<Done> DONE = new ConcurrentLinkedQueue<>();
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(MAX_JOBS, r -> {
        Thread t = new Thread(r, "Landsýn painter");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });
    private static final java.util.concurrent.atomic.AtomicInteger JOBS = new java.util.concurrent.atomic.AtomicInteger();
    private static int generation;
    private static int frame;

    private RegionCache() {
    }

    public static GpuSampler paintSampler() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, true);
    }

    public static GpuSampler maskSampler() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
    }

    /** A region on the sheet that is looked at. */
    private static long key(int rx, int rz) {
        return key(ClientMap.layer(), rx, rz);
    }

    /** Regions lie within 18 bits, above them there is room for the sheet. */
    private static long key(int layer, int rx, int rz) {
        return ChunkKey.of(rx + (layer << 24), rz);
    }

    /** Called for every chunk that arrives: the regions that show it (its own and, near a border, the next) repaint. */
    public static void chunkChanged(int layer, int chunkX, int chunkZ) {
        int n = RegionPainter.REGION_CHUNKS, m = RegionPainter.MARGIN;
        int rx0 = Math.floorDiv(chunkX - m, n), rx1 = Math.floorDiv(chunkX + m, n);
        int rz0 = Math.floorDiv(chunkZ - m, n), rz1 = Math.floorDiv(chunkZ + m, n);
        for (int rz = rz0; rz <= rz1; rz++) {
            for (int rx = rx0; rx <= rx1; rx++) {
                long key = key(layer, rx, rz);
                EXISTING.add(key);
                Region r = REGIONS.get(key);
                if (r != null) r.dirty = true;
            }
        }
    }

    /** A chunk was explored: the hills around it stand higher, up to a few chunks away. */
    public static void explored(int layer, int chunkX, int chunkZ) {
        chunkChanged(layer, chunkX, chunkZ);
        int n = RegionPainter.REGION_CHUNKS, m = RegionPainter.SINK + 1;
        for (int i = 0; i < 4; i++) {
            Region r = REGIONS.get(key(layer, Math.floorDiv(chunkX + ((i & 1) * 2 - 1) * m, n), Math.floorDiv(chunkZ + ((i >> 1) * 2 - 1) * m, n)));
            if (r != null) r.dirty = true;
        }
    }

    /** Whether any chunk near this region is explored. */
    public static boolean exists(int rx, int rz) {
        return EXISTING.contains(key(rx, rz));
    }

    public static void clear() {
        for (Region r : REGIONS.values()) r.close();
        REGIONS.clear();
        EXISTING.clear();
        DONE.clear();
        generation++;
        for (int i = 0; i < Layers.MOST; i++) for (long key : ClientMap.chunks(i).keySet()) chunkChanged(i, ChunkKey.x(key), ChunkKey.z(key));
        for (long key : ClientMap.GLIMPSES.keySet()) chunkChanged(0, ChunkKey.x(key), ChunkKey.z(key));
        for (long key : ClientMap.OUTSKIRTS.keySet()) chunkChanged(0, ChunkKey.x(key), ChunkKey.z(key));
    }

    /** Palettes changed (a resource pack): repaint everything, keeping the old pictures until then. */
    public static void repaintAll() {
        for (Region r : REGIONS.values()) r.dirty = true;
    }

    /** Once per frame before drawing: uploads finished paintings. */
    public static void beginFrame() {
        frame++;
        Done done;
        int uploads = 0;
        while (uploads < 4 && (done = DONE.poll()) != null) {
            RegionPainter.Result result = done.result;
            Region r = REGIONS.get(done.key);
            if (r == null) continue;
            r.painting = false;
            if (result.paint() == null) continue;
            try {
                if (r.paint == null) {
                    r.paint = new GpuImage("landsyn region " + r.rx + "," + r.rz, RegionPainter.REGION_BLOCKS, 6);
                    r.mask = new GpuImage("landsyn mask " + r.rx + "," + r.rz, RegionPainter.MASK, 1);
                }
                r.paint.upload(result.paint());
                r.mask.upload(result.mask());
                if (result.hollow()) ClientMap.sawVoid();
                r.heights = result.heights();
                r.trees = result.trees();
                r.top = 0;
                for (float h : r.heights) r.top = Math.max(r.top, h);
                java.util.Arrays.fill(r.orders, null);
            } catch (Exception e) {
                Landsyn.LOG.error("Could not upload map region {},{}", r.rx, r.rz, e);
            }
            uploads++;
        }
    }

    /** The region to draw this frame (null when nothing near it is explored); starts painting it when needed. */
    public static Region get(int rx, int rz) {
        long key = key(rx, rz);
        if (!EXISTING.contains(key)) return null;
        Region r = REGIONS.getAndMoveToLast(key);
        if (r == null) {
            r = new Region(rx, rz);
            REGIONS.putAndMoveToLast(key, r);
            evict();
        }
        r.stamp = frame;
        if (r.dirty && !r.painting && JOBS.get() < MAX_JOBS) schedule(key, r);
        return r;
    }

    private static void schedule(long key, Region r) {
        r.dirty = false;
        r.painting = true;
        JOBS.incrementAndGet();
        RegionPainter.Snapshot snapshot = snapshot(r.rx, r.rz);
        int gen = generation;
        WORKERS.execute(() -> {
            RegionPainter.Result result;
            try {
                result = RegionPainter.paint(snapshot);
            } catch (Throwable t) {
                Landsyn.LOG.error("Could not paint map region {},{}", snapshot.rx(), snapshot.rz(), t);
                result = new RegionPainter.Result(snapshot.rx(), snapshot.rz(), null, null, null, null, false);
            }
            JOBS.decrementAndGet();
            if (gen == generation) DONE.add(new Done(key, result));
        });
    }

    /** Everything the painter needs to know about a region, copied so it can work on another thread. */
    public static RegionPainter.Snapshot snapshot(int rx, int rz) {
        int g = RegionPainter.GRID;
        ChunkSummary[] chunks = new ChunkSummary[g * g];
        BiomePalette[] palettes = new BiomePalette[g * g];
        int[] glimpses = new int[g * g], outskirts = new int[g * g];
        float[] standing = new float[g * g];
        int baseX = rx * RegionPainter.REGION_CHUNKS - RegionPainter.MARGIN;
        int baseZ = rz * RegionPainter.REGION_CHUNKS - RegionPainter.MARGIN;
        for (int z = 0; z < g; z++) {
            for (int x = 0; x < g; x++) {
                ChunkSummary c = ClientMap.chunk(baseX + x, baseZ + z);
                chunks[x + z * g] = c;
                if (c != null) palettes[x + z * g] = Palettes.get(c.biome);
                else glimpses[x + z * g] = ClientMap.GLIMPSES.get(ChunkKey.of(baseX + x, baseZ + z));
                if (c != null) standing[x + z * g] = 1;
                else if (ClientMap.OUTSKIRTS.containsKey(ChunkKey.of(baseX + x, baseZ + z))) {
                    outskirts[x + z * g] = ClientMap.OUTSKIRTS.get(ChunkKey.of(baseX + x, baseZ + z));
                    standing[x + z * g] = standing(baseX + x, baseZ + z);
                }
            }
        }
        var level = Minecraft.getInstance().level;
        return new RegionPainter.Snapshot(rx, rz, ClientMap.minY, level == null ? 63 : level.getSeaLevel(), chunks, palettes, glimpses, outskirts, standing, ClientMap.layered());
    }

    /** How much of its height an unexplored chunk shows: all of it next to what is explored, less further out. */
    private static float standing(int chunkX, int chunkZ) {
        int reach = RegionPainter.SINK, nearest = (reach + 1) * (reach + 1);
        for (int dz = -reach; dz <= reach; dz++) {
            for (int dx = -reach; dx <= reach; dx++) {
                int d = dx * dx + dz * dz;
                if (d < nearest && ClientMap.chunk(chunkX + dx, chunkZ + dz) != null) nearest = d;
            }
        }
        float t = Math.clamp(((float) Math.sqrt(nearest) - 2) / (reach - 1.5f), 0f, 1f);
        // above 0, however little: its heights are known
        return Math.max(0.001f, 1 - t * t * (3 - 2 * t));
    }

    /** The painted ground above the sea at a place; 0 where nothing is painted (yet). */
    public static float ground(double wx, double wz) {
        int size = RegionPainter.REGION_BLOCKS;
        int rx = (int) Math.floor(wx / size), rz = (int) Math.floor(wz / size);
        Region r = REGIONS.get(key(rx, rz));
        return r == null || r.heights == null ? 0 : RegionPainter.sample(r.heights, (float) (wx - (double) rx * size), (float) (wz - (double) rz * size));
    }

    /** Paints what lies around a place ahead of time, so the map is ready when it opens. */
    public static void prepare(double wx, double wz) {
        beginFrame();
        int size = RegionPainter.REGION_BLOCKS;
        int rx = (int) Math.floor((wx - size / 2.0) / size), rz = (int) Math.floor((wz - size / 2.0) / size);
        for (int i = 0; i < 4; i++) get(rx + (i & 1), rz + (i >> 1));
    }

    private static void evict() {
        while (REGIONS.size() > BUDGET) {
            Region oldest = REGIONS.get(REGIONS.firstLongKey());
            if (oldest.stamp == frame || oldest.painting) break;
            REGIONS.removeFirst().close();
        }
    }

    /** How many regions on screen are still waiting to be painted (for the playtest and the loading hint). */
    public static int pending() {
        int n = JOBS.get();
        for (Region r : REGIONS.values()) if (r.dirty && r.stamp == frame) n++;
        return n;
    }
}
