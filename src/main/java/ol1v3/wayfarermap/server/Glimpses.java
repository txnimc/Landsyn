package ol1v3.wayfarermap.server;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import ol1v3.wayfarermap.data.ChunkKey;
import ol1v3.wayfarermap.data.ExploredArea;

/**
 * Seen from afar: standing well above the land around, a player sketches the country in view onto their map, in
 * pencil, until they walk there. Only looks at chunks that are loaded anyway, a few at a time.
 */
public final class Glimpses {
    private static final int RISE = 18;
    private static final int CHECKS = 200, LOOKS = 24;

    private Glimpses() {
    }

    /** Bits 0 to 15: water in each of the 4 by 4 cells. Bits 16 to 23: the highest ground, halved, above the bottom. */
    static int pack(ServerLevel level, LevelChunk chunk) {
        int bits = 0, top = 0, minY = level.getMinY();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 16; i++) {
            int x = (i & 3) * 4 + 2, z = (i >> 2) * 4 + 2;
            int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            top = Math.max(top, y - minY);
            pos.set(chunk.getPos().getMinBlockX() + x, y, chunk.getPos().getMinBlockZ() + z);
            boolean water = chunk.getBlockState(pos).getFluidState().is(FluidTags.WATER);
            pos.move(0, -1, 0);
            if (water || chunk.getBlockState(pos).getFluidState().is(FluidTags.WATER)) bits |= 1 << i;
        }
        return bits | Math.clamp(top >> 1, 0, 255) << 16;
    }

    static void look(ServerPlayer player, PlayerMap map, String dim) {
        ServerLevel level = player.level();
        if (player.isSpectator() || level.dimensionType().hasCeiling()) return;
        double eyeY = player.getEyeY(), px = player.getX(), pz = player.getZ();
        if (!onHeight(level, px, eyeY, pz) || !level.canSeeSky(player.blockPosition().above())) return;

        ExploredArea area = map.area(dim);
        Long2IntOpenHashMap seen = map.glimpses(dim);
        int r = Math.min(32, Math.min(player.requestedViewDistance(), level.getServer().getPlayerList().getViewDistance()));
        int side = 2 * r + 1, cx0 = player.getBlockX() >> 4, cz0 = player.getBlockZ() >> 4;
        int looks = LOOKS;
        for (int n = 0; n < CHECKS && looks > 0; n++) {
            map.lookCursor = (map.lookCursor + 1) % (side * side);
            int dx = map.lookCursor % side - r, dz = map.lookCursor / side - r;
            if (dx * dx + dz * dz > r * r) continue;
            long key = ChunkKey.of(cx0 + dx, cz0 + dz);
            if (seen.containsKey(key) || area.chunks.containsKey(key)) continue;
            LevelChunk chunk = level.getChunkSource().getChunkNow(cx0 + dx, cz0 + dz);
            if (chunk == null) continue;
            looks--;
            if (!inView(level, px, eyeY, pz, chunk)) continue;
            seen.put(key, pack(level, chunk));
            map.dirty = true;
            ServerMaps.glimpsed(player, dim, key);
        }
    }

    private static int ground(ServerLevel level, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        LevelChunk chunk = level.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
        return chunk == null ? Integer.MIN_VALUE : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, bx & 15, bz & 15);
    }

    private static boolean onHeight(ServerLevel level, double px, double eyeY, double pz) {
        double sum = 0;
        int n = 0;
        for (int k = 0; k < 8; k++) {
            int y = ground(level, px + Math.cos(k * Math.PI / 4) * 64, pz + Math.sin(k * Math.PI / 4) * 64);
            if (y == Integer.MIN_VALUE) continue;
            sum += y;
            n++;
        }
        return n >= 4 && eyeY - sum / n >= RISE;
    }

    /** Whether nothing on the way rises above the line from the eye to a little over the chunk's middle. */
    private static boolean inView(ServerLevel level, double px, double eyeY, double pz, LevelChunk target) {
        double tx = target.getPos().getMinBlockX() + 8, tz = target.getPos().getMinBlockZ() + 8;
        double ty = target.getHeight(Heightmap.Types.MOTION_BLOCKING, 8, 8) + 4;
        double dist = Math.sqrt((tx - px) * (tx - px) + (tz - pz) * (tz - pz));
        for (double d = 24; d < dist - 16; d += 16) {
            double t = d / dist;
            if (ground(level, px + (tx - px) * t, pz + (tz - pz) * t) > eyeY + (ty - eyeY) * t) return false;
        }
        return true;
    }
}
