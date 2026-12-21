package ol1v3.wayfarermap.server;

import net.minecraft.world.level.Level;
import ol1v3.wayfarermap.data.ChunkSummary;

/**
 * Where there is a roof instead of a sky (the Nether), the map is a small stack of sheets, each a range of heights seen
 * from its top. Everywhere else there is one sheet. Each sheet is saved as an area of its own.
 */
public final class Layers {
    public static final int MOST = 3;
    /** How far past the edge of a layer one has to go to be in the next. */
    private static final int HOLD = 5;

    private Layers() {
    }

    public static int count(Level level) {
        return level.dimensionType().hasCeiling() ? MOST : 1;
    }

    /** The name a layer of a dimension is saved under. */
    public static String key(String dimension, int layer, int count) {
        return count == 1 ? dimension : dimension + "#" + layer;
    }

    /** The dimension a saved area belongs to (see {@link #key}). */
    public static String dimensionOf(String key) {
        int sheet = key.lastIndexOf('#');
        return sheet < 0 ? key : key.substring(0, sheet);
    }

    public static int roof(Level level) {
        return level.getMinY() + level.dimensionType().logicalHeight();
    }

    /** The lowest height of a layer; for {@link #MOST}, the roof. */
    public static int bottom(Level level, int layer) {
        int top = roof(level), low = sea(level);
        return switch (layer) {
            case 0 -> level.getMinY();
            case 1 -> low + (top - low) / 4;
            case 2 -> low + (top - low) * 13 / 24;
            default -> top;
        };
    }

    /** The rock of a layer stands this high on the map: a wall around its floors, not up to the roof. */
    static int wall(Level level, int layer) {
        return Math.max(bottom(level, layer), sea(level)) + 22;
    }

    private static int sea(Level level) {
        int sea = level.getSeaLevel();
        return sea <= level.getMinY() || sea >= roof(level) - 24 ? level.getMinY() : sea;
    }

    /** Which layer someone at this height is in, when they were in {@code before} (-1: nowhere yet). */
    public static int at(Level level, double y, int before) {
        if (count(level) == 1) return 0;
        int now = y >= bottom(level, 2) ? 2 : y >= bottom(level, 1) ? 1 : 0;
        if (before < 0 || before > 2 || now == before) return now;
        return y < bottom(level, before) - HOLD || y >= bottom(level, before + 1) + HOLD ? now : before;
    }

    /** Puts a chunk's sheets into the areas of a map; true when anything is new or changed. */
    static boolean put(PlayerMap map, String dimension, int x, int z, ChunkSummary[] sheets) {
        boolean changed = false;
        for (int i = 0; i < sheets.length; i++) changed |= map.area(key(dimension, i, sheets.length)).put(x, z, sheets[i]);
        return changed;
    }
}
