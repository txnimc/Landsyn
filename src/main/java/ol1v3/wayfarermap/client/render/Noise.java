package ol1v3.wayfarermap.client.render;

/** Small, fast, deterministic value noise for painting (CPU side). Thread safe. */
public final class Noise {
    private Noise() {
    }

    public static int hash(int x, int y, int seed) {
        int h = seed * 374761393 + x * 668265263 + y * 1274126177;
        h = (h ^ (h >>> 13)) * 1103515245;
        return h ^ (h >>> 16);
    }

    /** 0 to 1. */
    public static float rand(int x, int y, int seed) {
        return (hash(x, y, seed) & 0xFFFFFF) / (float) 0xFFFFFF;
    }

    private static float smooth(float t) {
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    /** Value noise, 0 to 1. {@code period} above 0 makes it tile. */
    public static float value(float x, float y, int seed, int period) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        float fx = smooth(x - x0), fy = smooth(y - y0);
        int x1 = x0 + 1, y1 = y0 + 1;
        if (period > 0) {
            x0 = Math.floorMod(x0, period);
            y0 = Math.floorMod(y0, period);
            x1 = Math.floorMod(x1, period);
            y1 = Math.floorMod(y1, period);
        }
        float a = rand(x0, y0, seed), b = rand(x1, y0, seed), c = rand(x0, y1, seed), d = rand(x1, y1, seed);
        float top = a + (b - a) * fx, bottom = c + (d - c) * fx;
        return top + (bottom - top) * fy;
    }

    public static float value(float x, float y, int seed) {
        return value(x, y, seed, 0);
    }

    /** Fractal value noise, 0 to 1. */
    public static float fbm(float x, float y, int seed, int octaves, int period) {
        float sum = 0, amp = 0.5f, norm = 0;
        for (int i = 0; i < octaves; i++) {
            sum += value(x, y, seed + i * 31, period) * amp;
            norm += amp;
            amp *= 0.5f;
            x *= 2;
            y *= 2;
            if (period > 0) period *= 2;
        }
        return sum / norm;
    }

    public static float fbm(float x, float y, int seed, int octaves) {
        return fbm(x, y, seed, octaves, 0);
    }

    /**
     * Cellular noise: distance to the nearest of one jittered point per unit cell (0 at a point, about 1 between),
     * and that point's id. Writes {@code out[0]} = nearest distance, {@code out[1]} = second nearest,
     * {@code out[2]} = a 0 to 1 random value of the nearest cell, {@code out[3], out[4]} = offset from its point.
     */
    public static void cells(float x, float y, int seed, float[] out) {
        int cx = (int) Math.floor(x), cy = (int) Math.floor(y);
        float best = 9, second = 9, id = 0, ox = 0, oy = 0;
        for (int j = -1; j <= 1; j++) {
            for (int i = -1; i <= 1; i++) {
                int gx = cx + i, gy = cy + j;
                float px = gx + 0.15f + 0.7f * rand(gx, gy, seed);
                float py = gy + 0.15f + 0.7f * rand(gx, gy, seed + 7);
                float dx = x - px, dy = y - py;
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                if (d < best) {
                    second = best;
                    best = d;
                    id = rand(gx, gy, seed + 13);
                    ox = dx;
                    oy = dy;
                } else if (d < second) {
                    second = d;
                }
            }
        }
        out[0] = best;
        out[1] = second;
        out[2] = id;
        out[3] = ox;
        out[4] = oy;
    }
}
