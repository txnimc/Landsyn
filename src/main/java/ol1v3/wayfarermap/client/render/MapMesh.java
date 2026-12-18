package ol1v3.wayfarermap.client.render;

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

    /** The risen land is drawn in bands from north to south, each band's trees after its land in every region beside it. */
    public static final int BANDS = 8;

    public interface Content {
        void build(VertexConsumer out);
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        content.build(consumer);
    }

    private static void vertex(VertexConsumer out, Matrix3x2fc pose, float x, float y, float u, float v, int r, int g, int b, int a,
                               float nx, float ny, int kind, int extra, Mood mood) {
        out.addVertexWith2DPose(pose, x, y).setColor(r, g, b, a).setUv(u, v).setUv1(kind, extra).setUv2(mood.packedA(), mood.packedB()).setNormal(nx, ny, 0);
    }

    /** The parchment: a grid over the screen, so its stains lie on the tilted sheet. */
    public static Content paper(Matrix3x2f pose, MapView view, Mood mood, int width, int height, int alpha) {
        return out -> {
            int nx = view.relief() > 0 ? 12 : 1, ny = view.relief() > 0 ? 24 : 1;
            float plane = view.rise(0);
            for (int j = 0; j < ny; j++) {
                for (int i = 0; i < nx; i++) {
                    for (int k = 0; k < 4; k++) {
                        int cx = i + (k >> 1), cy = j + (k == 1 || k == 2 ? 1 : 0);
                        float x = width * cx / (float) nx, y = height * cy / (float) ny;
                        double wz = view.worldZ(y, plane), wx = view.worldX(x, wz, plane);
                        vertex(out, pose, x, y, (float) (wx / RegionPainter.REGION_BLOCKS), (float) (wz / RegionPainter.REGION_BLOCKS),
                            255 * cx / nx, 255 * cy / ny, 0, alpha, 0, 0, LAND, 0, mood);
                    }
                }
            }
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

    /** One region of land: a flat quad far out, else one band of its relief. */
    public static Content land(Matrix3x2f pose, MapView view, Mood mood, RegionCache.Region region, int band, int width, int height, int alpha) {
        int size = RegionPainter.REGION_BLOCKS;
        double ox = (double) region.rx * size, oz = (double) region.rz * size;
        if (view.relief() <= 0) {
            return out -> {
                for (int k = 0; k < 4; k++) {
                    int cx = k >> 1, cy = k == 1 || k == 2 ? 1 : 0;
                    vertex(out, pose, view.x(ox + cx * size, oz, 0), view.y(oz + cy * size, 0), region.rx + cx, region.rz + cy,
                        cx * 255, cy * 255, 0, alpha, 0, 0, LAND, 0, mood);
                }
            };
        }
        float[] heights = region.heights;
        return out -> {
            int step = view.zoom() > 0.62f ? 4 : view.zoom() > 0.5f ? 2 : 1; // in cells of the height grid
            int n = RegionPainter.HEIGHTS - 1, count = n / step;
            int risen = Math.round(view.relief() * 255);
            float[] ax = new float[count + 1], ay = new float[count + 1], bx = new float[count + 1], by = new float[count + 1];
            int[] ah = new int[count + 1], bh = new int[count + 1];
            float[] as = new float[count + 1], bs = new float[count + 1], al = new float[count + 1], bl = new float[count + 1];
            int from = count * band / BANDS, to = count * (band + 1) / BANDS;
            row(view, heights, ox, oz, from * step, step, ax, ay, ah, as, al);
            for (int j = from; j < to; j++) {
                row(view, heights, ox, oz, (j + 1) * step, step, bx, by, bh, bs, bl);
                int v0 = 255 * j / count, v1 = 255 * (j + 1) / count;
                for (int i = 0; i < count; i++) {
                    if (Math.max(Math.max(ax[i], ax[i + 1]), Math.max(bx[i], bx[i + 1])) < 0 || Math.min(Math.min(ax[i], ax[i + 1]), Math.min(bx[i], bx[i + 1])) > width
                        || Math.max(Math.max(ay[i], ay[i + 1]), Math.max(by[i], by[i + 1])) < 0 || Math.min(Math.min(ay[i], ay[i + 1]), Math.min(by[i], by[i + 1])) > height)
                        continue;
                    int u0 = 255 * i / count, u1 = 255 * (i + 1) / count;
                    float fu0 = region.rx + i / (float) count, fu1 = region.rx + (i + 1) / (float) count;
                    float fv0 = region.rz + j / (float) count, fv1 = region.rz + (j + 1) / (float) count;
                    vertex(out, pose, ax[i], ay[i], fu0, fv0, u0, v0, risen, alpha, as[i], al[i], LAND, ah[i], mood);
                    vertex(out, pose, bx[i], by[i], fu0, fv1, u0, v1, risen, alpha, bs[i], bl[i], LAND, bh[i], mood);
                    vertex(out, pose, bx[i + 1], by[i + 1], fu1, fv1, u1, v1, risen, alpha, bs[i + 1], bl[i + 1], LAND, bh[i + 1], mood);
                    vertex(out, pose, ax[i + 1], ay[i + 1], fu1, fv0, u1, v0, risen, alpha, as[i + 1], al[i + 1], LAND, ah[i + 1], mood);
                }
                float[] sx = ax, sy = ay;
                int[] sh = ah;
                ah = bh;
                bh = sh;
                float[] ss = as;
                as = bs;
                bs = ss;
                float[] sl = al;
                al = bl;
                bl = sl;
                ax = bx;
                ay = by;
                bx = sx;
                by = sy;
            }
        };
    }

    /** The trees standing on one band of a region. */
    public static Content trees(Matrix3x2f pose, MapView view, Mood mood, RegionCache.Region region, int band, int width, int height, int alpha) {
        double ox = (double) region.rx * RegionPainter.REGION_BLOCKS, oz = (double) region.rz * RegionPainter.REGION_BLOCKS;
        float grown = Math.clamp((view.relief() - 0.12f) / 0.6f, 0f, 1f);
        float[] heights = region.heights, trees = region.trees;
        int from = region.bandTrees[band], to = region.bandTrees[band + 1];
        return out -> {
            for (int t = from; t < to; t += RegionPainter.TREE) tree(out, pose, view, mood, region, heights, trees, t, ox, oz, grown, width, height, alpha);
        };
    }

    public static boolean hasTrees(MapView view, RegionCache.Region region, int band) {
        return view.relief() > 0.12f && region.bandTrees[band + 1] > region.bandTrees[band];
    }

    /** The screen a region's band can cover, with its mountains and trees; the whole region while flat. */
    public static ScreenRectangle landBounds(MapView view, RegionCache.Region region, int band) {
        double ox = (double) region.rx * RegionPainter.REGION_BLOCKS, oz = (double) region.rz * RegionPainter.REGION_BLOCKS;
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int k = 0; k < 8; k++) {
            double wx = ox + (k & 1) * RegionPainter.REGION_BLOCKS, wz = oz + (view.relief() <= 0 ? k >> 1 & 1 : (band + (k >> 1 & 1)) / (double) BANDS) * RegionPainter.REGION_BLOCKS;
            float h = view.relief() <= 0 ? 0 : (k & 4) == 0 ? view.rise(-4) : view.rise(region.top) + 24;
            float x = view.x(wx, wz, h), y = view.y(wz, h);
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x);
            y0 = Math.min(y0, y);
            y1 = Math.max(y1, y);
        }
        return new ScreenRectangle((int) Math.floor(x0), (int) Math.floor(y0), (int) Math.ceil(x1 - x0) + 2, (int) Math.ceil(y1 - y0) + 2);
    }

    private static void row(MapView view, float[] heights, double ox, double oz, int cell, int step, float[] xs, float[] ys, int[] hs, float[] steep, float[] light) {
        double wz = oz + cell * RegionPainter.CELL;
        int n = RegionPainter.HEIGHTS, up = Math.max(cell - 1, 0) * n, down = Math.min(cell + 1, n - 1) * n;
        for (int i = 0; i < xs.length; i++) {
            float ground = heights[i * step + cell * RegionPainter.HEIGHTS], h = view.rise(ground);
            hs[i] = Math.round(ground * 16);
            int at = i * step;
            float dx = heights[Math.min(at + 1, n - 1) + cell * n] - heights[Math.max(at - 1, 0) + cell * n], dz = heights[at + down] - heights[at + up];
            steep[i] = Math.min(1f, (float) Math.sqrt(dx * dx + dz * dz) / (4f * RegionPainter.CELL));
            light[i] = Math.clamp((dx + dz) / (4f * RegionPainter.CELL), -1f, 1f);
            xs[i] = view.x(ox + i * step * RegionPainter.CELL, wz, h);
            ys[i] = view.y(wz, h);
        }
    }

    private static void tree(VertexConsumer out, Matrix3x2fc pose, MapView view, Mood mood, RegionCache.Region region, float[] heights, float[] trees, int t,
                             double ox, double oz, float grown, int width, int height, int alpha) {
        float lx = trees[t], lz = trees[t + 1];
        int kind = (int) trees[t + 2];
        float tall = trees[t + 3] * grown;
        int rgb = Float.floatToRawIntBits(trees[t + 4]) & 0xFFFFFF;
        double wx = ox + lx, wz = oz + lz;
        float foot = view.rise(RegionPainter.sample(heights, lx, lz));
        float scale = view.scale(wz, foot);
        float x = view.x(wx, wz, foot), y0 = view.y(wz, foot), y1 = view.y(wz, foot + tall);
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
