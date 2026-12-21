package ol1v3.wayfarermap.client;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.io.DataInputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import ol1v3.wayfarermap.MapConfig;
import ol1v3.wayfarermap.WayfarerMap;
import ol1v3.wayfarermap.data.ChunkKey;
import ol1v3.wayfarermap.data.ChunkSummary;
import ol1v3.wayfarermap.data.Landmark;
import ol1v3.wayfarermap.data.Rumour;
import ol1v3.wayfarermap.data.Stroke;
import ol1v3.wayfarermap.net.MapPayload;
import ol1v3.wayfarermap.net.Messages;
import ol1v3.wayfarermap.net.Msg;
import ol1v3.wayfarermap.server.ChunkSampler;
import ol1v3.wayfarermap.server.Discoveries;
import ol1v3.wayfarermap.server.Explorer;
import ol1v3.wayfarermap.server.Glimpses;
import ol1v3.wayfarermap.server.Layers;
import ol1v3.wayfarermap.server.Outskirts;
import ol1v3.wayfarermap.server.PlayerMap;
import org.jspecify.annotations.Nullable;

/**
 * Keeps the map on the client where the server does not have this mod: the same map, drawn from the chunks the
 * client is sent anyway, and saved in {@code wayfarer_map/<server>/} in the game's folder. It answers the map screen
 * with the same messages a server would. What only a server knows (structures, rumours from traders, other players)
 * is missing.
 */
public final class LocalMap {
    /** How long the server gets to say that it keeps the map. */
    private static final int WAIT = 50;
    private static final int INTERVAL = 10, BUDGET = 12, SAVE_TICKS = 20 * 60 * 2;

    private static int waited = -1, ticks;
    private static @Nullable PlayerMap map;
    private static @Nullable Path file;
    private static String dim = "", lastMarkers = "";
    private static final LongArrayFIFOQueue OUTGOING = new LongArrayFIFOQueue();
    private static Outskirts.Surroundings surroundings = new Outskirts.Surroundings();
    /** The map kept here before the server had the mod, on its way there; and the note that says it went. */
    private static final java.util.ArrayDeque<MapPayload> CARRYING = new java.util.ArrayDeque<>();
    private static int carryIn = -1;
    private static @Nullable Path carriedNote;

    private LocalMap() {
    }

    public static boolean running() {
        return map != null;
    }

    static void waitForServer() {
        waited = 0;
    }

    static void stop() {
        CARRYING.clear();
        carryIn = -1;
        carriedNote = null;
        save(false);
        surroundings.drop();
        map = null;
        file = null;
        dim = "";
        waited = -1;
    }

    public static void save(boolean background) {
        if (map != null && file != null && map.dirty) map.save(file, background);
    }

    public static @Nullable Path file() {
        return file;
    }

    static void tick(Minecraft minecraft) {
        Player player = minecraft.player;
        if (player == null || minecraft.level == null) return;
        if (ClientMap.serverHasMod) {
            carry(minecraft, minecraft.level);
            return;
        }
        if (map == null) {
            if (waited < 0 || ++waited < WAIT) return;
            waited = -1;
            WayfarerMap.LOG.info("The server keeps no map: keeping it here");
            open(minecraft, minecraft.level);
        }
        ticks++;
        String now = minecraft.level.dimension().identifier().toString();
        if (!now.equals(dim)) enter(player, minecraft.level, now);
        if (ticks % INTERVAL == 0) look(minecraft, player, minecraft.level);
        if (ticks % INTERVAL == 5) surroundings(minecraft.level);
        if (!OUTGOING.isEmpty()) {
            List<Long> keys = new ArrayList<>();
            while (!OUTGOING.isEmpty() && keys.size() < Messages.CHUNKS_PER_PACKET) keys.add(OUTGOING.dequeueLong());
            int layers = Layers.count(minecraft.level);
            for (int i = 0; i < layers; i++) ClientMap.handle(Messages.chunks(map.area(Layers.key(dim, i, layers)), i, keys));
        }
        if (ticks % SAVE_TICKS == 0) save(true);
    }

    /** The server has the mod: once the land around has come in, the map kept here goes there, once. */
    static void carryLater() {
        CARRYING.clear();
        carryIn = WAIT;
    }

    private static void carry(Minecraft minecraft, Level level) {
        if (carryIn > 0 && --carryIn == 0) {
            carryIn = -1;
            if (!minecraft.isLocalServer()) pack(minecraft, level);
        }
        for (int i = 0; i < 2 && !CARRYING.isEmpty(); i++) {
            ClientMap.send(CARRYING.poll());
            if (CARRYING.isEmpty() && carriedNote != null) {
                try {
                    Files.writeString(carriedNote, "Given to the server " + java.time.LocalDateTime.now() + "\n");
                } catch (Exception e) {
                    WayfarerMap.LOG.warn("Could not note that {} went to the server", carriedNote, e);
                }
                carriedNote = null;
            }
        }
    }

    private static void pack(Minecraft minecraft, Level level) {
        Path folder = folder(minecraft), own = spawnFile(folder, level), found = null;
        PlayerMap kept = null;
        try {
            if (Files.isRegularFile(own)) {
                found = own;
                kept = PlayerMap.load(own);
            } else if (Files.isDirectory(folder)) {
                try (DirectoryStream<Path> others = Files.newDirectoryStream(folder, "*.dat")) {
                    for (Path other : others) {
                        PlayerMap known = PlayerMap.load(other);
                        if (!sameLand(minecraft.player, level, known)) continue;
                        found = other;
                        kept = known;
                        break;
                    }
                }
            }
        } catch (Exception e) {
            WayfarerMap.LOG.warn("Could not look through the maps kept of {}", folder, e);
        }
        if (found == null) return;
        Path note = found.resolveSibling(found.getFileName() + ".carried");
        if (Files.exists(note)) return;
        WayfarerMap.LOG.info("The server keeps the map now: giving it the map kept here ({})", found);
        CARRYING.addAll(Messages.carry(kept));
        carriedNote = note;
    }

    private static Path folder(Minecraft minecraft) {
        var server = minecraft.getCurrentServer();
        String name = server == null ? "unknown" : server.ip.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9.\\-]", "_").replaceAll("^\\.+", "_");
        return minecraft.gameDirectory.toPath().resolve(WayfarerMap.MOD_ID).resolve(name);
    }

    private static Path spawnFile(Path folder, Level level) {
        BlockPos spawn = level.getRespawnData().pos();
        return folder.resolve("spawn_" + spawn.getX() + "_" + spawn.getZ() + ".dat");
    }

    /**
     * The map of this world. Behind one address there can be several worlds (a lobby and the world behind it), told
     * apart by their spawn point; when that was moved, the land around the player says which map it is.
     */
    private static void open(Minecraft minecraft, Level level) {
        Path folder = folder(minecraft);
        String name = folder.getFileName().toString();
        file = spawnFile(folder, level);
        dim = "";
        map = null;
        if (!Files.exists(file) && Files.isDirectory(folder)) {
            try (DirectoryStream<Path> others = Files.newDirectoryStream(folder, "*.dat")) {
                for (Path other : others) {
                    PlayerMap known = PlayerMap.load(other);
                    if (!sameLand(minecraft.player, level, known)) continue;
                    map = known;
                    map.dirty = true;
                    Files.move(other, file);
                    break;
                }
            } catch (Exception e) {
                WayfarerMap.LOG.warn("Could not look through the maps of {}", name, e);
            }
        }
        if (map == null) map = PlayerMap.load(file);
    }

    private static boolean sameLand(Player player, Level level, PlayerMap known) {
        var area = known.area(Layers.key(level.dimension().identifier().toString(), 0, Layers.count(level)));
        int same = 0, other = 0;
        for (int dz = -3; dz <= 3; dz++) {
            for (int dx = -3; dx <= 3; dx++) {
                int x = (player.getBlockX() >> 4) + dx, z = (player.getBlockZ() >> 4) + dz;
                ChunkSummary then = area.get(x, z);
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (then == null || chunk == null) continue;
                ChunkSummary now = ChunkSampler.sheets(level, chunk)[0];
                int off = 0;
                for (int i = 0; i < ChunkSummary.HEIGHTS; i++) if (Math.abs((now.data[i] & 0xFF) - (then.data[i] & 0xFF)) > 1) off++;
                if (off <= 4) same++;
                else other++;
            }
        }
        return same >= 4 && same > other * 2;
    }

    private static void enter(Player player, Level level, String now) {
        dim = now;
        lastMarkers = "";
        OUTGOING.clear();
        int layers = Layers.count(level);
        ClientMap.handle(Messages.reset(dim, true, level.getMinY()));
        for (long key : map.area(Layers.key(dim, 0, layers)).chunks.keySet()) OUTGOING.enqueue(key);
        surroundings.drop();
        surroundings = new Outskirts.Surroundings();
        if (layers == 1) surroundings.scan(map.area(dim), player.getBlockX() >> 4, player.getBlockZ() >> 4);
        LongArrayList seen = new LongArrayList(map.glimpses(dim).keySet());
        if (!seen.isEmpty()) ClientMap.handle(glimpses(seen));
        pins();
        for (MapPayload part : Messages.ink(map.ink(dim), true)) ClientMap.handle(part);
    }

    private static MapPayload glimpses(LongArrayList keys) {
        return Msg.build(Msg.S_GLIMPSES, out -> {
            out.writeInt(keys.size());
            for (long key : keys) {
                out.writeLong(key);
                out.writeInt(map.glimpses(dim).get(key));
            }
        });
    }

    private static void pins() {
        ClientMap.handle(Messages.pins(map.pins(dim), map.trackedPin));
    }

    private static void look(Minecraft minecraft, Player player, Level level) {
        if (!player.isSpectator()) {
            int radius = player.getVehicle() instanceof AbstractBoat ? MapConfig.revealRadiusSailing : MapConfig.revealRadius;
            Explorer.explore(level, map, dim, player.getBlockX(), player.getBlockZ(), radius, BUDGET, (key, isNew) -> {
                OUTGOING.enqueue(key);
                if (isNew && Layers.count(level) == 1) surroundings.explored(map.area(dim), ChunkKey.x(key), ChunkKey.z(key));
            });
            LongArrayList seen = new LongArrayList();
            Glimpses.look(player, map, dim, minecraft.options.getEffectiveRenderDistance(), seen::add);
            if (!seen.isEmpty()) ClientMap.handle(glimpses(seen));
        }
        if (player.isAlive()) {
            if (!player.isSpectator()) Discoveries.onTheWay(player, map, dim);
        } else if (!map.deathSeen.isEmpty()) {
            map.deathSeen = ""; // a new grave, perhaps at the same spot
            map.dirty = true;
        }
        player.getSleepingPos().ifPresent(bed -> {
            PlayerMap.Home slept = new PlayerMap.Home(dim, bed.getX(), bed.getZ());
            if (slept.equals(map.home)) return;
            map.home = slept;
            map.dirty = true;
        });
        markers(player);
    }

    private static void markers(Player player) {
        List<Landmark> landmarks = new ArrayList<>(), rumours = new ArrayList<>();
        for (Landmark landmark : map.landmarks) if (landmark.dimension().equals(dim)) landmarks.add(landmark);
        for (Rumour rumour : map.rumours) if (rumour.dimension().equals(dim)) rumours.add(rumour.sketch());
        BlockPos grave = Discoveries.grave(player, map, dim);
        BlockPos home = map.home != null && map.home.dimension().equals(dim) ? new BlockPos(map.home.x(), 0, map.home.z()) : null;
        PlayerMap.Mooring mooring = map.mooring != null && map.mooring.dimension().equals(dim) ? map.mooring : null;
        String signature = home + "|" + landmarks + "|" + rumours + "|" + grave + "|" + mooring;
        if (signature.equals(lastMarkers)) return;
        lastMarkers = signature;
        ClientMap.handle(Messages.markers(home, landmarks, rumours, grave, mooring));
    }

    private static void surroundings(Level level) {
        LongArrayList fresh = surroundings.work(level, map.area(dim));
        if (fresh.isEmpty()) return;
        ClientMap.handle(Msg.build(Msg.S_OUTSKIRTS, out -> {
            out.writeInt(fresh.size());
            for (long key : fresh) {
                out.writeLong(key);
                out.writeInt(surroundings.heights.get(key));
            }
        }));
    }

    /** What the map screen asks of the keeper of the map. */
    static void handle(MapPayload payload) {
        if (map == null) return;
        try {
            DataInputStream in = Msg.read(payload);
            switch (payload.kind()) {
                case Msg.C_ADD_PIN -> map.addPin(dim, in.readInt(), in.readInt(), in.readUnsignedByte(), in.readUTF());
                case Msg.C_REMOVE_PIN -> map.removePin(dim, in.readInt());
                case Msg.C_CROSS_PIN -> map.crossPin(dim, in.readInt());
                case Msg.C_EDIT_PIN -> map.editPin(dim, in.readInt(), in.readInt(), in.readInt(), in.readUTF());
                case Msg.C_TRACK_PIN -> map.trackPin(in.readInt());
                case Msg.C_DRAW -> {
                    Stroke kept = map.draw(dim, Stroke.read(in));
                    for (MapPayload part : Messages.ink(kept == null ? List.of() : List.of(kept), false)) ClientMap.handle(part);
                    return;
                }
                case Msg.C_ERASE -> {
                    map.erase(dim, in.readInt());
                    return;
                }
                default -> {
                    return;
                }
            }
            pins();
        } catch (Exception e) {
            WayfarerMap.LOG.warn("Could not change the map", e);
        }
    }
}
