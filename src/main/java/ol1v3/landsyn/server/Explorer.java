package ol1v3.landsyn.server;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import ol1v3.landsyn.data.ChunkKey;
import ol1v3.landsyn.data.ExploredArea;

/** Reveals the land around a spot on a map, from the chunks that are loaded. The same on a server and on a client. */
public final class Explorer {
    private static final int REFRESH_TICKS = 20 * 60, REFRESH_HERE = 20 * 5;

    public interface Listener {
        void changed(long key, boolean isNew);
    }

    private Explorer() {
    }

    public static void explore(Level level, PlayerMap map, String dim, int px, int pz, int radius, int budget, Listener listener) {
        int layers = Layers.count(level);
        // a column under a roof is read block by block
        if (layers > 1) budget = Math.min(budget, 10);
        ExploredArea area = map.area(Layers.key(dim, 0, layers));
        Long2LongOpenHashMap sampled = map.sampled(dim);
        long now = level.getGameTime();
        int r = (radius >> 4) + 1, cx0 = px >> 4, cz0 = pz >> 4;
        for (int dz = -r; dz <= r && budget > 0; dz++) {
            for (int dx = -r; dx <= r && budget > 0; dx++) {
                int cx = cx0 + dx, cz = cz0 + dz;
                // the chunk counts when its nearest point is within the radius
                int nx = Math.clamp(px, cx << 4, (cx << 4) + 15) - px;
                int nz = Math.clamp(pz, cz << 4, (cz << 4) + 15) - pz;
                if (nx * nx + nz * nz > radius * radius) continue;
                long key = ChunkKey.of(cx, cz);
                boolean known = area.chunks.containsKey(key);
                if (known && sampled.containsKey(key)) {
                    // once for everything around since the world was loaded, then only what is close by
                    boolean close = Math.abs(dx) <= 1 && Math.abs(dz) <= 1;
                    if (!close || now - sampled.get(key) < (dx == 0 && dz == 0 ? REFRESH_HERE : REFRESH_TICKS)) continue;
                }
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                //? if <1.21.6 {
                /*// these versions hand out a new chunk before its neighbours' trees have grown into it
                if (!neighboursLoaded(level, cx, cz)) continue;
                *///?}
                budget--;
                sampled.put(key, now);
                boolean changed = Layers.put(map, dim, cx, cz, ChunkSampler.sheets(level, chunk));
                Portals.look(map, dim, chunk);
                if (!changed && known) continue;
                map.dirty = true;
                map.glimpses(dim).remove(key);
                listener.changed(key, !known);
            }
        }
    }

    //? if <1.21.6 {
    /*private static boolean neighboursLoaded(Level level, int cx, int cz) {
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++)
                if ((dx != 0 || dz != 0) && level.getChunkSource().getChunkNow(cx + dx, cz + dz) == null) return false;
        return true;
    }
    *///?}
}
