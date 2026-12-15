package ol1v3.wayfarermap.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;

/**
 * The tiling noise the map's shaders draw paper, fog, clouds and waves from, made once at start. Four channels,
 * each tiling over 256 texels: soft clouds, a second cloud field, wispy ridges, fine paper grain.
 */
public final class ProceduralTextures {
    public static final int SIZE = 256;
    private static GpuImage noise;

    private ProceduralTextures() {
    }

    public static GpuImage noise() {
        if (noise == null) {
            noise = new GpuImage("wayfarer_map noise", SIZE, 9);
            noise.upload(makeNoise());
        }
        return noise;
    }

    public static GpuSampler repeat() {
        return RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR, true);
    }

    static int[] makeNoise() {
        int[] out = new int[SIZE * SIZE];
        int cells = 8;
        float scale = cells / (float) SIZE;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                float fx = x * scale, fy = y * scale;
                float r = Noise.fbm(fx, fy, 1001, 5, cells);
                float g = Noise.fbm(fx * 2, fy * 2, 2002, 4, cells * 2);
                float ridge = 0;
                float amp = 0.6f, norm = 0;
                int period = cells;
                float px = fx, py = fy;
                for (int o = 0; o < 4; o++) {
                    float n = Noise.value(px, py, 3003 + o, period);
                    ridge += (1f - Math.abs(n * 2 - 1)) * amp;
                    norm += amp;
                    amp *= 0.5f;
                    px *= 2;
                    py *= 2;
                    period *= 2;
                }
                ridge /= norm;
                float grain = Noise.fbm(x * 0.5f, y * 0.5f, 4004, 2, SIZE / 2) * 0.6f + Noise.rand(x, y, 4005) * 0.4f;
                out[x + y * SIZE] = (to8(grain) << 24) | (to8(stretch(r)) << 16) | (to8(stretch(g)) << 8) | to8(ridge);
            }
        }
        return out;
    }

    /** Value noise bunches near the middle: spread it so the shaders' thresholds have range to work with. */
    private static float stretch(float v) {
        return Math.clamp((v - 0.5f) * 1.8f + 0.5f, 0f, 1f);
    }

    private static int to8(float v) {
        return Math.clamp(Math.round(v * 255), 0, 255);
    }
}
