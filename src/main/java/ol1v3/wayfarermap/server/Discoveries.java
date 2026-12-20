package ol1v3.wayfarermap.server;

import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import ol1v3.wayfarermap.MapConfig;
import ol1v3.wayfarermap.WayfarerMap;
import ol1v3.wayfarermap.data.ChunkKey;
import ol1v3.wayfarermap.data.Landmark;
import ol1v3.wayfarermap.data.Rumour;
import org.jspecify.annotations.Nullable;

/** What finds its way onto the map by itself: structures walked into, the last grave, the boat left behind, rumours. */
public final class Discoveries {
    /** Structures people talk about. */
    public static final TagKey<Structure> RUMOURED = TagKey.create(Registries.STRUCTURE, Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, "rumoured"));
    private static final int MAX_RUMOURS = 5;
    private static final int ARRIVED = 64;

    private Discoveries() {
    }

    static void tick(ServerPlayer player, PlayerMap map, String dim) {
        if (player.isSpectator() || !player.isAlive()) return;
        if (MapConfig.structures) structures(player, map, dim);
        onTheWay(player, map, dim);
    }

    /** What needs no server to notice. */
    public static void onTheWay(Player player, PlayerMap map, String dim) {
        TreasureMaps.look(player, map, dim);
        arrivals(player, map, dim);
        vehicle(player, map, dim);
        BlockPos grave = grave(player, map, dim);
        if (grave != null && near(player, grave.getX(), grave.getZ(), 8)) {
            map.deathSeen = player.getLastDeathLocation().map(at -> death(player, at)).orElse("");
            map.dirty = true;
        }
    }

    private static boolean near(Player player, int x, int z, int distance) {
        double dx = player.getX() - x - 0.5, dz = player.getZ() - z - 0.5;
        return dx * dx + dz * dz <= distance * distance;
    }

    // ---- structures ----

    static String structureId(String structure, ChunkPos start) {
        return "structure:" + structure + "@" + start.x() + "," + start.z();
    }

    static Landmark structure(String key, String dim, ChunkPos start, BoundingBox box) {
        return new Landmark(structureId(key, start), dim, (box.minX() + box.maxX()) / 2, (box.minZ() + box.maxZ()) / 2, "structure/" + key, "");
    }

    private static void structures(ServerPlayer player, PlayerMap map, String dim) {
        ServerLevel level = player.level();
        BlockPos pos = player.blockPosition();
        var manager = level.structureManager();
        Map<Structure, LongSet> here = manager.getAllStructuresAt(pos);
        if (here.isEmpty()) return;
        var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        for (Structure structure : here.keySet()) {
            StructureStart start = manager.getStructureAt(pos, structure);
            if (start == null) continue;
            Identifier key = registry.getKey(structure);
            if (key == null) continue;
            String id = structureId(key.toString(), start.getChunkPos());
            if (map.landmarks.stream().anyMatch(l -> l.id().equals(id))) continue;
            map.rumours.removeIf(r -> r.id().equals(id));
            map.landmarks.add(structure(key.toString(), dim, start.getChunkPos(), start.getBoundingBox()));
            map.dirty = true;
        }
    }

    // ---- rumours ----

    private static void arrivals(Player player, PlayerMap map, String dim) {
        for (Rumour rumour : List.copyOf(map.rumours)) {
            if (!rumour.dimension().equals(dim) || !near(player, rumour.x(), rumour.z(), ARRIVED)) continue;
            map.rumours.remove(rumour);
            map.reveal(new Landmark(rumour.id(), dim, rumour.x(), rumour.z(), rumour.icon(), rumour.label()));
        }
    }

    /** After a trade: a wandering trader always has a story, once; a villager now and then. */
    public static void onTrade(ServerPlayer player, AbstractVillager trader) {
        if (!MapConfig.rumours) return;
        if (trader instanceof WanderingTrader) {
            if (!trader.addTag(WayfarerMap.MOD_ID + ".told")) return;
        } else if (player.getRandom().nextInt(10) != 0) {
            return;
        }
        tell(player);
    }

    /** Tells the player of a structure some way off; false when there is nothing (new) to tell. */
    public static boolean tell(ServerPlayer player) {
        ServerLevel level = player.level();
        PlayerMap map = ServerMaps.map(player);
        String dim = ServerMaps.dimension(player);
        if (level.dimensionType().hasCeiling() || map.rumours.size() >= MAX_RUMOURS) return false;
        var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        List<Holder<Structure>> kinds = registry.get(RUMOURED).map(set -> set.stream().toList()).orElse(List.of());
        if (kinds.isEmpty()) return false;
        var random = player.getRandom();
        for (int attempt = 0; attempt < 3; attempt++) {
            Holder<Structure> kind = kinds.get(random.nextInt(kinds.size()));
            double angle = random.nextDouble() * Math.PI * 2, far = 500 + random.nextInt(700);
            BlockPos from = player.blockPosition().offset((int) (Math.cos(angle) * far), 0, (int) (Math.sin(angle) * far));
            var found = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(kind), from, 4, false);
            if (found == null) continue;
            BlockPos at = found.getFirst();
            ChunkPos chunk = ChunkPos.containing(at);
            if (map.area(dim).chunks.containsKey(ChunkKey.of(chunk.x(), chunk.z()))) continue;
            String key = kind.unwrapKey().map(k -> k.identifier().toString()).orElse("");
            if (!ServerMaps.addRumour(player, structureId(key, chunk), dim, at.getX() + 8, at.getZ() + 8, "structure/" + key, "")) continue;
            player.sendOverlayMessage(Component.translatable("wayfarer_map.rumour." + direction(at.getX() - player.getX(), at.getZ() - player.getZ())));
            return true;
        }
        return false;
    }

    private static String direction(double dx, double dz) {
        String[] names = {"east", "south_east", "south", "south_west", "west", "north_west", "north", "north_east"};
        return names[Math.floorMod(Math.round((float) (Math.atan2(dz, dx) / (Math.PI / 4))), 8)];
    }

    // ---- the last death ----

    /** One death: the place and which death it was, since the same spot can kill twice (a client cannot tell). */
    private static String death(Player player, GlobalPos at) {
        if (!(player instanceof ServerPlayer server)) return at.toString();
        return server.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.DEATHS)) + "|" + at;
    }

    /** Where the player last died in this dimension, until they have been back. */
    public static @Nullable BlockPos grave(Player player, PlayerMap map, String dim) {
        GlobalPos at = player.getLastDeathLocation().orElse(null);
        if (at == null || !at.dimension().identifier().toString().equals(dim) || map.deathSeen.equals(death(player, at))) return null;
        return at.pos();
    }

    // ---- the boat or mount left behind ----

    private static @Nullable String kind(Entity vehicle) {
        String name = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString();
        if (vehicle instanceof AbstractBoat || name.contains("ship") || name.contains("boat") || name.contains("raft")) return "boat";
        return vehicle instanceof LivingEntity ? "mount" : null;
    }

    private static void vehicle(Player player, PlayerMap map, String dim) {
        Entity vehicle = player.getRootVehicle();
        String kind = vehicle == player ? null : kind(vehicle);
        if (kind != null) {
            map.riding = new PlayerMap.Mooring(dim, vehicle.getBlockX(), vehicle.getBlockZ(), kind, vehicle.getUUID());
            if (map.mooring != null) {
                map.mooring = null;
                map.dirty = true;
            }
            return;
        }
        if (map.riding != null) {
            map.mooring = map.riding;
            map.riding = null;
            map.dirty = true;
        }
        PlayerMap.Mooring left = map.mooring;
        if (left == null || !left.dimension().equals(dim)) return;
        Entity entity = player.level().getEntity(left.entity());
        if (entity == null ? near(player, left.x(), left.z(), 24) : !entity.isAlive()) {
            map.mooring = null; // gone: picked up, broken or dead
            map.dirty = true;
        } else if (entity != null && (Math.abs(entity.getBlockX() - left.x()) > 3 || Math.abs(entity.getBlockZ() - left.z()) > 3)) {
            map.mooring = new PlayerMap.Mooring(dim, entity.getBlockX(), entity.getBlockZ(), left.kind(), left.entity());
            map.dirty = true;
        }
    }
}
