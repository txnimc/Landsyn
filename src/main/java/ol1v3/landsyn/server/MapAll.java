package ol1v3.landsyn.server;

import com.mojang.brigadier.CommandDispatcher;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import java.io.DataInputStream;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.chunk.status.ChunkType;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.ticks.LevelChunkTicks;
import ol1v3.landsyn.Landsyn;
import ol1v3.landsyn.data.ChunkKey;
import ol1v3.landsyn.data.Landmark;
import org.jspecify.annotations.Nullable;

/**
 * {@code /mapAll}, for operators: puts every chunk of this dimension that has ever been generated, with its
 * structures, on the map of everyone online. Chunks that are not loaded are read from the world's files in the
 * background, without loading them into the game.
 */
public final class MapAll {
    private static final int AT_ONCE = 96;
    private static @Nullable Job job;

    private record Found(long key, LevelChunk chunk, List<Landmark> structures) {
    }

    private static final class Job {
        final CommandSourceStack source;
        final ServerLevel level;
        final String dim;
        final LongArrayFIFOQueue todo = new LongArrayFIFOQueue();
        final ConcurrentLinkedQueue<Optional<Found>> done = new ConcurrentLinkedQueue<>();
        int total, reading, finished, mapped;
        long toldAt = System.nanoTime();

        Job(CommandSourceStack source) {
            this.source = source;
            level = source.getLevel();
            dim = level.dimension().identifier().toString();
        }
    }

    private MapAll() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("mapAll").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)).executes(context -> start(context.getSource())));
    }

    static void stop() {
        job = null;
    }

    private static int start(CommandSourceStack source) {
        if (job != null) {
            source.sendFailure(Component.translatable("landsyn.map_all.busy"));
            return 0;
        }
        Job next = new Job(source);
        // what was only just generated has to be in the files too
        next.level.getChunkSource().save(true);
        Path folder = DimensionType.getStorageFolder(next.level.dimension(), source.getServer().getWorldPath(LevelResource.ROOT)).resolve("region");
        if (Files.isDirectory(folder)) {
            try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "r.*.mca")) {
                for (Path file : files) list(file, next.todo);
            } catch (Exception e) {
                Landsyn.LOG.error("Could not list the chunks in {}", folder, e);
            }
        }
        next.total = next.todo.size();
        if (next.total == 0) {
            source.sendFailure(Component.translatable("landsyn.map_all.nothing"));
            return 0;
        }
        job = next;
        source.sendSuccess(() -> Component.translatable("landsyn.map_all.started", next.total), true);
        return next.total;
    }

    /** The chunks in a region file: each has a place in the table the file starts with. */
    private static void list(Path file, LongArrayFIFOQueue into) {
        String[] name = file.getFileName().toString().split("\\.");
        try (InputStream raw = Files.newInputStream(file); DataInputStream in = new DataInputStream(raw)) {
            int rx = Integer.parseInt(name[1]), rz = Integer.parseInt(name[2]);
            byte[] table = in.readNBytes(4096);
            for (int i = 0; i + 3 < table.length; i += 4) {
                if ((table[i] | table[i + 1] | table[i + 2] | table[i + 3]) == 0) continue;
                int at = i / 4;
                into.enqueue(ChunkKey.of(rx * 32 + (at & 31), rz * 32 + (at >> 5)));
            }
        } catch (Exception e) {
            Landsyn.LOG.warn("Could not read {}", file, e);
        }
    }

    static void tick() {
        Job now = job;
        if (now == null) return;
        while (now.reading < AT_ONCE && !now.todo.isEmpty()) {
            long key = now.todo.dequeueLong();
            int x = ChunkKey.x(key), z = ChunkKey.z(key);
            LevelChunk loaded = now.level.getChunkSource().getChunkNow(x, z);
            now.reading++;
            if (loaded != null) now.done.add(Optional.of(new Found(key, loaded, structures(now, loaded))));
            else read(now, key).whenComplete((found, error) -> {
                if (error != null) Landsyn.LOG.warn("Could not read chunk {}, {}", x, z, error);
                now.done.add(error != null || found == null ? Optional.empty() : Optional.of(found));
            });
        }
        Optional<Found> next;
        long until = System.nanoTime() + 20_000_000;
        while (System.nanoTime() < until && (next = now.done.poll()) != null) {
            now.reading--;
            now.finished++;
            if (next.isEmpty()) continue;
            now.mapped++;
            Found found = next.get();
            ServerMaps.learnAll(now.level, now.dim, found.chunk, found.structures);
        }
        if (now.todo.isEmpty() && now.reading == 0) {
            job = null;
            Landsyn.LOG.info("Mapped {} chunks of {} for everyone online, {} more are only half generated", now.mapped, now.dim, now.total - now.mapped);
            now.source.sendSuccess(() -> Component.translatable("landsyn.map_all.done", now.mapped), true);
        } else if (System.nanoTime() - now.toldAt > 10_000_000_000L) {
            now.toldAt = System.nanoTime();
            now.source.sendSystemMessage(Component.translatable("landsyn.map_all.going", now.finished, now.total));
        }
    }

//? if >=1.21.2 {
    private static CompletableFuture<@Nullable Found> read(Job now, long key) {
        var map = now.level.getChunkSource().chunkMap;
        ChunkPos pos = new ChunkPos(ChunkKey.x(key), ChunkKey.z(key));
        return map.read(pos).thenApplyAsync(stored -> {
            if (stored.isEmpty()) return null;
            CompoundTag tag = map.upgradeChunkTag(stored.get(), -1);
            SerializableChunkData data = SerializableChunkData.parse(now.level, now.level.palettedContainerFactory(), tag);
            if (data == null || data.chunkStatus().getChunkType() != ChunkType.LEVELCHUNK) return null;
            LevelChunkSection[] sections = new LevelChunkSection[now.level.getSectionsCount()];
            for (SerializableChunkData.SectionData section : data.sectionData()) {
                int index = now.level.getSectionIndexFromSectionY(section.y());
                if (section.chunkSection() != null && index >= 0 && index < sections.length) sections[index] = section.chunkSection();
            }
            LevelChunk chunk = new LevelChunk(now.level, pos, UpgradeData.EMPTY, new LevelChunkTicks<Block>(), new LevelChunkTicks<Fluid>(), 0, sections, null, null);
            data.heightmaps().forEach(chunk::setHeightmap);
            return new Found(key, chunk, structures(now, data.structureData()));
        }, Util.backgroundExecutor());
    }

//?} else {
/*    private static CompletableFuture<@Nullable Found> read(Job now, long key) {
        var map = now.level.getChunkSource().chunkMap;
        ChunkPos pos = new ChunkPos(ChunkKey.x(key), ChunkKey.z(key));
        var biomes = now.level.registryAccess().registryOrThrow(Registries.BIOME);
        var biomeCodec = net.minecraft.world.level.chunk.PalettedContainer.codecRO(biomes.asHolderIdMap(), biomes.holderByNameCodec(),
            net.minecraft.world.level.chunk.PalettedContainer.Strategy.SECTION_BIOMES, biomes.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS));
        var stateCodec = net.minecraft.world.level.chunk.PalettedContainer.codecRW(Block.BLOCK_STATE_REGISTRY, net.minecraft.world.level.block.state.BlockState.CODEC,
            net.minecraft.world.level.chunk.PalettedContainer.Strategy.SECTION_STATES, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        return map.read(pos).thenApplyAsync(stored -> {
            if (stored.isEmpty()) return null;
            CompoundTag tag = map.upgradeChunkTag(now.level.dimension(), () -> now.level.getServer().overworld().getDataStorage(), stored.get(),
                now.level.getChunkSource().getGenerator().getTypeNameForDataFixer());
            if (net.minecraft.world.level.chunk.storage.ChunkSerializer.getChunkTypeFromTag(tag) != ChunkType.LEVELCHUNK) return null;
            LevelChunkSection[] sections = new LevelChunkSection[now.level.getSectionsCount()];
            net.minecraft.nbt.ListTag list = tag.getList("sections", 10);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag section = list.getCompound(i);
                int index = now.level.getSectionIndexFromSectionY(section.getByte("Y"));
                if (index < 0 || index >= sections.length || !section.contains("block_states", 10)) continue;
                var states = stateCodec.parse(net.minecraft.nbt.NbtOps.INSTANCE, section.getCompound("block_states")).result().orElse(null);
                if (states == null) continue;
                var biomesHere = section.contains("biomes", 10)
                    ? biomeCodec.parse(net.minecraft.nbt.NbtOps.INSTANCE, section.getCompound("biomes")).result().orElse(null) : null;
                if (biomesHere == null) biomesHere = new net.minecraft.world.level.chunk.PalettedContainer<>(biomes.asHolderIdMap(),
                    biomes.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS), net.minecraft.world.level.chunk.PalettedContainer.Strategy.SECTION_BIOMES);
                sections[index] = new LevelChunkSection(states, biomesHere);
            }
            LevelChunk chunk = new LevelChunk(now.level, pos, UpgradeData.EMPTY, new LevelChunkTicks<Block>(), new LevelChunkTicks<Fluid>(), 0, sections, null, null);
            CompoundTag heights = tag.getCompound("Heightmaps");
            for (net.minecraft.world.level.levelgen.Heightmap.Types type : net.minecraft.world.level.levelgen.Heightmap.Types.values()) {
                if (heights.contains(type.getSerializationKey(), 12)) chunk.setHeightmap(type, heights.getLongArray(type.getSerializationKey()));
            }
            return new Found(key, chunk, structures(now, tag.getCompound("structures")));
        }, Util.backgroundExecutor());
    }

*///?}

    /** Mines and buried halls stay for players to find. */
    private static boolean onSurface(@Nullable Structure structure) {
        return structure != null && structure.step() == GenerationStep.Decoration.SURFACE_STRUCTURES;
    }

    private static List<Landmark> structures(Job now, LevelChunk chunk) {
        List<Landmark> list = new ArrayList<>();
        var registry = now.level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        for (Map.Entry<Structure, StructureStart> e : chunk.getAllStarts().entrySet()) {
            Identifier id = registry.getKey(e.getKey());
            if (id != null && onSurface(e.getKey())) list.add(Discoveries.structure(id.toString(), now.dim, e.getValue().getChunkPos(), e.getValue().getBoundingBox()));
        }
        return list;
    }

//? if >=1.21.2 {
    private static List<Landmark> structures(Job now, CompoundTag stored) {
        List<Landmark> list = new ArrayList<>();
        CompoundTag starts = stored.getCompoundOrEmpty("starts");
        var registry = now.level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        for (String id : starts.keySet()) {
            Identifier key = Identifier.tryParse(id);
            if (key == null || !onSurface(registry.getValue(key))) continue;
            CompoundTag start = starts.getCompoundOrEmpty(id);
            List<BoundingBox> boxes = new ArrayList<>();
            for (var piece : start.getListOrEmpty("Children")) piece.asCompound().flatMap(p -> p.read("BB", BoundingBox.CODEC)).ifPresent(boxes::add);
            Optional<BoundingBox> box = BoundingBox.encapsulatingBoxes(boxes);
            box.ifPresent(b -> list.add(Discoveries.structure(id, now.dim, new ChunkPos(start.getIntOr("ChunkX", 0), start.getIntOr("ChunkZ", 0)), b)));
        }
        return list;
    }
//?} else {
/*    private static List<Landmark> structures(Job now, CompoundTag stored) {
        List<Landmark> list = new ArrayList<>();
        CompoundTag starts = stored.getCompound("starts");
        var registry = now.level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (String id : starts.getAllKeys()) {
            Identifier key = Identifier.tryParse(id);
            if (key == null || !onSurface(registry.get(key))) continue;
            CompoundTag start = starts.getCompound(id);
            List<BoundingBox> boxes = new ArrayList<>();
            net.minecraft.nbt.ListTag pieces = start.getList("Children", 10);
            for (int i = 0; i < pieces.size(); i++) {
                int[] bb = pieces.getCompound(i).getIntArray("BB");
                if (bb.length == 6) boxes.add(new BoundingBox(bb[0], bb[1], bb[2], bb[3], bb[4], bb[5]));
            }
            Optional<BoundingBox> box = BoundingBox.encapsulatingBoxes(boxes);
            box.ifPresent(b -> list.add(Discoveries.structure(id, now.dim, new ChunkPos(start.getInt("ChunkX"), start.getInt("ChunkZ")), b)));
        }
        return list;
    }
*///?}
}
