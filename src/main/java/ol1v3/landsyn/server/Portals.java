package ol1v3.landsyn.server;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import ol1v3.landsyn.data.Landmark;
import org.jspecify.annotations.Nullable;

/**
 * Lit nether portals, End portals and End gateways in explored land are sketched on the map, and struck from it once
 * they are gone. The exit portal of a dimension with a dragon fight (the End's, in the middle of the world) is
 * sketched from the start, lit or not.
 */
public final class Portals {
    private static final String ID = "portal@";

    private record Found(BlockPos pos, String icon) {
    }

    private Portals() {
    }

    static void look(PlayerMap map, String dim, LevelChunk chunk) {
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        Found found = find(chunk);
        Landmark known = null;
        for (Landmark l : map.landmarks)
            if (l.id().startsWith(ID) && l.dimension().equals(dim) && l.x() >= x0 && l.x() < x0 + 16 && l.z() >= z0 && l.z() < z0 + 16) known = l;
        if (found == null) {
            if (known != null) {
                map.landmarks.remove(known);
                map.dirty = true;
            }
            return;
        }
        if (known != null) {
            if (known.icon().equals(found.icon)) return;
            // a dark exit portal lit, or the other way round
            map.landmarks.remove(known);
        }
        // the same portal, reaching over from the next chunk
        for (Landmark l : map.landmarks)
            if (l.id().startsWith(ID) && l.dimension().equals(dim) && l.icon().equals(found.icon) && Math.abs(l.x() - found.pos.getX()) < 24
                && Math.abs(l.z() - found.pos.getZ()) < 24 && (l.x() == found.pos.getX() || l.z() == found.pos.getZ() || !found.icon.equals(NETHER))) return;
        map.landmarks.add(new Landmark(ID + dim + "," + found.pos.getX() + "," + found.pos.getZ(), dim, found.pos.getX(), found.pos.getZ(), found.icon, ""));
        map.dirty = true;
    }

    private static final String NETHER = "sketch/nether_portal", END = "sketch/end_portal", GATEWAY = "sketch/end_gateway";

    private static @Nullable Found find(LevelChunk chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        for (int s = 0; s < sections.length; s++) {
            LevelChunkSection section = sections[s];
            if (section.hasOnlyAir() || !section.maybeHas(Portals::portal)) continue;
            for (int i = 0; i < 4096; i++) {
                int x = i & 15, z = i >> 4 & 15, y = i >> 8;
                var state = section.getBlockState(x, y, z);
                if (portal(state)) {
                    String icon = state.is(Blocks.NETHER_PORTAL) ? NETHER : state.is(Blocks.END_GATEWAY) ? GATEWAY : END;
                    return new Found(new BlockPos(chunk.getPos().getMinBlockX() + x, chunk.getSectionYFromSectionIndex(s) * 16 + y, chunk.getPos().getMinBlockZ() + z), icon);
                }
            }
        }
        // the exit portal, dark until the dragon has fallen, stands at the middle of the world
        if (chunk.getPos().getMinBlockX() == 0 && chunk.getPos().getMinBlockZ() == 0 && chunk.getLevel() instanceof net.minecraft.server.level.ServerLevel level && level.getDragonFight() != null)
            return new Found(BlockPos.ZERO, END);
        return null;
    }

    private static boolean portal(net.minecraft.world.level.block.state.BlockState state) {
        return state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_GATEWAY);
    }
}
