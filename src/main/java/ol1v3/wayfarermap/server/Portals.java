package ol1v3.wayfarermap.server;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import ol1v3.wayfarermap.data.Landmark;
import org.jspecify.annotations.Nullable;

/** Lit nether portals in explored land are sketched on the map, and struck from it once they are gone. */
public final class Portals {
    private static final String ID = "portal@", ICON = "sketch/nether_portal";

    private Portals() {
    }

    static void look(PlayerMap map, String dim, LevelChunk chunk) {
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        BlockPos found = find(chunk);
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
        if (known != null) return;
        // the same portal, reaching over from the next chunk
        for (Landmark l : map.landmarks)
            if (l.id().startsWith(ID) && l.dimension().equals(dim) && Math.abs(l.x() - found.getX()) < 24 && Math.abs(l.z() - found.getZ()) < 24
                && (l.x() == found.getX() || l.z() == found.getZ())) return;
        map.landmarks.add(new Landmark(ID + dim + "," + found.getX() + "," + found.getZ(), dim, found.getX(), found.getZ(), ICON, ""));
        map.dirty = true;
    }

    private static @Nullable BlockPos find(LevelChunk chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        for (int s = 0; s < sections.length; s++) {
            LevelChunkSection section = sections[s];
            if (section.hasOnlyAir() || !section.maybeHas(state -> state.is(Blocks.NETHER_PORTAL))) continue;
            for (int i = 0; i < 4096; i++) {
                int x = i & 15, z = i >> 4 & 15, y = i >> 8;
                if (section.getBlockState(x, y, z).is(Blocks.NETHER_PORTAL))
                    return new BlockPos(chunk.getPos().getMinBlockX() + x, chunk.getSectionYFromSectionIndex(s) * 16 + y, chunk.getPos().getMinBlockZ() + z);
            }
        }
        return null;
    }
}
