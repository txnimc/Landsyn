package ol1v3.wayfarermap.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

/** A line of changing width on the screen: a smooth curve through its points, drawn as one band without joints. */
public final class Ribbon {
    private final float[] x, y, half, u, v;
    private int count;

    private Ribbon(int room) {
        x = new float[room];
        y = new float[room];
        half = new float[room];
        u = new float[room];
        v = new float[room];
    }

    public interface Source {
        /** Fills in the screen's x and y, half the width in pixels, and the place in the world. */
        void point(int i, float[] into);
    }

    /** {@code round}: the last point joins the first. Null when there is no line. */
    public static @Nullable Ribbon through(int points, boolean round, Source source) {
        if (points < 2) return null;
        float[][] p = new float[points][5];
        for (int i = 0; i < points; i++) source.point(i, p[i]);
        int spans = round ? points : points - 1;
        int[] cuts = new int[spans];
        int room = 1;
        for (int i = 0; i < spans; i++) {
            float[] a = p[i], b = p[(i + 1) % points];
            cuts[i] = Math.clamp((int) (Math.hypot(b[0] - a[0], b[1] - a[1]) / 2.5), 1, 12);
            room += cuts[i];
        }
        Ribbon r = new Ribbon(room);
        for (int i = 0; i < spans; i++) {
            float[] a = p[i], b = p[(i + 1) % points];
            float[] before = round ? p[(i + points - 1) % points] : p[Math.max(i - 1, 0)], after = round ? p[(i + 2) % points] : p[Math.min(i + 2, points - 1)];
            for (int k = 0; k < cuts[i]; k++) r.add(before, a, b, after, k / (float) cuts[i]);
        }
        float[] end = round ? p[0] : p[points - 1];
        r.add(end, end, end, end, 0);
        return r;
    }

    private void add(float[] p0, float[] p1, float[] p2, float[] p3, float t) {
        float t2 = t * t, t3 = t2 * t;
        float a = -0.5f * t3 + t2 - 0.5f * t, b = 1.5f * t3 - 2.5f * t2 + 1, c = -1.5f * t3 + 2 * t2 + 0.5f * t, d = 0.5f * t3 - 0.5f * t2;
        x[count] = a * p0[0] + b * p1[0] + c * p2[0] + d * p3[0];
        y[count] = a * p0[1] + b * p1[1] + c * p2[1] + d * p3[1];
        half[count] = p1[2] + (p2[2] - p1[2]) * t;
        u[count] = p1[3] + (p2[3] - p1[3]) * t;
        v[count++] = p1[4] + (p2[4] - p1[4]) * t;
    }

    public ScreenRectangle bounds(float extra) {
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            float h = half[i] + extra + 1;
            x0 = Math.min(x0, x[i] - h);
            x1 = Math.max(x1, x[i] + h);
            y0 = Math.min(y0, y[i] - h);
            y1 = Math.max(y1, y[i] + h);
        }
        return new ScreenRectangle((int) Math.floor(x0), (int) Math.floor(y0), (int) Math.ceil(x1 - x0) + 1, (int) Math.ceil(y1 - y0) + 1);
    }

    /** {@code extra} pixels wider on both sides; {@code wet}, 0 to 1, how fresh the ink is. */
    public MapMesh.Content content(Matrix3x2f pose, Mood mood, int argb, float extra, float wet) {
        return out -> {
            float px = 0, py = 0;
            for (int i = 0; i < count; i++) {
                int a = Math.max(i - 1, 0), b = Math.min(i + 1, count - 1);
                float dx = x[b] - x[a], dy = y[b] - y[a], length = (float) Math.sqrt(dx * dx + dy * dy);
                float nx = length < 1e-4f ? px : -dy / length, ny = length < 1e-4f ? py : dx / length;
                if (i > 0) {
                    side(out, pose, mood, i - 1, px, py, 1, extra, argb, wet);
                    side(out, pose, mood, i - 1, px, py, -1, extra, argb, wet);
                    side(out, pose, mood, i, nx, ny, -1, extra, argb, wet);
                    side(out, pose, mood, i, nx, ny, 1, extra, argb, wet);
                }
                px = nx;
                py = ny;
            }
        };
    }

    /** A wash of colour along the right of the way the line goes, so many pixels deep. */
    public MapMesh.Content wash(Matrix3x2f pose, Mood mood, int argb, float deep) {
        return out -> {
            float px = 0, py = 0;
            for (int i = 0; i < count; i++) {
                int a = Math.max(i - 3, 0), b = Math.min(i + 3, count - 1);
                float dx = x[b] - x[a], dy = y[b] - y[a], length = (float) Math.sqrt(dx * dx + dy * dy);
                float nx = length < 1e-4f ? px : -dy / length * deep, ny = length < 1e-4f ? py : dx / length * deep;
                if (i > 0) {
                    edge(out, pose, mood, i - 1, 0, 0, 1, argb);
                    edge(out, pose, mood, i - 1, px, py, 0, argb);
                    edge(out, pose, mood, i, nx, ny, 0, argb);
                    edge(out, pose, mood, i, 0, 0, 1, argb);
                }
                px = nx;
                py = ny;
            }
        };
    }

    private void edge(VertexConsumer out, Matrix3x2f pose, Mood mood, int i, float nx, float ny, int strong, int argb) {
        MapMesh.vertex(out, pose, x[i] + nx, y[i] + ny, u[i] / RegionPainter.REGION_BLOCKS, v[i] / RegionPainter.REGION_BLOCKS,
            argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24, strong, 0, MapMesh.WASH, 0, mood);
    }

    private void side(VertexConsumer out, Matrix3x2f pose, Mood mood, int i, float nx, float ny, int side, float extra, int argb, float wet) {
        // thinner than a pixel it turns faint instead, and to nothing at its ends
        float h = half[i] + extra * Math.min(half[i], 1), shown = Math.max(h, 0.55f), faint = Math.clamp(h / 0.55f, 0f, 1f);
        MapMesh.vertex(out, pose, x[i] + nx * shown * side, y[i] + ny * shown * side, u[i] / RegionPainter.REGION_BLOCKS, v[i] / RegionPainter.REGION_BLOCKS,
            argb >> 16 & 255, argb >> 8 & 255, argb & 255, Math.round((argb >>> 24) * faint), side, 0, MapMesh.INK, Math.round(wet * 1000), mood);
    }
}
