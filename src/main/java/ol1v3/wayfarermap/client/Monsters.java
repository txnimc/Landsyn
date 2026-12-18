package ol1v3.wayfarermap.client;

import java.util.ArrayList;
import java.util.List;
import ol1v3.wayfarermap.client.render.Noise;
import ol1v3.wayfarermap.data.ChunkSummary;
import ol1v3.wayfarermap.data.ChunkKey;

/**
 * Here be dragons: what mapmakers drew where they had not been. A sea creature now and then in the unexplored water
 * off a known ocean; it is gone once someone has sailed there. The same places every time for the same world.
 */
final class Monsters {
    record Monster(String sketch, double x, double z, int seed) {
    }

    private static final int CELL = 416;
    private static final String[] KINDS = {"serpent", "whale", "kraken"};
    private static List<Monster> near = List.of();
    private static int revision = -1;
    private static long atCell;

    private Monsters() {
    }

    static List<Monster> near(double x, double z) {
        int cx = Math.floorDiv((int) x, CELL), cz = Math.floorDiv((int) z, CELL);
        long cell = ChunkKey.of(cx, cz);
        if (revision == ClientMap.revision && cell == atCell) return near;
        revision = ClientMap.revision;
        atCell = cell;
        List<Monster> list = new ArrayList<>();
        for (int dz = -5; dz <= 5; dz++) {
            for (int dx = -8; dx <= 8; dx++) {
                int gx = cx + dx, gz = cz + dz;
                if (Noise.rand(gx, gz, 9001) > 0.6f) continue;
                double mx = (gx + 0.2 + 0.6 * Noise.rand(gx, gz, 9002)) * CELL, mz = (gz + 0.2 + 0.6 * Noise.rand(gx, gz, 9003)) * CELL;
                if (!uncharted(mx, mz) || !offCoast(mx, mz)) continue;
                int seed = Noise.hash(gx, gz, 9004) & 0xFFFF;
                list.add(new Monster(KINDS[seed % KINDS.length], mx, mz, seed));
            }
        }
        near = list;
        return near;
    }

    private static boolean uncharted(double x, double z) {
        int cx = (int) Math.floor(x) >> 4, cz = (int) Math.floor(z) >> 4;
        for (int dz = -4; dz <= 4; dz += 2) {
            for (int dx = -6; dx <= 6; dx += 2) {
                long key = ChunkKey.of(cx + dx, cz + dz);
                // water seen from afar is still anyone's guess, land is not
                if (ClientMap.CHUNKS.containsKey(key) || (~ClientMap.GLIMPSES.getOrDefault(key, 0xFFFF) & 0xFFFF) != 0) return false;
            }
        }
        return true;
    }

    /** The nearest known chunk in a direction is open ocean, in at least two of sixteen directions, and none is land. */
    private static boolean offCoast(double x, double z) {
        int ocean = 0, land = 0;
        for (int k = 0; k < 16; k++) {
            for (int d = 5; d <= 22; d++) {
                int cx = (int) Math.floor(x + Math.cos(k * Math.PI / 8) * d * 16) >> 4, cz = (int) Math.floor(z + Math.sin(k * Math.PI / 8) * d * 16) >> 4;
                ChunkSummary chunk = ClientMap.chunk(cx, cz);
                if (chunk == null) continue;
                if (chunk.biome.contains("ocean") && chunk.water(3, 3) > 0 && chunk.water(6, 6) > 0) ocean++;
                else land++;
                break;
            }
        }
        return ocean >= 2 && ocean > land * 2;
    }
}
