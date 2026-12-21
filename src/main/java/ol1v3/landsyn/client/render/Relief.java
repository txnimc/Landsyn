package ol1v3.landsyn.client.render;

//? if >=26.4 {
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.IndexType;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import net.minecraft.client.gui.render.TextureSetup;
import org.joml.Matrix3x2fc;
import org.lwjgl.system.MemoryUtil;

/// The risen land on the graphics card. Each region's height grid is uploaded once, as it was painted; the vertex shader
/// ({@code map_relief.vsh}) projects it for the view of the moment, so a frame costs a few draws per region instead of
/// tens of thousands of corners worked out on the CPU.
/// <p>
/// The map is drawn by the game's gui renderer, which only knows vertices it is handed every frame. So a band of a
/// region goes into the gui as a stand-in (four vertices nobody sees, in its own pipeline, {@link MapPipelines#RELIEF_STAND_IN})
/// that keeps its place in the gui's order; when the gui gets to it, {@code GuiRendererMixin} draws the real thing
/// instead. The stand-ins queue what to draw in the order the gui builds them, which is the order it draws them.
/// <p>
/// The painter's order is the CPU mesh's: bands from the furthest, strips within a band from the furthest, and along a
/// strip towards where the camera stands. The grid is the same in every region, so these orders are index lists shared
/// by all of them: one for each level of detail, direction of the strips, end they come nearer from and side the camera
/// stands on. Render thread only.
public final class Relief {
    /// Per grid point: its place in the region and height above the sea (x, z, h), and how steep it is and how it faces the light.
    public static final VertexFormat FORMAT = VertexFormat.builder(0)
        .addAttribute("Position", GpuFormat.RGB32_FLOAT)
        .addAttribute("Normal", GpuFormat.RGBA8_SNORM)
        .build();
    private static final int VERTEX = 16;
    /// Per corner of a tree: where it stands (x, z, the ground's height), its colour, how tall (UV0.x), its kind and seed (UV1), which corner (Normal).
    public static final VertexFormat TREE_FORMAT = VertexFormat.builder(0)
        .addAttribute("Position", GpuFormat.RGB32_FLOAT)
        .addAttribute("Color", GpuFormat.RGBA8_UNORM)
        .addAttribute("UV0", GpuFormat.RG32_FLOAT)
        .addAttribute("UV1", GpuFormat.RG16_SINT)
        .addAttribute("Normal", GpuFormat.RGBA8_SNORM)
        .build();
    private static final int TREE_VERTEX = 32;
    /// The push constants of {@code map_relief.vsh}: seven vec4.
    static final int CONSTANTS = 112;
    private static final int N = RegionPainter.HEIGHTS;

    /// One band of one region, as the gui will reach it.
    private record Draw(RegionCache.Region region, TextureSetup textures, boolean trees, int order, int band, int constants) {
    }

    private static final ArrayDeque<Draw> QUEUE = new ArrayDeque<>();
    private static ByteBuffer constants = MemoryUtil.memAlloc(CONSTANTS * 256).order(ByteOrder.nativeOrder());
    private static int used;
    /// Index lists, by level of detail (step 1, 2, 4, 8) and order (8): see {@link #order}.
    private static final GpuBuffer[][] INDICES = new GpuBuffer[4][8];
    /// Where in each list a band begins, and the last one ends, in indices.
    private static final int[][][] BANDS = new int[4][8][];

    private Relief() {
    }

    private static boolean failed;

    /// Whether the graphics card's way works here: once a pipeline fails to compile, the map goes back to the CPU's.
    public static boolean working() {
        return !failed;
    }

    private static com.mojang.renderpearl.api.pipeline.@org.jspecify.annotations.Nullable CompiledRenderPipeline pipeline(RenderPass pass,
                                                                                                                       com.mojang.blaze3d.pipeline.RenderPipeline pipeline) {
        try {
            return RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass());
        } catch (RuntimeException e) {
            if (!failed) ol1v3.landsyn.Landsyn.LOG.error("The map's relief can't be drawn on the graphics card here; drawing it the slow way", e);
            failed = true;
            return null;
        }
    }

    /// At the start of the map's frame: what the last frame queued has all been drawn.
    public static void beginFrame() {
        QUEUE.clear();
        used = 0;
    }

    /// The level of detail for a zoom, in cells of the height grid: the CPU mesh's.
    static int step(float zoom) {
        return zoom > 1.2f ? 8 : zoom > 0.62f ? 4 : zoom > 0.5f ? 2 : 1;
    }

    /// Which painter's order a region needs in this view.
    static int order(MapView view, RegionCache.Region region) {
        int size = RegionPainter.REGION_BLOCKS;
        boolean alongZ = view.stripsAlongZ();
        double origin = alongZ ? (double) region.rz * size : (double) region.rx * size;
        boolean forward = view.standing() > origin + size / 2.0;
        return (alongZ ? 4 : 0) | (view.nearerUp() ? 2 : 0) | (forward ? 1 : 0);
    }

    /// The stand-in for a band of a region: queues the real draw when the gui builds it. The view goes in now, as the
    /// shader's push constants.
    static MapMesh.Content standIn(Matrix3x2fc pose, MapView view, Mood mood, RegionCache.Region region, int band, TextureSetup textures, int alpha) {
        mesh(region);
        int at = constants(pose, view, mood, region, alpha);
        Draw draw = new Draw(region, textures, false, step(view.zoom()) << 8 | order(view, region), band, at);
        return standIn(draw);
    }

    /// The stand-in for the trees on a band of a region, as {@link #standIn} for its land.
    static MapMesh.Content treesStandIn(Matrix3x2fc pose, MapView view, Mood mood, RegionCache.Region region, int band, TextureSetup textures, int alpha) {
        treeMesh(region);
        int at = constants(pose, view, mood, region, alpha);
        constants.putFloat(at + 88, MapMesh.grown(view));
        int side = (view.stripsAlongZ() ? 2 : 0) + (view.nearerUp() ? 0 : 1);
        return standIn(new Draw(region, textures, true, side, band, at));
    }

    private static MapMesh.Content standIn(Draw draw) {
        return out -> {
            QUEUE.add(draw);
            for (int k = 0; k < 4; k++) out.addVertex(-64, -64, 0).setColor(0).setUv(0, 0).setUv1(0, 0).setUv2(0, 0).setNormal(0, 0, 1);
        };
    }

    private static int constants(Matrix3x2fc pose, MapView view, Mood mood, RegionCache.Region region, int alpha) {
        if ((used + 1) * CONSTANTS > constants.capacity()) {
            // more than ever before: everything queued so far keeps its own copy
            ByteBuffer bigger = MemoryUtil.memAlloc(constants.capacity() * 2).order(ByteOrder.nativeOrder());
            MemoryUtil.memCopy(MemoryUtil.memAddress(constants, 0), MemoryUtil.memAddress(bigger, 0), (long) used * CONSTANTS);
            MemoryUtil.memFree(constants);
            constants = bigger;
        }
        int at = used++ * CONSTANTS;
        int size = RegionPainter.REGION_BLOCKS;
        ByteBuffer b = constants;
        // Screen: middle, blocks per pixel, camera distance
        b.putFloat(at, view.midX()).putFloat(at + 4, view.midY()).putFloat(at + 8, view.zoom()).putFloat(at + 12, view.distance());
        // Lean: cos and sin of the tilt, what heights are multiplied by, the height in the middle
        b.putFloat(at + 16, view.cos()).putFloat(at + 20, view.sin()).putFloat(at + 24, view.rising()).putFloat(at + 28, view.centerHeight());
        // Turn: the screen's right in the world, and the region's corner from the middle (in doubles first: far from spawn)
        b.putFloat(at + 32, (float) view.rightX()).putFloat(at + 36, (float) view.rightZ())
            .putFloat(at + 40, (float) ((double) region.rx * size - view.centerX())).putFloat(at + 44, (float) ((double) region.rz * size - view.centerZ()));
        // Region: which one, how far the land has risen and the fade, as the CPU mesh's 8-bit colours had them
        b.putFloat(at + 48, region.rx).putFloat(at + 52, region.rz).putFloat(at + 56, Math.round(view.relief() * 255) / 255f).putFloat(at + 60, alpha / 255f);
        // the gui's pose
        b.putFloat(at + 64, pose.m00()).putFloat(at + 68, pose.m01()).putFloat(at + 72, pose.m10()).putFloat(at + 76, pose.m11());
        b.putFloat(at + 80, pose.m20()).putFloat(at + 84, pose.m21()).putFloat(at + 88, 0).putFloat(at + 92, 0);
        // the mood, packed as the other map shaders get it
        b.putInt(at + 96, mood.packedA()).putInt(at + 100, mood.packedB()).putInt(at + 104, 0).putInt(at + 108, 0);
        return at;
    }

    /// For the gui renderer: the next {@code count} queued bands are not to be drawn.
    public static void skip(int count) {
        for (int i = 0; i < count; i++) QUEUE.poll();
    }

    /// For the gui renderer: draws the next {@code count} queued bands into its pass.
    public static void execute(RenderPass pass, int count) {
        boolean first = true;
        for (int i = 0; i < count; i++) {
            Draw draw = QUEUE.poll();
            if (draw == null) continue;
            if (draw.trees) {
                trees(pass, draw);
                first = true;
                continue;
            }
            if (draw.region.relief == null) continue;
            if (first) {
                var compiled = pipeline(pass, MapPipelines.RELIEF);
                if (compiled == null) continue;
                pass.setPipeline(compiled);
                first = false;
            }
            int step = draw.order >> 8, order = draw.order & 255, lod = Integer.numberOfTrailingZeros(step);
            GpuBuffer indices = indices(lod, order);
            int[] bands = BANDS[lod][order];
            int from = bands[draw.band], to = bands[draw.band + 1];
            if (to <= from) continue;
            TextureSetup t = draw.textures;
            pass.setUniform("Sampler0", t.texure0(), t.sampler0());
            pass.setUniform("Sampler1", t.texure1(), t.sampler1());
            pass.setUniform("Sampler2", t.texure2(), t.sampler2());
            pass.pushConstants(constants.slice(draw.constants, CONSTANTS).order(ByteOrder.nativeOrder()));
            pass.setVertexBuffer(0, draw.region.relief.slice());
            pass.setIndexBuffer(indices, IndexType.SHORT);
            pass.drawIndexed(to - from, 1, from, 0, 0);
        }
    }

    private static void trees(RenderPass pass, Draw draw) {
        RegionCache.Region region = draw.region;
        if (region.treeMesh == null) return;
        RegionCache.TreeOrder order = region.order((draw.order & 2) != 0, (draw.order & 1) == 0);
        int from = order.bands()[draw.band] * 6, to = order.bands()[draw.band + 1] * 6;
        if (to <= from) return;
        GpuBuffer indices = region.treeIndices[draw.order];
        if (indices == null) indices = region.treeIndices[draw.order] = treeIndices(region, order);
        var compiled = pipeline(pass, MapPipelines.TREES);
        if (compiled == null) return;
        pass.setPipeline(compiled);
        TextureSetup t = draw.textures;
        pass.setUniform("Sampler0", t.texure0(), t.sampler0());
        pass.setUniform("Sampler1", t.texure1(), t.sampler1());
        pass.setUniform("Sampler2", t.texure2(), t.sampler2());
        pass.pushConstants(constants.slice(draw.constants, CONSTANTS).order(ByteOrder.nativeOrder()));
        pass.setVertexBuffer(0, region.treeMesh.slice());
        pass.setIndexBuffer(indices, IndexType.least(region.trees.length / RegionPainter.TREE * 4));
        pass.drawIndexed(to - from, 1, from, 0, 0);
    }

    // ---- the trees of a region ----

    /// Makes the region's tree corners when its trees are new.
    static void treeMesh(RegionCache.Region region) {
        float[] trees = region.trees, heights = region.heights;
        if (trees == null || heights == null || region.treesOf == trees) return;
        region.closeTrees();
        int count = trees.length / RegionPainter.TREE;
        region.treesOf = trees;
        if (count == 0) return;
        ByteBuffer data = MemoryUtil.memAlloc(count * 4 * TREE_VERTEX).order(ByteOrder.nativeOrder());
        try {
            for (int t = 0; t < count; t++) {
                int s = t * RegionPainter.TREE;
                float lx = trees[s], lz = trees[s + 1], tall = trees[s + 3];
                int kind = (int) trees[s + 2], rgb = Float.floatToRawIntBits(trees[s + 4]) & 0xFFFFFF;
                float ground = RegionPainter.sample(heights, lx, lz);
                int seed = (int) (lx * 37 + lz * 91) & 255;
                for (int k = 0; k < 4; k++) {
                    int at = (t * 4 + k) * TREE_VERTEX;
                    // the CPU mesh's corner order: (-1,-1) (-1,1) (1,1) (1,-1)
                    int cx = (k >> 1) * 2 - 1, cy = k == 1 || k == 2 ? 1 : -1;
                    data.putFloat(at, lx).putFloat(at + 4, lz).putFloat(at + 8, ground);
                    data.put(at + 12, (byte) (rgb >> 16)).put(at + 13, (byte) (rgb >> 8)).put(at + 14, (byte) rgb).put(at + 15, (byte) 255);
                    data.putFloat(at + 16, tall).putFloat(at + 20, 0);
                    data.putShort(at + 24, (short) kind).putShort(at + 26, (short) seed);
                    data.put(at + 28, (byte) (cx * 127)).put(at + 29, (byte) (cy * 127)).put(at + 30, (byte) 0).put(at + 31, (byte) 0);
                }
            }
            region.treeMesh = RenderSystem.getDevice().createBuffer(() -> "landsyn trees " + region.rx + "," + region.rz, GpuBuffer.USAGE_VERTEX, data);
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    /// The trees in an order (furthest first), as quads cut the gui's way.
    private static GpuBuffer treeIndices(RegionCache.Region region, RegionCache.TreeOrder order) {
        int count = order.trees().length;
        IndexType type = IndexType.least(region.trees.length / RegionPainter.TREE * 4);
        ByteBuffer data = MemoryUtil.memAlloc(Math.max(1, count * 6 * type.bytes)).order(ByteOrder.nativeOrder());
        try {
            int written = 0;
            for (int i = 0; i < count; i++) {
                int base = order.trees()[i] / RegionPainter.TREE * 4;
                for (int v : QUAD) {
                    if (type == IndexType.SHORT) data.putShort(written * 2, (short) (base + v));
                    else data.putInt(written * 4, base + v);
                    written++;
                }
            }
            return RenderSystem.getDevice().createBuffer(() -> "landsyn tree order " + region.rx + "," + region.rz, GpuBuffer.USAGE_INDEX, data);
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    private static final int[] QUAD = {0, 1, 2, 0, 2, 3};

    // ---- the grid of a region ----

    /// Makes the region's mesh when its heights are new.
    static void mesh(RegionCache.Region region) {
        float[] heights = region.heights;
        if (heights == null || region.reliefOf == heights) return;
        if (region.relief != null) region.relief.close();
        ByteBuffer data = MemoryUtil.memAlloc(N * N * VERTEX).order(ByteOrder.nativeOrder());
        try {
            for (int cz = 0; cz < N; cz++) {
                for (int cx = 0; cx < N; cx++) {
                    int at = (cx + cz * N) * VERTEX;
                    float h = heights[cx + cz * N];
                    // as MapMesh's strips worked it out, from the neighbours on the full grid
                    float dx = heights[Math.min(cx + 1, N - 1) + cz * N] - heights[Math.max(cx - 1, 0) + cz * N];
                    float dz = heights[cx + Math.min(cz + 1, N - 1) * N] - heights[cx + Math.max(cz - 1, 0) * N];
                    float steep = Math.min(1f, (float) Math.sqrt(dx * dx + dz * dz) / (4f * RegionPainter.CELL));
                    float light = Math.clamp((dx + dz) / (4f * RegionPainter.CELL), -1f, 1f);
                    data.putFloat(at, cx).putFloat(at + 4, cz).putFloat(at + 8, h);
                    data.put(at + 12, snorm(steep)).put(at + 13, snorm(light)).put(at + 14, (byte) 0).put(at + 15, (byte) 127);
                }
            }
            region.relief = RenderSystem.getDevice().createBuffer(() -> "landsyn relief " + region.rx + "," + region.rz, GpuBuffer.USAGE_VERTEX, data);
            region.reliefOf = heights;
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    private static byte snorm(float v) {
        return (byte) Math.round(Math.clamp(v, -1f, 1f) * 127);
    }

    // ---- the painter's orders ----

    private static GpuBuffer indices(int lod, int order) {
        GpuBuffer made = INDICES[lod][order];
        if (made != null) return made;
        int step = 1 << lod, count = (N - 1) / step;
        boolean alongZ = (order & 4) != 0, up = (order & 2) != 0, forward = (order & 1) != 0;
        ByteBuffer data = MemoryUtil.memAlloc(count * count * 6 * 2).order(ByteOrder.nativeOrder());
        int[] bands = new int[MapMesh.BANDS + 1];
        int written = 0;
        try {
            for (int band = 0; band < MapMesh.BANDS; band++) {
                bands[band] = written;
                int from = count * band / MapMesh.BANDS, to = count * (band + 1) / MapMesh.BANDS;
                for (int j = from; j < to; j++) {
                    int a = (up ? j : count - j) * step, b = (up ? j + 1 : count - j - 1) * step;
                    for (int n = 0; n < count; n++) {
                        int i = forward ? n : count - 1 - n;
                        int a0 = point(alongZ, a, i * step), b0 = point(alongZ, b, i * step);
                        int b1 = point(alongZ, b, (i + 1) * step), a1 = point(alongZ, a, (i + 1) * step);
                        // the quad a0 b0 b1 a1 as the gui's quads are cut
                        for (int v : new int[] {a0, b0, b1, a0, b1, a1}) data.putShort(written++ * 2, (short) v);
                    }
                }
            }
            bands[MapMesh.BANDS] = written;
            made = RenderSystem.getDevice().createBuffer(() -> "landsyn relief order " + step + "/" + order, GpuBuffer.USAGE_INDEX, data);
        } finally {
            MemoryUtil.memFree(data);
        }
        INDICES[lod][order] = made;
        BANDS[lod][order] = bands;
        return made;
    }

    /// The vertex of a grid point: {@code cell} across the strips, {@code along} them.
    private static int point(boolean alongZ, int cell, int along) {
        return alongZ ? cell + along * N : along + cell * N;
    }
}
//?} else {
/*import net.minecraft.client.gui.render.TextureSetup;
import org.joml.Matrix3x2fc;

/// Before 26.4 the relief is drawn the CPU's way (MapMesh): the graphics card's way needs 26.4's push constants.
public final class Relief {
    private Relief() {
    }

    public static boolean working() {
        return false;
    }

    public static void beginFrame() {
    }

    static MapMesh.Content standIn(Matrix3x2fc pose, MapView view, Mood mood, RegionCache.Region region, int band, TextureSetup textures, int alpha) {
        throw new UnsupportedOperationException();
    }

    static MapMesh.Content treesStandIn(Matrix3x2fc pose, MapView view, Mood mood, RegionCache.Region region, int band, TextureSetup textures, int alpha) {
        throw new UnsupportedOperationException();
    }
}
*///?}
