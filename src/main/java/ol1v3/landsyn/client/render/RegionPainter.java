package ol1v3.landsyn.client.render;

import java.util.ArrayList;
import java.util.List;
import ol1v3.landsyn.client.palette.BiomePalette;
import ol1v3.landsyn.client.palette.Colors;
import ol1v3.landsyn.client.palette.Style;
import ol1v3.landsyn.data.ChunkSummary;

/**
 * Paints one region (16 by 16 chunks, one pixel per block) from chunk summaries: biome palettes, hand-painted
 * patterns per surface (tree crowns, rock speckle, sand ripples, snow), relief shading from the heights, smooth
 * coastlines and rivers. Pure CPU work on immutable input, so it runs on a worker thread.
 * <p>
 * The paint texture's alpha is the amount of water (the shader animates waves there). The mask texture (2 blocks a
 * texel) holds how explored each spot is, softly blurred (red: the shader turns it into the drifting edge of the fog),
 * and the pencil lines (green) and hatching (blue) of land only seen from afar.
 */
public final class RegionPainter {
    public static final int REGION_CHUNKS = 16;
    public static final int REGION_BLOCKS = REGION_CHUNKS * 16;
    public static final int MARGIN = 2;
    public static final int GRID = REGION_CHUNKS + 2 * MARGIN;
    /** The mask texture: 2 blocks a texel. */
    public static final int MASK = REGION_BLOCKS / 2;
    private static final int MASK_CHUNK = 8, MASK_FIELD = GRID * MASK_CHUNK;
    /** Points along a side of the relief grid, 4 blocks apart, both ends included. */
    public static final int CELL = 2, HEIGHTS = REGION_BLOCKS / CELL + 1;
    /** Within how many chunks the land around the explored sinks back into the paper. */
    public static final int SINK = 6;
    /** Numbers per tree in {@link Result#trees}. */
    public static final int TREE = 5;

    /**
     * The outermost texels lie on the region's edges, not half a texel inside, so neighbouring regions share them and no
     * seam shows between their textures. The shader does the same sum.
     */
    private static final float PAINT_STEP = REGION_BLOCKS / (float) (REGION_BLOCKS - 1), MASK_STEP = REGION_BLOCKS / (float) (MASK - 1);

    private static final int BORDER = 14;
    private static final int FIELD = REGION_BLOCKS + 2 * BORDER;

    private static final int COAST = 0x3a2a1c;
    private static final int COAST_LIGHT = 0x837a62;

    /** Under a roof: the ink of the rock, the haze over what lies further down, and lava from its crust to its shore. */
    private static final int ROCK = 0x2b2422, ROCK_LIGHT = 0x53443b, ROCK_INK = 0x17100d, HAZE = 0x6b5145;
    private static final int CRUST = 0x2b130d, EMBER = 0xa63f1c, GLOW = 0xe09040;

    /**
     * Region coordinates, the chunks around and in it (null where unexplored) and their palettes; for unexplored ones the
     * few heights known of them and how much of those shows (0: nothing is known).
     */
    public record Snapshot(int rx, int rz, int minY, int seaLevel, ChunkSummary[] chunks, BiomePalette[] palettes, int[] glimpses, int[] outskirts, float[] standing, boolean roofed) {
    }

    public record Result(int rx, int rz, int[] paint, int[] mask, float[] heights, float[] trees, boolean hollow) {
    }

    private final Snapshot s;
    private final ChunkSummary[] filled;
    private final BiomePalette[] filledPalettes;
    private final int originX, originZ;
    private final float[] cell = new float[5];
    /** Only under a roof: rock, ground further down, rock with a floor above or below it, and lava blurred wide. */
    private float[] rocks, fars, farRocks, shores;
    /** Only where the region has void: how much of a spot is void, and the islands' shadow on it. */
    private float[] voids, shadows;
    private final boolean hollow;

    private RegionPainter(Snapshot snapshot) {
        this.s = snapshot;
        this.originX = snapshot.rx * REGION_BLOCKS;
        this.originZ = snapshot.rz * REGION_BLOCKS;
        this.filled = new ChunkSummary[GRID * GRID];
        this.filledPalettes = new BiomePalette[GRID * GRID];
        fillGaps();
        this.hollow = anyVoid();
    }

    private boolean anyVoid() {
        for (ChunkSummary c : s.chunks)
            if (c != null)
                for (int j = 0; j < 8; j++) for (int i = 0; i < 8; i++) if (c.isVoid(i, j)) return true;
        return false;
    }

    public static Result paint(Snapshot snapshot) {
        return new RegionPainter(snapshot).run();
    }

    /** Unexplored chunks borrow a neighbour's summary, so the soft edge of the fog shows land that continues. */
    private void fillGaps() {
        for (int i = 0; i < GRID * GRID; i++) {
            filled[i] = s.chunks[i];
            filledPalettes[i] = s.palettes[i];
        }
        for (int pass = 0; pass < 2; pass++) {
            ChunkSummary[] next = filled.clone();
            BiomePalette[] nextP = filledPalettes.clone();
            for (int z = 0; z < GRID; z++) {
                for (int x = 0; x < GRID; x++) {
                    if (filled[x + z * GRID] != null) continue;
                    search:
                    for (int dz = -1; dz <= 1; dz++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int nx = x + dx, nz = z + dz;
                            if (nx < 0 || nz < 0 || nx >= GRID || nz >= GRID) continue;
                            ChunkSummary n = filled[nx + nz * GRID];
                            if (n != null) {
                                next[x + z * GRID] = n;
                                nextP[x + z * GRID] = filledPalettes[nx + nz * GRID];
                                break search;
                            }
                        }
                    }
                }
            }
            System.arraycopy(next, 0, filled, 0, next.length);
            System.arraycopy(nextP, 0, filledPalettes, 0, nextP.length);
        }
    }

    private int index(int chunkX, int chunkZ) {
        int lx = chunkX - (s.rx * REGION_CHUNKS - MARGIN), lz = chunkZ - (s.rz * REGION_CHUNKS - MARGIN);
        if (lx < 0 || lz < 0 || lx >= GRID || lz >= GRID) return -1;
        return lx + lz * GRID;
    }

    private ChunkSummary chunk(int chunkX, int chunkZ) {
        int i = index(chunkX, chunkZ);
        return i < 0 ? null : filled[i];
    }

    private BiomePalette palette(int chunkX, int chunkZ) {
        int i = index(chunkX, chunkZ);
        BiomePalette p = i < 0 ? null : filledPalettes[i];
        return p == null ? BiomePalette.DEFAULT : p;
    }

    // ---- data lookups (world block coordinates) ----

    private float heightCell(int cellX, int cellZ) {
        int i = index(cellX >> 2, cellZ >> 2);
        if (i >= 0 && s.chunks[i] == null && s.standing[i] > 0) {
            // known only every 8 blocks: between them
            float gx = (cellX - 0.5f) / 2f, gz = (cellZ - 0.5f) / 2f;
            int x0 = (int) Math.floor(gx), z0 = (int) Math.floor(gz);
            float own = coarse(cellX >> 1, cellZ >> 1, 63);
            return lerp(lerp(coarse(x0, z0, own), coarse(x0 + 1, z0, own), gx - x0), lerp(coarse(x0, z0 + 1, own), coarse(x0 + 1, z0 + 1, own), gx - x0), gz - z0);
        }
        ChunkSummary c = chunk(cellX >> 2, cellZ >> 2);
        return c == null ? 63 : c.height(cellX & 3, cellZ & 3) * 2 + s.minY;
    }

    /** The height of an 8 by 8 block cell, explored or not. */
    private float coarse(int x, int z, float unknown) {
        int i = index(x >> 1, z >> 1);
        if (i < 0) return unknown;
        ChunkSummary c = s.chunks[i];
        if (c != null) {
            int cx = (x & 1) * 2, cz = (z & 1) * 2;
            return (c.height(cx, cz) + c.height(cx + 1, cz) + c.height(cx, cz + 1) + c.height(cx + 1, cz + 1)) * 0.5f + s.minY;
        }
        return s.standing[i] <= 0 ? unknown : (s.outskirts[i] >>> ((x & 1) + (z & 1) * 2) * 8 & 255) * 2 + s.minY;
    }

    /** How much of the unexplored land's height shows here. */
    private float standing(float wx, float wz) {
        float gx = wx / 16f - 0.5f, gz = wz / 16f - 0.5f;
        int x0 = (int) Math.floor(gx), z0 = (int) Math.floor(gz);
        return lerp(lerp(standingAt(x0, z0), standingAt(x0 + 1, z0), smooth(gx - x0)), lerp(standingAt(x0, z0 + 1), standingAt(x0 + 1, z0 + 1), smooth(gx - x0)), smooth(gz - z0));
    }

    private float standingAt(int chunkX, int chunkZ) {
        int i = index(chunkX, chunkZ);
        return i < 0 ? 0 : s.standing[i];
    }

    private float height(float wx, float wz) {
        float gx = (wx - 2) / 4f, gz = (wz - 2) / 4f;
        int x0 = (int) Math.floor(gx), z0 = (int) Math.floor(gz);
        float fx = gx - x0, fz = gz - z0;
        float a = heightCell(x0, z0), b = heightCell(x0 + 1, z0), c = heightCell(x0, z0 + 1), d = heightCell(x0 + 1, z0 + 1);
        return lerp(lerp(a, b, fx), lerp(c, d, fx), fz);
    }

    private int depthCell(int cellX, int cellZ) {
        ChunkSummary c = chunk(cellX >> 3, cellZ >> 3);
        return c == null ? 0 : c.water(cellX & 7, cellZ & 7);
    }

    /** 0 to 1: how much water is at this spot, smoothly between the 2 by 2 cells. */
    private float water(float wx, float wz) {
        float gx = (wx - 1) / 2f, gz = (wz - 1) / 2f;
        int x0 = (int) Math.floor(gx), z0 = (int) Math.floor(gz);
        float fx = smooth(gx - x0), fz = smooth(gz - z0);
        float a = depthCell(x0, z0) > 0 ? 1 : 0, b = depthCell(x0 + 1, z0) > 0 ? 1 : 0;
        float c = depthCell(x0, z0 + 1) > 0 ? 1 : 0, d = depthCell(x0 + 1, z0 + 1) > 0 ? 1 : 0;
        return lerp(lerp(a, b, fx), lerp(c, d, fx), fz);
    }

    private float voidCell(int cellX, int cellZ) {
        ChunkSummary c = chunk(cellX >> 3, cellZ >> 3);
        return c != null && c.isVoid(cellX & 7, cellZ & 7) ? 1 : 0;
    }

    /** 0 to 1: how much of this spot is void, smoothly between the 2 by 2 cells. */
    private float voidAt(float wx, float wz) {
        float gx = (wx - 1) / 2f, gz = (wz - 1) / 2f;
        int x0 = (int) Math.floor(gx), z0 = (int) Math.floor(gz);
        float fx = smooth(gx - x0), fz = smooth(gz - z0);
        return lerp(lerp(voidCell(x0, z0), voidCell(x0 + 1, z0), fx), lerp(voidCell(x0, z0 + 1), voidCell(x0 + 1, z0 + 1), fx), fz);
    }

    private static final int IS_ROCK = 0, IS_FAR = 1, IS_FAR_ROCK = 2;

    private float is(int what, int cellX, int cellZ) {
        ChunkSummary c = chunk(cellX >> 3, cellZ >> 3);
        if (c == null) return 0;
        boolean rock = c.surface(cellX & 7, cellZ & 7) == ChunkSummary.SURFACE_ROCK, far = c.far(cellX & 7, cellZ & 7);
        return (what == IS_ROCK ? rock : what == IS_FAR ? far && !rock : far && rock) ? 1 : 0;
    }

    /** 0 to 1, smoothly between the 2 by 2 cells. */
    private float amount(int what, float wx, float wz) {
        float gx = (wx - 1) / 2f, gz = (wz - 1) / 2f;
        int x0 = (int) Math.floor(gx), z0 = (int) Math.floor(gz);
        float fx = smooth(gx - x0), fz = smooth(gz - z0);
        return lerp(lerp(is(what, x0, z0), is(what, x0 + 1, z0), fx), lerp(is(what, x0, z0 + 1), is(what, x0 + 1, z0 + 1), fx), fz);
    }

    private float depth(float wx, float wz) {
        float gx = (wx - 1) / 2f, gz = (wz - 1) / 2f;
        int x0 = (int) Math.floor(gx), z0 = (int) Math.floor(gz);
        float fx = gx - x0, fz = gz - z0;
        return lerp(lerp(depthCell(x0, z0), depthCell(x0 + 1, z0), fx), lerp(depthCell(x0, z0 + 1), depthCell(x0 + 1, z0 + 1), fx), fz);
    }

    private int surface(float wx, float wz) {
        int cx = (int) Math.floor(wx / 2f), cz = (int) Math.floor(wz / 2f);
        ChunkSummary c = chunk(cx >> 3, cz >> 3);
        return c == null ? 1 : c.surface(cx & 7, cz & 7);
    }

    // ---- painting ----

    private Result run() {
        float[] heights = new float[FIELD * FIELD];
        float[] waters = new float[FIELD * FIELD];
        if (hollow) voids = new float[FIELD * FIELD];
        if (s.roofed) {
            rocks = new float[FIELD * FIELD];
            fars = new float[FIELD * FIELD];
            farRocks = new float[FIELD * FIELD];
        }
        for (int z = 0; z < FIELD; z++) {
            for (int x = 0; x < FIELD; x++) {
                float wx = originX + x - BORDER + 0.5f, wz = originZ + z - BORDER + 0.5f;
                heights[x + z * FIELD] = height(wx, wz);
                // a wobble keeps 2-block steps out of coastlines
                float jx = (Noise.fbm(wx / 9f, wz / 9f, 91, 2) - 0.5f) * 3.2f;
                float jz = (Noise.fbm(wx / 9f, wz / 9f, 92, 2) - 0.5f) * 3.2f;
                waters[x + z * FIELD] = water(wx + jx, wz + jz);
                if (hollow) voids[x + z * FIELD] = voidAt(wx + jx * 1.4f, wz + jz * 1.4f);
                if (!s.roofed) continue;
                rocks[x + z * FIELD] = amount(IS_ROCK, wx + jx, wz + jz);
                fars[x + z * FIELD] = amount(IS_FAR, wx + jx, wz + jz);
                farRocks[x + z * FIELD] = amount(IS_FAR_ROCK, wx + jx, wz + jz);
            }
        }
        blur(heights, FIELD, 2);
        blur(heights, FIELD, 2);
        // rounds off the staircase of diagonal shores; the 0.5 line stays where it was on straight ones
        blur(waters, FIELD, 1);
        blur(waters, FIELD, 1);
        if (hollow) {
            blur(voids, FIELD, 1);
            blur(voids, FIELD, 1);
            // the islands' shadow falls to the south-east, away from the light, soft
            shadows = new float[FIELD * FIELD];
            for (int z = 0; z < FIELD; z++)
                for (int x = 0; x < FIELD; x++)
                    shadows[x + z * FIELD] = 1 - voids[Math.max(0, x - SHADOW_X) + Math.max(0, z - SHADOW_Z) * FIELD];
            blur(shadows, FIELD, 3);
            blur(shadows, FIELD, 2);
        }
        if (s.roofed) {
            for (float[] f : new float[][] {rocks, fars}) {
                blur(f, FIELD, 1);
                blur(f, FIELD, 1);
            }
            blur(farRocks, FIELD, 3);
            shores = waters.clone();
            blur(shores, FIELD, 5);
            blur(shores, FIELD, 5);
        }

        int[] paint = new int[REGION_BLOCKS * REGION_BLOCKS];
        for (int z = 0; z < REGION_BLOCKS; z++) {
            for (int x = 0; x < REGION_BLOCKS; x++) {
                paint[x + z * REGION_BLOCKS] = pixel(x, z, heights, waters);
            }
        }
        float[] explored = explored();
        return new Result(s.rx, s.rz, paint, mask(explored), relief(heights, explored), trees(), hollow);
    }

    private static float at(float[] field, int width, float x, float z) {
        int i = (int) x, j = (int) z, at = i + j * width;
        return lerp(lerp(field[at], field[at + 1], x - i), lerp(field[at + width], field[at + width + 1], x - i), z - j);
    }

    private int pixel(int px, int pz, float[] heights, float[] waters) {
        float lx = px * PAINT_STEP, lz = pz * PAINT_STEP;
        float fx = lx + BORDER - 0.5f, fz = lz + BORDER - 0.5f;
        float wx = originX + lx, wz = originZ + lz;
        float w = at(waters, FIELD, fx, fz);

        // relief: light from the north-west, steep slopes darker
        float dhx = (at(heights, FIELD, fx + 1, fz) - at(heights, FIELD, fx - 1, fz)) * 0.5f;
        float dhz = (at(heights, FIELD, fx, fz + 1) - at(heights, FIELD, fx, fz - 1)) * 0.5f;
        float h = at(heights, FIELD, fx, fz);
        float shade = 1f - (dhx + dhz) * 0.16f;
        float slope = (float) Math.sqrt(dhx * dhx + dhz * dhz);
        shade *= 1f - Math.min(0.25f, slope * 0.05f);
        shade = Math.clamp(shade, 0.62f, 1.3f);

        float rock = 0, far = 0;
        if (s.roofed) {
            rock = at(rocks, FIELD, fx, fz);
            far = at(fars, FIELD, fx, fz);
            if (rock > 0.5f) return rockColor(wx, wz, rock, at(farRocks, FIELD, fx, fz));
        }

        // biome borders wander instead of following chunk lines
        float bwx = wx + (Noise.fbm(wx / 40f, wz / 40f, 11, 2) - 0.5f) * 22f;
        float bwz = wz + (Noise.fbm(wx / 40f, wz / 40f, 12, 2) - 0.5f) * 22f;
        BiomePalette p = palette((int) Math.floor(bwx) >> 4, (int) Math.floor(bwz) >> 4);

        if (hollow) {
            float v = at(voids, FIELD, fx, fz);
            if (v > 0.5f) return voidColor(wx, wz, fx, fz, v, p);
            if (v > 0.08f) shade *= 1f - smoothstep(0.08f, 0.5f, v) * 0.15f;
        }

        if (w > 0.5f) {
            int color = s.roofed ? lavaColor(wx, wz, at(shores, FIELD, fx, fz), w, far) : waterColor(wx, wz, w, p);
            int amount = (int) (255 * smoothstep(0.5f, 0.62f, w));
            return (amount << 24) | color;
        }

        // surfaces come in 2-block cells: a warp turns their squares into patches
        float swx = wx + (Noise.fbm(wx / 10f, wz / 10f, 21, 2) - 0.5f) * 6f + (Noise.value(wx / 3f, wz / 3f, 23) - 0.5f) * 1.6f;
        float swz = wz + (Noise.fbm(wx / 10f, wz / 10f, 22, 2) - 0.5f) * 6f + (Noise.value(wx / 3f, wz / 3f, 24) - 0.5f) * 1.6f;
        int color = forest(wx, wz, p);
        if (color < 0) {
            // four samples around the spot, averaged: neighbouring surfaces blend like wet paint
            int r = 0, gr = 0, b = 0;
            for (int k = 0; k < 4; k++) {
                float ox = (k & 1) == 0 ? -1.1f : 1.1f, oz = (k & 2) == 0 ? -1.1f : 1.1f;
                int code = surface(swx + ox, swz + oz);
                int c = s.roofed && code != ChunkSummary.SURFACE_CANOPY ? deepColor(code, wx, wz, p) : code == ChunkSummary.SURFACE_CANOPY
                    ? Colors.scale(Colors.mix(p.canopy(), p.groundDark(), 0.35f), 0.8f)
                    : landColor(code, wx, wz, h, slope, p);
                r += (c >> 16) & 255;
                gr += (c >> 8) & 255;
                b += c & 255;
            }
            color = ((r >> 2) << 16) | ((gr >> 2) << 8) | (b >> 2);
        }

        color = Colors.scale(color, shade);

        if (s.roofed) return under(color, wx, wz, w, rock, far, at(shores, FIELD, fx, fz));

        // high ground pales a little, like distance in a painting
        if (h > 110) color = Colors.mix(color, 0xc9c5b8, Math.min(0.25f, (h - 110) / 260f));

        // coast: a dark painted edge on the land side
        if (w > 0.1f) {
            float t = smoothstep(0.1f, 0.5f, w);
            color = Colors.mix(color, COAST, t * 0.85f);
        }

        // brush texture
        float stroke = Noise.fbm(wx / 3f, wz / 7f, 31, 2);
        color = Colors.scale(color, 0.95f + stroke * 0.1f);
        // the cut edge of an island, inked
        if (hollow) color = Colors.mix(color, VOID_INK, smoothstep(0.2f, 0.5f, at(voids, FIELD, fx, fz)) * 0.8f);
        return color; // alpha 0: no water
    }

    // ---- the void ----

    /** Where the islands' shadow comes from, in blocks back towards the light. */
    private static final int SHADOW_X = 5, SHADOW_Z = 6;
    private static final int NIGHT = 0x1c1a2c, NIGHT_LIGHT = 0x2c2842, VOID_INK = 0x14121c;

    /** The dark below the islands: an inky night, the islands' shadows, and their undersides hanging into it (the shader and the saved picture add the stars). */
    private int voidColor(float wx, float wz, float fx, float fz, float v, BiomePalette p) {
        float wash = Noise.fbm(wx / 70f, wz / 70f, 181, 3);
        float streak = Noise.fbm(wx / 9f, wz / 30f, 182, 2);
        int color = Colors.mix(NIGHT, NIGHT_LIGHT, smoothstep(0.3f, 0.8f, wash) * 0.8f + (streak - 0.5f) * 0.25f);
        color = Colors.mix(color, VOID_INK, at(shadows, FIELD, fx, fz) * 0.55f);
        // the underside of an island to the north hangs down a few blocks: as if seen a little from the south
        float deep = 3f + 3f * Noise.fbm(wx / 7f, 0, 186, 2);
        float hang = 0;
        for (int d = 1; d <= 6; d++) {
            if (d > deep) break;
            float land = 1 - at(voids, FIELD, fx, Math.max(0, fz - d));
            if (land > 0.5f) {
                hang = 1 - (d - 1) / deep;
                break;
            }
        }
        if (hang > 0) {
            float strokes = Noise.fbm(wx / 1.6f, wz / 9f, 187, 2);
            int rock = Colors.scale(Colors.mix(p.groundDark(), 0x5a5048, 0.45f), 0.42f + 0.28f * hang + (strokes - 0.5f) * 0.2f);
            color = Colors.mix(color, rock, smoothstep(0f, 0.35f, hang));
        }
        // a dark line where the land is cut off
        color = Colors.mix(color, VOID_INK, (1 - smoothstep(0.5f, 0.66f, v)) * 0.9f);
        return color;
    }

    // ---- under a roof ----

    /** Solid rock: a dark wash hatched in ink, a little lighter where one can stand above or below it. */
    private int rockColor(float wx, float wz, float rock, float hollow) {
        float bend = Noise.fbm(wx / 34f, wz / 34f, 151, 2) * 16f;
        float line = (float) Math.sin((wx * 0.78f - wz + bend) * 1.15f) * 0.5f + 0.5f;
        float worn = Noise.fbm(wx / 13f, wz / 13f, 152, 2);
        float wash = Noise.fbm(wx / 46f, wz / 46f, 153, 3);
        int color = Colors.mix(ROCK, ROCK_LIGHT, 0.15f + wash * 0.45f + hollow * 0.5f);
        color = Colors.mix(color, ROCK_INK, smoothstep(0.45f, 0.85f, line) * smoothstep(0.3f, 0.6f, worn) * (0.75f - 0.35f * hollow));
        // crossed by a second set of strokes in places
        if (wash < 0.5f) {
            float cross = (float) Math.sin((wx + wz * 0.7f - bend) * 1.15f) * 0.5f + 0.5f;
            color = Colors.mix(color, ROCK_INK, smoothstep(0.6f, 0.9f, cross) * (0.5f - wash) * 1.6f * (1 - hollow));
        }
        return Colors.mix(color, ROCK_INK, (1 - smoothstep(0.5f, 0.8f, rock)) * 0.85f);
    }

    /** Slow lava: a dark crust far out, glowing along its shores. */
    private int lavaColor(float wx, float wz, float shore, float w, float far) {
        float mottle = Noise.fbm(wx / 17f, wz / 17f, 161, 3);
        float near = 1f - smoothstep(0.45f, 0.98f, shore + (mottle - 0.5f) * 0.25f);
        int color = Colors.mix(Colors.scale(CRUST, 0.75f + mottle * 0.6f), EMBER, (float) Math.pow(near, 1.4) * 0.95f);
        color = Colors.mix(color, GLOW, (1 - smoothstep(0.5f, 0.78f, w)) * 0.6f + near * near * 0.12f);
        return Colors.mix(color, HAZE, Math.min(1, far) * 0.22f);
    }

    /** What lava light, ledges and walls do to the ground beside them. */
    private int under(int color, float wx, float wz, float w, float rock, float far, float shore) {
        // the ground further down lies in the haze of the deep, in the shadow of the ledge above it
        float down = smoothstep(0.45f, 0.6f, far);
        color = Colors.mix(color, Colors.scale(color, 0.62f), (smoothstep(0.4f, 0.55f, far) - smoothstep(0.6f, 1f, far)) * 0.8f);
        color = Colors.mix(color, HAZE, down * 0.5f);
        // the edge of the ledge, and the foot of the rock
        color = Colors.mix(color, COAST, smoothstep(0.12f, 0.42f, far) * (1 - down) * 0.85f);
        color = Colors.mix(color, ROCK_INK, smoothstep(0.1f, 0.5f, rock) * 0.8f);
        // the shore glows, behind a dark line
        color = Colors.mix(color, EMBER, smoothstep(0.02f, 0.5f, shore) * 0.45f);
        if (w > 0.1f) color = Colors.mix(color, ROCK_INK, smoothstep(0.1f, 0.45f, w) * 0.75f);
        return Colors.scale(color, 0.95f + Noise.fbm(wx / 3f, wz / 7f, 31, 2) * 0.1f);
    }

    /** By the block alone, not by the biome, whose borders are only known chunk by chunk. */
    private int deepColor(int code, float wx, float wz, BiomePalette p) {
        switch (code) {
            case 26: // soul sand and soil
                float ripple = (float) Math.sin((wx * 0.5f + wz * 0.3f + Noise.fbm(wx / 20f, wz / 20f, 91, 2) * 12f) * 1.1f) * 0.5f + 0.5f;
                return Colors.mix(0x6f584c, 0xa58d7d, ripple * 0.6f + 0.2f);
            case 21: case 29: case 59: // basalt, blackstone: the tops of columns
                Noise.cells(wx / 3.4f, wz / 3.4f, 171, cell);
                int stone = Colors.scale(0x625d5c, 0.78f + 0.42f * cell[2]);
                return cell[1] - cell[0] < 0.12f ? Colors.scale(stone, 0.6f) : stone;
            case 2: case 30: // glowstone
                return 0xd9a95c;
            case 4:
                return EMBER;
            case ChunkSummary.SURFACE_BUILDING:
                return Colors.mix(0x3c1d20, 0x5a2c2c, Noise.value(wx / 2f, wz / 2f, 101));
            case ChunkSummary.SURFACE_ROCK:
                return Colors.scale(p.groundDark(), 0.8f);
            case 52: case 53: case 54:
                return speckled(wx, wz, 0x943a33, 0x6b2a27, 0xbd5a48);
            case 55: case 56: case 57: case 58:
                return speckled(wx, wz, 0x4e756e, 0x365751, 0x769a90);
            case 35: // netherrack
                return speckled(wx, wz, 0x96573f, 0x6f3d2d, 0xbf9a78);
            default:
                return speckled(wx, wz, p.ground(), p.groundDark(), p.sand());
        }
    }

    private static int speckled(float wx, float wz, int ground, int dark, int light) {
        int color = Colors.mix(dark, ground, smoothstep(0.25f, 0.75f, Noise.fbm(wx / 15f, wz / 15f, 51, 3)));
        float speck = Noise.rand((int) Math.floor(wx), (int) Math.floor(wz), 72);
        if (speck > 0.9f) color = Colors.mix(color, light, 0.4f);
        else if (speck < 0.07f) color = Colors.scale(color, 0.78f);
        return color;
    }

    /** The biomes' water colours, flowing into each other from chunk to chunk. */
    private int waterTone(float wx, float wz, float shallow) {
        float gx = wx / 16f - 0.5f, gz = wz / 16f - 0.5f;
        int x0 = (int) Math.floor(gx), z0 = (int) Math.floor(gz);
        float fx = smooth(gx - x0), fz = smooth(gz - z0);
        return Colors.mix(Colors.mix(tone(x0, z0, shallow), tone(x0 + 1, z0, shallow), fx),
            Colors.mix(tone(x0, z0 + 1, shallow), tone(x0 + 1, z0 + 1, shallow), fx), fz);
    }

    private int tone(int chunkX, int chunkZ, float shallow) {
        BiomePalette p = palette(chunkX, chunkZ);
        return Colors.mix(p.waterDeep(), p.water(), shallow);
    }

    private int waterColor(float wx, float wz, float w, BiomePalette p) {
        float d = depth(wx, wz);
        float shallow = 1f - Math.min(1f, d / 9f);
        int color = waterTone(wx, wz, (float) Math.pow(shallow, 0.8));
        // a lighter band hugging the shore
        float rim = 1f - smoothstep(0.5f, 0.85f, w);
        color = Colors.mix(color, COAST_LIGHT, rim * 0.45f);
        float mottle = Noise.fbm(wx / 30f, wz / 30f, 41, 3);
        return Colors.scale(color, 0.93f + mottle * 0.14f);
    }

    private int landColor(int code, float wx, float wz, float h, float slope, BiomePalette p) {
        if (p.style() == Style.END) {
            int end = endColor(code, wx, wz, p);
            if (end >= 0) return end;
        }
        switch (code) {
            case ChunkSummary.SURFACE_CANOPY:
                return canopy(wx, wz, p, 1f);
            case ChunkSummary.SURFACE_SNOW:
                return snow(wx, wz, p);
            case ChunkSummary.SURFACE_PATH:
                return Colors.mix(0x8f7650, ground(wx, wz, p), 0.15f);
            case ChunkSummary.SURFACE_FARMLAND:
                return ((int) Math.floor(wx / 2f) & 1) == 0 ? 0x7a6041 : 0x8b7048;
            case ChunkSummary.SURFACE_BUILDING:
                return building(wx, wz);
            default:
                break;
        }
        switch (code) {
            case 1: // grass
            case 19: // light green (moss)
            case 27: // green
                return ground(wx, wz, p);
            case 7: // plants: bushes, cactus, crops
            case 61:
                return Colors.mix(ground(wx, wz, p), canopy(wx, wz, p, 0.6f), 0.55f);
            case 2: // sand
                return sand(wx, wz, p);
            case 5: // ice
                return Colors.mix(0xb7c2c1, p.snow(), 0.25f);
            case 8: // snow
                return snow(wx, wz, p);
            case 9: // clay
                return Colors.mix(0x9a9c94, p.rock(), 0.4f);
            case 10: // dirt, coarse dirt, mud
                return Colors.mix(0x7f6447, p.groundDark(), 0.25f);
            case 34: // podzol
                return Colors.mix(0x6a5536, p.groundDark(), 0.35f);
            case 6: case 11: case 14: case 21: case 22: case 59: case 60: // stone and kin
                return rock(wx, wz, p);
            case 4: // lava, fire
                return 0xc65a2c;
            case 12: // water seen from a cell the painter called land
                return p.water();
            case 13: // logs, wood
                return building(wx, wz);
            case 35: case 52: case 53: case 54: // nether
                return Colors.mix(p.ground(), 0x6c2f2a, 0.5f);
            case 55: case 56: case 57: case 58: // warped
                return Colors.mix(p.ground(), 0x2d5a52, 0.5f);
            default:
                break;
        }
        if (code >= 36 && code <= 51) return terracotta(code, wx, wz);
        if (code >= 15 && code <= 33) return building(wx, wz);
        return Colors.mix(ground(wx, wz, p), Colors.mute(mapColor(code)), 0.5f);
    }

    /** End stone pitted and pale, chorus in violet tufts, purpur in tiles, obsidian dark; -1 for anything else. */
    private int endColor(int code, float wx, float wz, BiomePalette p) {
        switch (code) {
            case 2: { // end stone
                int color = Colors.mix(p.groundDark(), p.ground(), smoothstep(0.25f, 0.75f, Noise.fbm(wx / 16f, wz / 16f, 191, 3)));
                Noise.cells(wx / 4.5f, wz / 4.5f, 192, cell);
                // little pits, lit from the north-west
                if (cell[0] < 0.22f && cell[2] > 0.55f) color = Colors.scale(color, cell[3] + cell[4] < 0 ? 0.82f : 0.9f);
                float speck = Noise.rand((int) Math.floor(wx), (int) Math.floor(wz), 193);
                if (speck > 0.94f) color = Colors.mix(color, 0xf0ecc8, 0.35f);
                return color;
            }
            case 24: case 46: case 20: { // chorus
                Noise.cells(wx / 2.6f, wz / 2.6f, 194, cell);
                int color = Colors.mix(p.canopy(), p.canopyLight(), Math.clamp(0.5f - (cell[3] + cell[4]) * 0.8f, 0f, 1f));
                return cell[0] > 0.62f ? Colors.mix(p.ground(), p.canopy(), 0.5f) : color;
            }
            case 16: { // purpur: a tiled roof
                int tile = ((int) Math.floor(wx / 2f) + (int) Math.floor(wz / 2f)) & 1;
                int color = Colors.mix(0x8a6a8e, 0xa98aa8, tile * 0.5f + Noise.value(wx / 2f, wz / 2f, 195) * 0.3f);
                return ((int) Math.floor(wx) & 1) == 0 && ((int) Math.floor(wz) & 1) == 0 ? Colors.scale(color, 0.88f) : color;
            }
            case 29: // obsidian
                return speckled(wx, wz, 0x2e2638, 0x1e1a26, 0x55476a);
            default:
                return -1;
        }
    }

    private int ground(float wx, float wz, BiomePalette p) {
        float m = Noise.fbm(wx / 18f, wz / 18f, 51, 3);
        int color = Colors.mix(p.groundDark(), p.ground(), smoothstep(0.3f, 0.7f, m));
        // little dabs of a lighter green
        float dab = Noise.value(wx / 2.3f, wz / 2.3f, 52);
        if (dab > 0.82f) color = Colors.mix(color, Colors.scale(p.ground(), 1.12f), (dab - 0.82f) * 3f);
        if (p.flowers() != 0) {
            float f = Noise.rand((int) Math.floor(wx), (int) Math.floor(wz), 53);
            float patch = Noise.value(wx / 12f, wz / 12f, 54);
            if (f > 0.93f && patch > 0.5f) color = Colors.mix(color, p.flowers(), 0.6f);
        }
        if (p.style() == Style.SWAMP) {
            float puddle = Noise.fbm(wx / 6f, wz / 6f, 55, 2);
            if (puddle > 0.62f) color = Colors.mix(color, p.water(), (puddle - 0.62f) * 3f);
        }
        if (p.style() == Style.BADLANDS) return terracottaBands(wx, wz, color);
        return color;
    }

    private boolean isCanopy(int cellX, int cellZ) {
        ChunkSummary c = chunk(cellX >> 3, cellZ >> 3);
        return c != null && c.surface(cellX & 7, cellZ & 7) == ChunkSummary.SURFACE_CANOPY;
    }

    /** 0 to 1: how much of this spot is under trees, smoothly between the 2 by 2 cells. */
    private float canopyCover(float wx, float wz) {
        float gx = (wx - 1) / 2f, gz = (wz - 1) / 2f;
        int x0 = (int) Math.floor(gx), z0 = (int) Math.floor(gz);
        float fx = smooth(gx - x0), fz = smooth(gz - z0);
        float a = isCanopy(x0, z0) ? 1 : 0, b = isCanopy(x0 + 1, z0) ? 1 : 0;
        float c = isCanopy(x0, z0 + 1) ? 1 : 0, d = isCanopy(x0 + 1, z0 + 1) ? 1 : 0;
        return lerp(lerp(a, b, fx), lerp(c, d, fx), fz);
    }

    /**
     * Woods as round crowns: a crown grows where the cover at its centre is high enough, so the edge of a wood is a
     * line of whole crowns, not the square cells it was sampled in. -1 where no crown or shade is.
     */
    private int forest(float wx, float wz, BiomePalette p) {
        float size = crownSize(p);
        Noise.cells(wx / size, wz / size, 61, cell);
        float d = cell[0], id = cell[2], ox = cell[3], oz = cell[4];
        float centreCover = canopyCover(wx - ox * size, wz - oz * size);
        float radius = 0.72f - id * 0.12f;
        if (centreCover > 0.2f + id * 0.3f && d < radius) return canopy(wx, wz, p, 1f);
        if (canopyCover(wx, wz) > 0.55f) return Colors.scale(Colors.mix(p.canopy(), p.groundDark(), 0.25f), 0.68f);
        return -1;
    }

    private static float crownSize(BiomePalette p) {
        return switch (p.style()) {
            case JUNGLE -> 8f;
            case TAIGA -> 4.6f;
            case SAVANNA -> 7f;
            default -> 5.8f;
        };
    }

    /** Tree crowns: round dabs lit from the north-west, dark gaps between, a few bright tops. */
    private int canopy(float wx, float wz, BiomePalette p, float density) {
        float size = crownSize(p);
        Noise.cells(wx / size, wz / size, 61, cell);
        float d = cell[0], id = cell[2], ox = cell[3], oz = cell[4];
        float tint = Noise.fbm(wx / 26f, wz / 26f, 62, 2);
        int base = Colors.mix(p.canopy(), Colors.mix(p.canopy(), p.canopyLight(), 0.45f), tint * 0.8f + id * 0.35f);
        float radius = 0.62f * density + 0.1f;
        if (d > radius) {
            // shadow between crowns
            return Colors.scale(Colors.mix(p.canopy(), p.groundDark(), 0.25f), 0.68f);
        }
        float r = d / radius;
        float light = 0.5f - (ox + oz) * 0.75f;
        float dome = (float) Math.sqrt(Math.max(0, 1 - r * r));
        int color = Colors.mix(Colors.scale(base, 0.78f), p.canopyLight(), Math.clamp(light * dome, 0f, 1f) * 0.75f);
        // a bright spot near the lit side of some crowns
        if (r < 0.35f && ox < 0 && oz < 0 && id > 0.45f) color = Colors.mix(color, Colors.scale(p.canopyLight(), 1.12f), 0.35f);
        // crowns darken towards their rim
        color = Colors.scale(color, 1f - smoothstep(0.7f, 1f, r) * 0.28f);
        return color;
    }

    private int rock(float wx, float wz, BiomePalette p) {
        float m = Noise.fbm(wx / 11f, wz / 11f, 71, 3);
        int color = Colors.mix(Colors.scale(p.rock(), 0.82f), p.rock(), m);
        float speck = Noise.rand((int) Math.floor(wx), (int) Math.floor(wz), 72);
        if (speck > 0.86f) color = Colors.mix(color, 0xe4e2da, 0.6f);
        else if (speck < 0.06f) color = Colors.scale(color, 0.8f);
        Noise.cells(wx / 7f, wz / 7f, 73, cell);
        if (cell[1] - cell[0] < 0.06f) color = Colors.scale(color, 0.84f);
        return color;
    }

    private int snow(float wx, float wz, BiomePalette p) {
        float m = Noise.fbm(wx / 14f, wz / 14f, 81, 3);
        int color = Colors.mix(Colors.mix(p.snow(), 0xb9c0c2, 0.45f), p.snow(), smoothstep(0.25f, 0.75f, m));
        float speck = Noise.rand((int) Math.floor(wx), (int) Math.floor(wz), 82);
        if (speck > 0.94f) color = Colors.mix(color, 0x9ea4a4, 0.5f);
        return color;
    }

    private int sand(float wx, float wz, BiomePalette p) {
        float warp = Noise.fbm(wx / 20f, wz / 20f, 91, 2) * 9f;
        float ripple = (float) Math.sin((wx * 0.6f + wz * 0.25f + warp) * 1.3f) * 0.5f + 0.5f;
        int color = Colors.mix(Colors.scale(p.sand(), 0.9f), p.sand(), ripple * 0.6f + 0.2f);
        float speck = Noise.rand((int) Math.floor(wx), (int) Math.floor(wz), 92);
        if (speck > 0.95f) color = Colors.scale(color, 0.88f);
        return color;
    }

    private int building(float wx, float wz) {
        float m = Noise.value(wx / 2f, wz / 2f, 101);
        return Colors.mix(0x6d4d3a, 0x94694a, m);
    }

    private int terracotta(int code, float wx, float wz) {
        return terracottaBands(wx, wz, Colors.mix(Colors.mute(mapColor(code)), 0xa8704c, 0.35f));
    }

    private int terracottaBands(float wx, float wz, int color) {
        float band = (float) Math.sin((wx + wz) * 0.07f + Noise.fbm(wx / 30f, wz / 30f, 111, 2) * 6f);
        return Colors.scale(color, 0.92f + band * 0.08f);
    }

    private static int mapColor(int id) {
        try {
            return net.minecraft.world.level.material.MapColor.byId(id).col;
        } catch (Exception e) {
            return 0x808080;
        }
    }

    // ---- explored mask ----

    /** The blurred explored mask, with a border of {@code MARGIN} chunks. */
    private float[] explored() {
        // a chunk missed while passing by quickly (most of its neighbours explored) doesn't leave a hole
        boolean[] known = new boolean[GRID * GRID];
        for (int i = 0; i < known.length; i++) known[i] = s.chunks[i] != null;
        boolean[] closed = known.clone();
        for (int z = 1; z < GRID - 1; z++) {
            for (int x = 1; x < GRID - 1; x++) {
                if (known[x + z * GRID]) continue;
                int n = 0;
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) if (known[x + dx + (z + dz) * GRID]) n++;
                if (n >= 5) closed[x + z * GRID] = true;
            }
        }
        float[] m = new float[MASK_FIELD * MASK_FIELD];
        for (int z = 0; z < MASK_FIELD; z++)
            for (int x = 0; x < MASK_FIELD; x++)
                m[x + z * MASK_FIELD] = closed[x / MASK_CHUNK + z / MASK_CHUNK * GRID] ? 1f : 0f;
        blur(m, MASK_FIELD, 6);
        blur(m, MASK_FIELD, 6);
        return m;
    }

    private int[] mask(float[] explored) {
        // pencil: land seen from afar. Water and heights come coarse, 4 blocks a cell
        boolean any = false;
        for (int g : s.glimpses) any |= g != 0;
        float[] water = null, ground = null, seen = null;
        if (any) {
            int n = MASK_FIELD;
            water = new float[n * n];
            ground = new float[n * n];
            seen = new float[n * n];
            for (int z = 0; z < n; z++) {
                for (int x = 0; x < n; x++) {
                    int i = x / MASK_CHUNK + z / MASK_CHUNK * GRID, cx = x % MASK_CHUNK / 2, cz = z % MASK_CHUNK / 2, at = x + z * n;
                    int g = s.glimpses[i];
                    if (g != 0) {
                        seen[at] = 1;
                        water[at] = g >> (cx + cz * 4) & 1;
                        ground[at] = (g >> 16 & 255) * 2;
                    } else if (s.chunks[i] != null) {
                        seen[at] = 1;
                        water[at] = s.chunks[i].water(cx * 2, cz * 2) > 0 ? 1 : 0;
                        ground[at] = s.chunks[i].height(cx, cz) * 2;
                    }
                }
            }
            blur(water, n, 2);
            blur(water, n, 1);
            blur(ground, n, 4);
            blur(ground, n, 4);
            blur(seen, n, 3);
        }
        int margin = MARGIN * MASK_CHUNK;
        int[] out = new int[MASK * MASK];
        for (int z = 0; z < MASK; z++) {
            for (int x = 0; x < MASK; x++) {
                float fx = margin + x * MASK_STEP / 2 - 0.5f, fz = margin + z * MASK_STEP / 2 - 0.5f;
                int v = Math.clamp(Math.round(at(explored, MASK_FIELD, fx, fz) * 255), 0, 255);
                int line = 0, hatch = 0;
                if (any) {
                    float there = smoothstep(0.75f, 1f, at(seen, MASK_FIELD, fx, fz));
                    float wx = originX + x * MASK_STEP, wz = originZ + z * MASK_STEP;
                    float wet = at(water, MASK_FIELD, fx, fz);
                    float wobble = (Noise.fbm(wx / 14f, wz / 14f, 131, 2) - 0.5f) * 0.4f;
                    float coast = 1f - Math.min(1f, Math.abs(wet + wobble - 0.5f) / 0.2f);
                    boolean sea = wet + wobble > 0.5f;
                    float dx = at(ground, MASK_FIELD, fx + 2, fz) - at(ground, MASK_FIELD, fx - 2, fz), dz = at(ground, MASK_FIELD, fx, fz + 2) - at(ground, MASK_FIELD, fx, fz - 2);
                    float shade = sea ? 0 : Math.clamp((dx + dz) * -0.09f + (float) Math.sqrt(dx * dx + dz * dz) * 0.06f, 0f, 1f);
                    line = Math.round(255 * coast * there);
                    hatch = Math.round(255 * shade * there);
                }
                // alpha: 1 where there is ground, 0 over the void (the shader puts its stars there)
                int solid = 255;
                if (hollow) {
                    float lx = x * MASK_STEP, lz = z * MASK_STEP;
                    solid = Math.clamp(Math.round((1 - at(voids, FIELD, lx + BORDER - 0.5f, lz + BORDER - 0.5f)) * 255), 0, 255);
                }
                out[x + z * MASK] = solid << 24 | v << 16 | line << 8 | hatch;
            }
        }
        return out;
    }

    // ---- relief ----

    /** Ground above the sea on a grid of {@link #CELL} blocks, sinking back into the paper some way past what is explored. */
    private float[] relief(float[] heights, float[] explored) {
        float[] out = new float[HEIGHTS * HEIGHTS];
        for (int z = 0; z < HEIGHTS; z++) {
            for (int x = 0; x < HEIGHTS; x++) {
                float m = explored[MARGIN * MASK_CHUNK + x * CELL / 2 + (MARGIN * MASK_CHUNK + z * CELL / 2) * MASK_FIELD];
                float h = heights[BORDER + x * CELL + (BORDER + z * CELL) * FIELD] - s.seaLevel;
                out[x + z * HEIGHTS] = Math.max(h, -4) * Math.max(smoothstep(0.4f, 0.8f, m), standing(originX + x * CELL, originZ + z * CELL));
            }
        }
        return out;
    }

    /** The ground at a place within the region, from {@link Result#heights}. */
    public static float sample(float[] heights, float x, float z) {
        float gx = Math.clamp(x / CELL, 0f, HEIGHTS - 1.001f), gz = Math.clamp(z / CELL, 0f, HEIGHTS - 1.001f);
        int i = (int) gx, j = (int) gz, at = i + j * HEIGHTS;
        return lerp(lerp(heights[at], heights[at + 1], gx - i), lerp(heights[at + HEIGHTS], heights[at + HEIGHTS + 1], gx - i), gz - j);
    }

    /** A tree for every painted crown, from north to south: x, z, kind, height, colour bits. */
    private float[] trees() {
        List<float[]> list = new ArrayList<>();
        for (float size : new float[] {4.6f, 5.8f, 7f, 8f}) {
            int x0 = (int) Math.floor(originX / size) - 1, x1 = (int) Math.ceil((originX + REGION_BLOCKS) / size) + 1;
            int z0 = (int) Math.floor(originZ / size) - 1, z1 = (int) Math.ceil((originZ + REGION_BLOCKS) / size) + 1;
            for (int gz = z0; gz <= z1; gz++) {
                for (int gx = x0; gx <= x1; gx++) {
                    // the same spots as Noise.cells uses for the crowns
                    float wx = (gx + 0.15f + 0.7f * Noise.rand(gx, gz, 61)) * size, wz = (gz + 0.15f + 0.7f * Noise.rand(gx, gz, 68)) * size;
                    float lx = wx - originX, lz = wz - originZ;
                    if (lx < 0 || lz < 0 || lx >= REGION_BLOCKS || lz >= REGION_BLOCKS) continue;
                    int at = index((int) Math.floor(wx) >> 4, (int) Math.floor(wz) >> 4);
                    if (at < 0 || s.chunks[at] == null) continue;
                    BiomePalette p = filledPalettes[at] == null ? BiomePalette.DEFAULT : filledPalettes[at];
                    if (crownSize(p) != size) continue;
                    float id = Noise.rand(gx, gz, 74);
                    if (canopyCover(wx, wz) <= 0.2f + id * 0.3f || s.roofed && amount(IS_ROCK, wx, wz) > 0.4f) continue;
                    boolean conifer = p.style() == Style.TAIGA || Colors.isCold(p);
                    int kind = conifer ? MapMesh.CONIFER : p.style() == Style.SAVANNA || p.style() == Style.NETHER ? MapMesh.FLAT_TREE : MapMesh.ROUND_TREE;
                    float tall = size * (conifer ? 2.2f : 1.55f) * (0.8f + 0.45f * Noise.rand(gx, gz, 75));
                    int color = Colors.mix(p.canopy(), p.canopyLight(), 0.25f + 0.5f * Noise.rand(gx, gz, 76));
                    // it stands at the near edge of its painted crown
                    list.add(new float[] {lx, lz + size * 0.3f, kind, tall, Float.intBitsToFloat(color & 0xFFFFFF)});
                }
            }
        }
        list.sort((p, q) -> Float.compare(p[1], q[1]));
        float[] out = new float[list.size() * TREE];
        for (int i = 0; i < list.size(); i++) System.arraycopy(list.get(i), 0, out, i * TREE, TREE);
        return out;
    }

    // ---- helpers ----

    /** Box blur in place, both directions. */
    private static void blur(float[] f, int size, int radius) {
        float[] tmp = new float[f.length];
        float norm = 1f / (2 * radius + 1);
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                float sum = 0;
                for (int k = -radius; k <= radius; k++) sum += f[Math.clamp(x + k, 0, size - 1) + z * size];
                tmp[x + z * size] = sum * norm;
            }
        }
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                float sum = 0;
                for (int k = -radius; k <= radius; k++) sum += tmp[x + Math.clamp(z + k, 0, size - 1) * size];
                f[x + z * size] = sum * norm;
            }
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float smooth(float t) {
        return t * t * (3 - 2 * t);
    }

    private static float smoothstep(float a, float b, float x) {
        float t = Math.clamp((x - a) / (b - a), 0f, 1f);
        return t * t * (3 - 2 * t);
    }
}
