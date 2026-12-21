package ol1v3.landsyn.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/**
 * One piece of the map for the gui renderer, in the entity vertex format, which has room for everything the shaders
 * want: UV0 world position in region units, Color.rg the place within the region (Color.b how far the land has
 * risen), Normal.xy the place across a sprite (-1 to 1; land: x how steep it is,
 * y how far it turns from the light), UV1.x what kind of thing it is, UV1.y a free number (land: its
 * height in 1/16 blocks), UV2 the
 * {@link Mood}. Color.a fades it all.
 */
public record MapMesh(GuiPipeline pipeline, TextureSetup textureSetup, ScreenRectangle scissorArea, ScreenRectangle bounds,
                      Content content) implements GuiElementRenderState {
    public static final int LAND = 0, ROUND_TREE = 1, CONIFER = 2, FLAT_TREE = 3;
    /** Kinds of {@code map_marks.fsh}. */
    public static final int INK = 6, WASH = 7;

    /** The risen land is drawn in bands, the furthest first, each band's trees after its land in every region beside it. */
    public static final int BANDS = 8;

    public interface Content {
        void build(VertexConsumer out);
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        content.build(consumer);
    }

    static void vertex(VertexConsumer out, Matrix3x2fc pose, float x, float y, float u, float v, int r, int g, int b, int a,
                               float nx, float ny, int kind, int extra, Mood mood) {
        // the pose by hand: addVertexWith2DPose makes a Vector2f per vertex, gigabytes a minute for the relief
        out.addVertex(pose.m00() * x + pose.m10() * y + pose.m20(), pose.m01() * x + pose.m11() * y + pose.m21(), 0).setColor(r, g, b, a).setUv(u, v).setUv1(kind, extra).setUv2(mood.packedA(), mood.packedB()).setNormal(nx, ny, 0);
    }

    /** The parchment: a grid over the screen, so its stains lie on the tilted sheet. */
    public static Content paper(Matrix3x2f pose, MapView view, Mood mood, int width, int height, int alpha) {
        boolean leans = view.tilt() > 0;
        int nx = leans ? 12 : 1, ny = leans ? 24 : 1;
        float plane = view.rise(0);
        // each grid point once: they are each a corner of up to four cells
        double[] at = new double[(nx + 1) * (ny + 1) * 2];
        for (int cy = 0; cy <= ny; cy++) {
            for (int cx = 0; cx <= nx; cx++) {
                double[] w = view.world(width * cx / (float) nx, height * cy / (float) ny, plane);
                at[(cx + cy * (nx + 1)) * 2] = w[0] / RegionPainter.REGION_BLOCKS;
                at[(cx + cy * (nx + 1)) * 2 + 1] = w[1] / RegionPainter.REGION_BLOCKS;
            }
        }
        return out -> {
            for (int j = 0; j < ny; j++) {
                for (int i = 0; i < nx; i++) {
                    for (int k = 0; k < 4; k++) {
                        int cx = i + (k >> 1), cy = j + (k == 1 || k == 2 ? 1 : 0), p = (cx + cy * (nx + 1)) * 2;
                        float x = width * cx / (float) nx, y = height * cy / (float) ny;
                        vertex(out, pose, x, y, (float) at[p], (float) at[p + 1], 255 * cx / nx, 255 * cy / ny, 0, alpha, 0, 0, LAND, 0, mood);
                    }
                }
            }
        };
    }

    /** The clouds of the dive, over the whole screen: the shader works out what the camera sees of them from its direction and distance. */
    public static Content veil(Matrix3x2f pose, MapView view, Mood mood, int width, int height, int alpha) {
        float turn = (float) Math.toRadians(view.yaw()), away = (float) Math.log(Math.max(view.distance(), 0.01f));
        return out -> {
            for (int k = 0; k < 4; k++)
                vertex(out, pose, (k >> 1) * width, k == 1 || k == 2 ? height : 0, turn, away, 255, 255, 255, alpha, 0, 0, 1, Math.round(view.tilt() * 100), mood);
        };
    }

    /** A sprite of one of the procedural kinds of {@code map_marks.fsh}, centred on x, y. */
    public static Content mark(Matrix3x2f pose, float x, float y, float halfWidth, float halfHeight, int kind, int extra, int argb, Mood mood) {
        return out -> {
            for (int k = 0; k < 4; k++) {
                float cx = (k >> 1) * 2 - 1, cy = k == 1 || k == 2 ? 1 : -1;
                vertex(out, pose, x + cx * halfWidth, y + cy * halfHeight, 0, 0, argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24,
                    cx, cy, kind, extra, mood);
            }
        };
    }

    /** The risen land is drawn from meshes on the graphics card ({@link Relief}); -Dlandsyn.cpuRelief=true goes back to this class's own. */
    //? if >=26.4 {
    public static final boolean ON_GPU = !Boolean.getBoolean("landsyn.cpuRelief");
    //?} else
    /*public static final boolean ON_GPU = false;*/

    /** A band of a region's risen land, drawn on the graphics card. */
    public static Content relief(Matrix3x2f pose, MapView view, Mood mood, RegionCache.Region region, int band, TextureSetup textures, int alpha) {
        return Relief.standIn(pose, view, mood, region, band, textures, alpha);
    }

    /** One region of land: a flat quad far out, else one band of its relief, the furthest first. */
    public static Content land(Matrix3x2f pose, MapView view, Mood mood, RegionCache.Region region, int band, int width, int height, int alpha) {
        int size = RegionPainter.REGION_BLOCKS;
        double ox = (double) region.rx * size, oz = (double) region.rz * size;
        if (view.relief() <= 0) {
            return out -> {
                for (int k = 0; k < 4; k++) {
                    int cx = k >> 1, cy = k == 1 || k == 2 ? 1 : 0;
                    double wx = ox + cx * size, wz = oz + cy * size;
                    vertex(out, pose, view.x(wx, wz, 0), view.y(wx, wz, 0), region.rx + cx, region.rz + cy,
                        cx * 255, cy * 255, 0, alpha, 0, 0, LAND, 0, mood);
                }
            };
        }
        return out -> {
            int step = view.zoom() > 1.2f ? 8 : view.zoom() > 0.62f ? 4 : view.zoom() > 0.5f ? 2 : 1; // in cells of the height grid
            int count = (RegionPainter.HEIGHTS - 1) / step;
            int risen = Math.round(view.relief() * 255);
            boolean alongZ = view.stripsAlongZ(), up = view.nearerUp();
            // along a strip, towards where the camera stands
            boolean forward = view.standing() > (alongZ ? oz : ox) + size / 2.0;
            // kept between frames (the gui draws on the render thread only): one pair per step
            Strip[] pair = STRIPS[Integer.numberOfTrailingZeros(step)];
            if (pair == null) pair = STRIPS[Integer.numberOfTrailingZeros(step)] = new Strip[] {new Strip(count), new Strip(count)};
            Strip a = pair[0], b = pair[1];
            int from = count * band / BANDS, to = count * (band + 1) / BANDS;
            a.fill(view, region, ox, oz, alongZ, (up ? from : count - from) * step, step);
            for (int j = from; j < to; j++) {
                b.fill(view, region, ox, oz, alongZ, (up ? j + 1 : count - j - 1) * step, step);
                for (int n = 0; n < count; n++) {
                    int i = forward ? n : count - 1 - n;
                    if (Math.max(Math.max(a.x[i], a.x[i + 1]), Math.max(b.x[i], b.x[i + 1])) < 0 || Math.min(Math.min(a.x[i], a.x[i + 1]), Math.min(b.x[i], b.x[i + 1])) > width
                        || Math.max(Math.max(a.y[i], a.y[i + 1]), Math.max(b.y[i], b.y[i + 1])) < 0 || Math.min(Math.min(a.y[i], a.y[i + 1]), Math.min(b.y[i], b.y[i + 1])) > height)
                        continue;
                    a.vertex(out, pose, region, i, step, risen, alpha, mood);
                    b.vertex(out, pose, region, i, step, risen, alpha, mood);
                    b.vertex(out, pose, region, i + 1, step, risen, alpha, mood);
                    a.vertex(out, pose, region, i + 1, step, risen, alpha, mood);
                }
                Strip done = a;
                a = b;
                b = done;
            }
        };
    }

    /** The corners along one side of a strip of land, on the screen. */
    private static final Strip[][] STRIPS = new Strip[4][];

    private static final class Strip {
        final float[] x, y, steep, light;
        final int[] ground;
        boolean alongZ;
        int cell;

        Strip(int count) {
            x = new float[count + 1];
            y = new float[count + 1];
            steep = new float[count + 1];
            light = new float[count + 1];
            ground = new int[count + 1];
        }

        void fill(MapView view, RegionCache.Region region, double ox, double oz, boolean alongZ, int cell, int step) {
            this.alongZ = alongZ;
            this.cell = cell;
            float[] heights = region.heights;
            int n = RegionPainter.HEIGHTS;
            for (int i = 0; i < x.length; i++) {
                int cx = alongZ ? cell : i * step, cz = alongZ ? i * step : cell;
                float height = heights[cx + cz * n], h = view.rise(height);
                ground[i] = Math.round(height * 16);
                float dx = heights[Math.min(cx + 1, n - 1) + cz * n] - heights[Math.max(cx - 1, 0) + cz * n];
                float dz = heights[cx + Math.min(cz + 1, n - 1) * n] - heights[cx + Math.max(cz - 1, 0) * n];
                steep[i] = Math.min(1f, (float) Math.sqrt(dx * dx + dz * dz) / (4f * RegionPainter.CELL));
                light[i] = Math.clamp((dx + dz) / (4f * RegionPainter.CELL), -1f, 1f);
                double wx = ox + cx * RegionPainter.CELL, wz = oz + cz * RegionPainter.CELL;
                x[i] = view.x(wx, wz, h);
                y[i] = view.y(wx, wz, h);
            }
        }

        void vertex(VertexConsumer out, Matrix3x2fc pose, RegionCache.Region region, int i, int step, int risen, int alpha, Mood mood) {
            int cx = alongZ ? cell : i * step, cz = alongZ ? i * step : cell, n = RegionPainter.HEIGHTS - 1;
            MapMesh.vertex(out, pose, x[i], y[i], region.rx + cx / (float) n, region.rz + cz / (float) n, 255 * cx / n, 255 * cz / n, risen, alpha,
                steep[i], light[i], LAND, ground[i], mood);
        }
    }

    /** The trees standing on one band of a region. */
    public static Content trees(Matrix3x2f pose, MapView view, Mood mood, RegionCache.Region region, int band, int width, int height, int alpha) {
        double ox = (double) region.rx * RegionPainter.REGION_BLOCKS, oz = (double) region.rz * RegionPainter.REGION_BLOCKS;
        float grown = grown(view);
        float[] heights = region.heights, trees = region.trees;
        RegionCache.TreeOrder order = region.order(view.stripsAlongZ(), view.nearerUp());
        return out -> {
            for (int t = order.bands()[band]; t < order.bands()[band + 1]; t++)
                tree(out, pose, view, mood, region, heights, trees, order.trees()[t], ox, oz, grown, width, height, alpha);
        };
    }

    /** The trees on a band of a region, drawn on the graphics card. */
    public static Content treesOnGpu(Matrix3x2f pose, MapView view, Mood mood, RegionCache.Region region, int band, TextureSetup textures, int alpha) {
        return Relief.treesStandIn(pose, view, mood, region, band, textures, alpha);
    }

    static float grown(MapView view) {
        return Math.clamp((view.relief() - 0.12f) / 0.6f, 0f, 1f);
    }

    public static boolean hasTrees(MapView view, RegionCache.Region region, int band) {
        if (grown(view) <= 0) return false;
        int[] bands = region.order(view.stripsAlongZ(), view.nearerUp()).bands();
        return bands[band + 1] > bands[band];
    }

    /** The screen a region's band can cover, with its mountains and trees; the whole region while flat. */
    public static ScreenRectangle landBounds(MapView view, RegionCache.Region region, int band) {
        double ox = (double) region.rx * RegionPainter.REGION_BLOCKS, oz = (double) region.rz * RegionPainter.REGION_BLOCKS;
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        boolean flat = view.relief() <= 0, alongZ = view.stripsAlongZ();
        int place = view.nearerUp() ? band : BANDS - 1 - band;
        for (int k = 0; k < 8; k++) {
            double along = (k & 1) * RegionPainter.REGION_BLOCKS, over = (flat ? k >> 1 & 1 : (place + (k >> 1 & 1)) / (double) BANDS) * RegionPainter.REGION_BLOCKS;
            double wx = ox + (alongZ ? over : along), wz = oz + (alongZ ? along : over);
            float h = flat ? 0 : (k & 4) == 0 ? view.rise(-4) : view.rise(region.top) + 24;
            float x = view.x(wx, wz, h), y = view.y(wx, wz, h);
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x);
            y0 = Math.min(y0, y);
            y1 = Math.max(y1, y);
        }
        return new ScreenRectangle((int) Math.floor(x0), (int) Math.floor(y0), (int) Math.ceil(x1 - x0) + 2, (int) Math.ceil(y1 - y0) + 2);
    }

    private static void tree(VertexConsumer out, Matrix3x2fc pose, MapView view, Mood mood, RegionCache.Region region, float[] heights, float[] trees, int t,
                             double ox, double oz, float grown, int width, int height, int alpha) {
        float lx = trees[t], lz = trees[t + 1];
        int kind = (int) trees[t + 2];
        float tall = trees[t + 3] * grown;
        int rgb = Float.floatToRawIntBits(trees[t + 4]) & 0xFFFFFF;
        double wx = ox + lx, wz = oz + lz;
        float foot = view.rise(RegionPainter.sample(heights, lx, lz));
        float scale = view.scale(wx, wz, foot);
        float x = view.x(wx, wz, foot), y0 = view.y(wx, wz, foot);
        // seen from high above it leans back a little, or it would be a squashed tree
        float y1 = Math.min(view.y(wx, wz, foot + tall), y0 - tall * 0.62f * scale);
        float half = tall * (kind == CONIFER ? 0.36f : kind == FLAT_TREE ? 0.62f : 0.47f) * scale;
        if (x + half < 0 || x - half > width || y1 > height || y0 < 0 || y0 - y1 < 0.6f) return;
        int seed = (int) (lx * 37 + lz * 91) & 255;
        for (int k = 0; k < 4; k++) {
            float cx = (k >> 1) * 2 - 1, cy = k == 1 || k == 2 ? 1 : -1;
            vertex(out, pose, x + cx * half, cy > 0 ? y0 : y1, region.rx + lx / RegionPainter.REGION_BLOCKS, region.rz + lz / RegionPainter.REGION_BLOCKS,
                rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha, cx, cy, kind, seed, mood);
        }
    }
}
