package ol1v3.wayfarermap.server;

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
import ol1v3.wayfarermap.data.ChunkSummary;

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
                if (surface.is(BlockTags.LEAVES)) {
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
