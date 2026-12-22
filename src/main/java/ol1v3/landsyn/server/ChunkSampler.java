package ol1v3.landsyn.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import ol1v3.landsyn.data.ChunkSummary;

/** Reads the summary of a loaded chunk from its heightmaps: cheap, no block scans beyond a few blocks per column. */
public final class ChunkSampler {
    private ChunkSampler() {
    }

    public static ChunkSummary sample(Level level, LevelChunk chunk) {
        byte[] data = new byte[ChunkSummary.SIZE];
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        int minY = level.getMinY();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        // ground heights, 4 by 4 (under the trees; the water surface where there is water)
        for (int j = 0; j < 4; j++) {
            for (int i = 0; i < 4; i++) {
                int x = i * 4 + 2, z = j * 4 + 2;
                int ground = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                int y = Math.max(ground, minY);
                data[i + j * 4] = (byte) Math.clamp((y - minY) >> 1, 0, 255);
            }
        }

        // surfaces and water, 8 by 8 (a chunk's getHeight is the top block itself, a level's is the space above it)
        for (int j = 0; j < 8; j++) {
            for (int i = 0; i < 8; i++) {
                int x = i * 2 + (((i + j) & 1) == 0 ? 0 : 1), z = j * 2 + (((i * 3 + j) & 1) == 0 ? 1 : 0);
                int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                int worldTop = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                pos.set(baseX + x, worldTop, baseZ + z);
                BlockState surface = chunk.getBlockState(pos);
                int code;
                int depth = 0;
                if (worldTop < minY) {
                    // nothing at all down to the bottom of the world: the void
                    code = ChunkSummary.SURFACE_VOID;
                } else if (surface.is(BlockTags.LEAVES)) {
                    code = ChunkSummary.SURFACE_CANOPY;
                } else if (surface.is(Blocks.SNOW) || surface.is(Blocks.POWDER_SNOW)) {
                    code = ChunkSummary.SURFACE_SNOW;
                } else {
                    pos.set(baseX + x, top, baseZ + z);
                    BlockState state = chunk.getBlockState(pos);
                    if (!state.getFluidState().isEmpty() && state.getFluidState().is(FluidTags.WATER)) {
                        int floor = level.isClientSide() ? floor(chunk, pos, top) : chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
                        depth = Math.clamp(top - floor, 1, 255);
                        code = net.minecraft.world.level.material.MapColor.WATER.id;
                    } else {
                        code = surfaceCode(level, pos, state);
                    }
                }
                data[ChunkSummary.OFF_SURFACE + i + j * 8] = (byte) code;
                data[ChunkSummary.OFF_WATER + i + j * 8] = (byte) depth;
            }
        }

        int midX = baseX + 8, midZ = baseZ + 8;
        int surfaceY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 8, 8);
        // from the chunk itself: it may be one read from the files, on another thread
        Holder<Biome> biome = chunk.getBiome(midX, surfaceY, midZ);
        String biomeId = biome.unwrapKey().map(key -> key.identifier().toString()).orElse("minecraft:plains");
        return new ChunkSummary(biomeId, data);
    }

    /** A chunk's sheets, see {@link Layers}: one, or one for each range of heights under a roof. */
    public static ChunkSummary[] sheets(Level level, LevelChunk chunk) {
        int count = Layers.count(level);
        return count == 1 ? new ChunkSummary[] {sample(level, chunk)} : underRoof(level, chunk, count);
    }

    /** A spot to stand on, with {@code open} blocks of room above it; {@code depth} of a fluid, {@code code} of its surface. */
    private record Floor(int y, int open, int code, int depth) {
    }

    /** Less room than this above a floor is only a crack in the rock. */
    private static final int ROOM = 3;

    private static ChunkSummary[] underRoof(Level level, LevelChunk chunk, int count) {
        byte[][] data = new byte[count][ChunkSummary.SIZE];
        int[][] heights = new int[count][16];
        int minY = level.getMinY();
        String[] biomes = new String[count];
        int[] nearest = {99, 99, 99};
        java.util.List<Floor> floors = new java.util.ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int j = 0; j < 8; j++) {
            for (int i = 0; i < 8; i++) {
                int x = chunk.getPos().getMinBlockX() + i * 2 + ((i + j) & 1), z = chunk.getPos().getMinBlockZ() + j * 2 + ((i * 3 + j + 1) & 1);
                floors(level, chunk, pos.set(x, 0, z), floors);
                for (int layer = 0; layer < count; layer++) {
                    int low = Layers.bottom(level, layer), high = Layers.bottom(level, layer + 1);
                    Floor best = null, below = null;
                    boolean elsewhere = false;
                    for (Floor f : floors) {
                        if (f.y >= high) elsewhere = true;
                        else if (f.y >= low) {
                            if (best == null || f.open > best.open) best = f;
                        } else if (f.y + f.open > low + 4) below = f;
                        else elsewhere = true;
                    }
                    Floor seen = best != null ? best : below;
                    int code = seen == null ? ChunkSummary.SURFACE_ROCK : seen.code, y = seen == null ? Layers.wall(level, layer) : seen.y;
                    if (seen == null ? elsewhere : best == null) code |= ChunkSummary.FAR;
                    data[layer][ChunkSummary.OFF_SURFACE + i + j * 8] = (byte) code;
                    data[layer][ChunkSummary.OFF_WATER + i + j * 8] = (byte) (seen == null ? 0 : seen.depth);
                    heights[layer][(i >> 1) + (j >> 1) * 4] += y - minY;
                    int middle = Math.abs(i - 4) + Math.abs(j - 4) + (seen == null ? 50 : 0);
                    if (middle < nearest[layer]) {
                        nearest[layer] = middle;
                        biomes[layer] = chunk.getBiome(x, y, z).unwrapKey().map(key -> key.identifier().toString()).orElse("minecraft:nether_wastes");
                    }
                }
            }
        }
        ChunkSummary[] sheets = new ChunkSummary[count];
        for (int layer = 0; layer < count; layer++) {
            for (int i = 0; i < 16; i++) data[layer][i] = (byte) Math.clamp(heights[layer][i] / 8, 0, 255);
            sheets[layer] = new ChunkSummary(biomes[layer], data[layer]);
        }
        return sheets;
    }

    /** Every floor of a column, from the roof down. Fungus caps hide the ground under them, as leaves do. */
    private static void floors(Level level, LevelChunk chunk, BlockPos.MutableBlockPos pos, java.util.List<Floor> floors) {
        floors.clear();
        int open = 0;
        boolean cap = false;
        for (int y = Layers.roof(level) - 1; y >= level.getMinY(); y--) {
            BlockState state = chunk.getBlockState(pos.setY(y));
            if (state.is(BlockTags.WART_BLOCKS) || state.is(BlockTags.LEAVES) || state.is(Blocks.SHROOMLIGHT)) {
                // a cap against the ceiling is no room to stand in
                open++;
                cap = true;
                continue;
            }
            // falling and spreading lava is looked through
            boolean fluid = state.getFluidState().isSource();
            if (!fluid && !state.is(BlockTags.BLOCKS_MOTION_IN_HEIGHTMAP) || state.is(BlockTags.LOGS)) {
                open++;
                continue;
            }
            int depth = 0;
            if (fluid) {
                int top = y;
                while (y > level.getMinY() && !chunk.getBlockState(pos.setY(y - 1)).getFluidState().isEmpty()) y--;
                depth = Math.clamp(top - y + 1, 1, 255);
                pos.setY(top);
            }
            if (open >= ROOM) floors.add(new Floor(pos.getY(), open, cap && !fluid ? ChunkSummary.SURFACE_CANOPY : surfaceCode(level, pos, state), depth));
            open = 0;
            cap = false;
        }
    }

    /** Clients are not sent the height of the sea floor: down through the water. */
    private static int floor(LevelChunk chunk, BlockPos.MutableBlockPos pos, int top) {
        int y = top;
        while (top - y < 64 && y > chunk.getMinY() && !chunk.getBlockState(pos.setY(y)).getFluidState().isEmpty()) y--;
        return y;
    }

    private static int surfaceCode(Level level, BlockPos pos, BlockState state) {
        if (state.is(BlockTags.LEAVES)) return ChunkSummary.SURFACE_CANOPY;
        if (state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.SNOW) || state.is(Blocks.POWDER_SNOW)) return ChunkSummary.SURFACE_SNOW;
        if (state.is(Blocks.DIRT_PATH)) return ChunkSummary.SURFACE_PATH;
        if (state.is(Blocks.FARMLAND)) return ChunkSummary.SURFACE_FARMLAND;
        if (state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.WOODEN_SLABS)
            || state.is(BlockTags.STAIRS) || state.is(BlockTags.SLABS) || state.is(BlockTags.WALLS))
            return ChunkSummary.SURFACE_BUILDING;
        return state.getMapColor(level, pos).id & 63;
    }
}
