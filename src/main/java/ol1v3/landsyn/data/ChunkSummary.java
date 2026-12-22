package ol1v3.landsyn.data;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Arrays;

/**
 * What the map keeps of one explored chunk: enough to paint it, small enough to save and send.
 * <ul>
 * <li>{@code biome}: the biome id at the chunk's middle, at the surface;</li>
 * <li>{@link #HEIGHTS} ground heights on a 4 by 4 grid (one per 4 by 4 blocks, under trees), as
 * {@code (y - minY) / 2} clamped to a byte;</li>
 * <li>{@link #SURFACES} what is on top on an 8 by 8 grid (one per 2 by 2 blocks): the block's map colour id, or one of
 * the codes below;</li>
 * <li>{@link #WATER} water depth on the same 8 by 8 grid, 0 for dry land.</li>
 * </ul>
 */
public final class ChunkSummary {
    public static final int HEIGHTS = 16;
    public static final int SURFACES = 64;
    public static final int WATER = 64;
    public static final int SIZE = HEIGHTS + SURFACES + WATER;
    public static final int OFF_SURFACE = HEIGHTS;
    public static final int OFF_WATER = HEIGHTS + SURFACES;

    /** Surface codes above the map colour ids (which are 0 to 63). */
    public static final int SURFACE_CANOPY = 100;
    public static final int SURFACE_SNOW = 101;
    public static final int SURFACE_PATH = 102;
    public static final int SURFACE_FARMLAND = 103;
    public static final int SURFACE_BUILDING = 104;
    /** Solid rock, where a map has several layers. */
    public static final int SURFACE_ROCK = 105;
    /** Nothing at all down to the bottom of the world (the End's void). Older maps say so as colour 0 at the lowest height. */
    public static final int SURFACE_VOID = 106;
    /** Added to a code where a map has layers: ground seen further down, or rock with a floor above or below it. */
    public static final int FAR = 0x80;

    public final String biome;
    public final byte[] data;

    public ChunkSummary(String biome, byte[] data) {
        if (data.length != SIZE) throw new IllegalArgumentException("chunk summary of " + data.length + " bytes");
        this.biome = biome.intern();
        this.data = data;
    }

    public int height(int i, int j) {
        return data[i + j * 4] & 0xFF;
    }

    public int surface(int i, int j) {
        return data[OFF_SURFACE + i + j * 8] & 0x7F;
    }

    /** Whether this cell of the 8 by 8 grid is void, also as maps from before {@link #SURFACE_VOID} wrote it. */
    public boolean isVoid(int i, int j) {
        int code = surface(i, j);
        return code == SURFACE_VOID || code == 0 && height(i >> 1, j >> 1) == 0 && !far(i, j);
    }

    public boolean far(int i, int j) {
        return data[OFF_SURFACE + i + j * 8] < 0;
    }

    public int water(int i, int j) {
        return data[OFF_WATER + i + j * 8] & 0xFF;
    }

    public boolean sameAs(ChunkSummary other) {
        return other != null && other.biome.equals(biome) && Arrays.equals(other.data, data);
    }

    public void write(DataOutput out) throws IOException {
        out.writeUTF(biome);
        out.write(data);
    }

    public static ChunkSummary read(DataInput in) throws IOException {
        String biome = in.readUTF();
        byte[] data = new byte[SIZE];
        in.readFully(data);
        return new ChunkSummary(biome, data);
    }
}
