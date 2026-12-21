package ol1v3.landsyn.api;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;

/**
 * An area to show on the map: a claim, a kingdom, a danger zone. It gets an inked border, a wash of its colour along
 * the inside, and its name written across it.
 *
 * @param id       your own, {@code <modid>:<anything>}
 * @param name     written on the map, may be empty
 * @param color    0xRRGGBB
 * @param outlines closed lines of x, z, x, z... in blocks, with the area to the right of the way they go seen from
 *                 above with north up (the factories take care of that)
 */
public record MapRegion(String id, String name, int color, List<float[]> outlines) {
    private static final int MOST_POINTS = 20000;

    /** Whole chunks, with holes and separate parts as they come. */
    public static MapRegion chunks(String id, String name, int color, Collection<ChunkPos> chunks) {
        Set<Long> all = new HashSet<>();
        for (ChunkPos chunk : chunks) all.add(corner(chunk.x(), chunk.z()));
        // every side without a neighbour, by the corner it starts from
        Map<Long, List<Long>> sides = new HashMap<>();
        for (long key : all) {
            int x = (int) key, z = (int) (key >> 32);
            if (!all.contains(corner(x, z - 1))) side(sides, x, z, x + 1, z);
            if (!all.contains(corner(x + 1, z))) side(sides, x + 1, z, x + 1, z + 1);
            if (!all.contains(corner(x, z + 1))) side(sides, x + 1, z + 1, x, z + 1);
            if (!all.contains(corner(x - 1, z))) side(sides, x, z + 1, x, z);
        }
        List<float[]> outlines = new ArrayList<>();
        while (!sides.isEmpty()) {
            long start = sides.keySet().iterator().next(), at = start;
            List<Long> loop = new ArrayList<>();
            do {
                loop.add(at);
                List<Long> next = sides.get(at);
                long to = next.remove(next.size() - 1);
                if (next.isEmpty()) sides.remove(at);
                at = to;
            } while (at != start);
            // through the middle of each side, which rounds the corners off
            float[] line = new float[loop.size() * 2];
            for (int i = 0; i < loop.size(); i++) {
                long a = loop.get(i), b = loop.get((i + 1) % loop.size());
                line[i * 2] = ((int) a + (int) b) * 8f;
                line[i * 2 + 1] = ((int) (a >> 32) + (int) (b >> 32)) * 8f;
            }
            outlines.add(line);
        }
        return new MapRegion(id, name, color, outlines);
    }

    /** One area within corners x, z, x, z... in blocks, in either direction. The map rounds the corners a little. */
    public static MapRegion outline(String id, String name, int color, float... corners) {
        int n = corners.length / 2;
        if (n < 3) throw new IllegalArgumentException("An outline needs three corners or more");
        double area = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            area += (double) corners[i * 2] * corners[j * 2 + 1] - (double) corners[j * 2] * corners[i * 2 + 1];
        }
        List<Float> line = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int a = area < 0 ? n - 1 - i : i, b = area < 0 ? Math.floorMod(a - 1, n) : (a + 1) % n;
            float ax = corners[a * 2], az = corners[a * 2 + 1], bx = corners[b * 2], bz = corners[b * 2 + 1];
            int cuts = Math.clamp((int) (Math.hypot(bx - ax, bz - az) / 16), 1, 200);
            for (int k = 0; k < cuts; k++) {
                float t = (k + 0.5f) / cuts;
                line.add(ax + (bx - ax) * t);
                line.add(az + (bz - az) * t);
            }
        }
        float[] points = new float[line.size()];
        for (int i = 0; i < points.length; i++) points[i] = line.get(i);
        return new MapRegion(id, name, color, List.of(points));
    }

    private static long corner(int x, int z) {
        return x & 0xFFFFFFFFL | (long) z << 32;
    }

    private static void side(Map<Long, List<Long>> sides, int ax, int az, int bx, int bz) {
        sides.computeIfAbsent(corner(ax, az), k -> new ArrayList<>(2)).add(corner(bx, bz));
    }

    public void write(DataOutput out) throws IOException {
        out.writeUTF(id);
        out.writeUTF(name);
        out.writeInt(color);
        int points = 0, lines = 0;
        for (float[] line : outlines) if ((points += line.length / 2) <= MOST_POINTS) lines++;
            else break;
        out.writeInt(lines);
        for (float[] line : outlines.subList(0, lines)) {
            out.writeInt(line.length);
            for (float f : line) out.writeFloat(f);
        }
    }

    public static MapRegion read(DataInput in) throws IOException {
        String id = in.readUTF(), name = in.readUTF();
        int color = in.readInt(), lines = in.readInt();
        List<float[]> outlines = new ArrayList<>();
        for (int i = 0; i < lines; i++) {
            float[] line = new float[Math.clamp(in.readInt(), 0, MOST_POINTS * 2)];
            for (int k = 0; k < line.length; k++) line[k] = in.readFloat();
            outlines.add(line);
        }
        return new MapRegion(id, name, color, outlines);
    }

    /** The same area: what the map compares to see whether it has to be sent again. */
    public int look() {
        int h = java.util.Objects.hash(id, name, color);
        for (float[] line : outlines) h = h * 31 + java.util.Arrays.hashCode(line);
        return h;
    }
}
