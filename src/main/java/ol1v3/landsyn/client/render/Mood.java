package ol1v3.landsyn.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * The hour and the weather outside, each 0 to 1: the map is lit by a candle at night and darkens under a storm.
 * Scorched: under a roof instead of a sky, where the paper is charred and the seas are lava. Skyless: neither a roof nor a
 * sky (the End): no clouds, no birds.
 */
public record Mood(float night, float dusk, float rain, float thunder, boolean scorched, boolean skyless) {
    public static final Mood CLEAR = new Mood(0, 0, 0, 0, false, false);

    public static Mood now() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return CLEAR;
        float night = 0, dusk = 0;
        if (!level.dimensionType().hasFixedTime()) {
            float time = Math.floorMod(level.getDefaultClockTime(), 24000L);
            night = ramp(time, 12600, 14000) * (1 - ramp(time, 22200, 23700));
            dusk = ramp(time, 11000, 12700) * (1 - ramp(time, 12900, 14000)) + ramp(time, 22400, 23300) * (1 - ramp(time, 23500, 24000));
        }
        boolean roof = level.dimensionType().hasCeiling();
        return new Mood(night, dusk, level.getRainLevel(1), level.getThunderLevel(1), roof, !roof && ol1v3.landsyn.client.ClientMap.floating());
    }

    private static float ramp(float x, float from, float to) {
        float t = Math.clamp((x - from) / (to - from), 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    int packedA() {
        return Math.round(night * 127) | Math.round(rain * 127) << 7;
    }

    int packedB() {
        return Math.round(dusk * 127) | Math.round(thunder * 127) << 7 | (scorched ? 1 << 14 : 0) | (skyless ? 1 << 15 : 0);
    }
}
