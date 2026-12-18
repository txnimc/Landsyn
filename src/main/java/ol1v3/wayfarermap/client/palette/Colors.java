package ol1v3.wayfarermap.client.palette;

/** RGB helpers (0xRRGGBB ints). */
public final class Colors {
    private Colors() {
    }

    /** Snowy ground grows conifers on the map. */
    public static boolean isCold(BiomePalette p) {
        return p.style() == Style.SNOW;
    }

    public static int r(int c) {
        return (c >> 16) & 255;
    }

    public static int g(int c) {
        return (c >> 8) & 255;
    }

    public static int b(int c) {
        return c & 255;
    }

    public static int rgb(float r, float g, float b) {
        int ri = Math.clamp(Math.round(r), 0, 255), gi = Math.clamp(Math.round(g), 0, 255), bi = Math.clamp(Math.round(b), 0, 255);
        return (ri << 16) | (gi << 8) | bi;
    }

    public static int mix(int a, int b, float t) {
        t = Math.clamp(t, 0f, 1f);
        return rgb(r(a) + (r(b) - r(a)) * t, g(a) + (g(b) - g(a)) * t, b(a) + (b(b) - b(a)) * t);
    }

    public static int scale(int c, float f) {
        return rgb(r(c) * f, g(c) * f, b(c) * f);
    }

    /** Desaturates and darkens a vivid game colour towards the map's muted look. */
    public static int mute(int c) {
        float l = 0.3f * r(c) + 0.59f * g(c) + 0.11f * b(c);
        float s = 0.55f;
        return rgb((l + (r(c) - l) * s) * 0.85f, (l + (g(c) - l) * s) * 0.85f, (l + (b(c) - l) * s) * 0.85f);
    }
}
