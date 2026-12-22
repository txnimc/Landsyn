package ol1v3.landsyn.server;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelResource;
import ol1v3.landsyn.MapConfig;
import ol1v3.landsyn.Landsyn;
import ol1v3.landsyn.api.MapRegion;
import ol1v3.landsyn.api.RegionSource;
import ol1v3.landsyn.api.LandsynApi;
import ol1v3.landsyn.data.ChunkKey;
import ol1v3.landsyn.data.ChunkSummary;
import ol1v3.landsyn.data.ExploredArea;
import ol1v3.landsyn.data.Landmark;
import ol1v3.landsyn.data.Rumour;
import ol1v3.landsyn.data.Stroke;
import ol1v3.landsyn.net.MapPayload;
import ol1v3.landsyn.net.Messages;
import ol1v3.landsyn.net.Msg;

/**
 * The server half: explores around each player, keeps every player's map in {@code <world>/landsyn/}, and
 * keeps the clients that have the mod up to date. Everything runs on the server thread.
 */
public final class ServerMaps {
    private static final int SAMPLE_INTERVAL = 10;

    private static final Map<UUID, PlayerMap> MAPS = new HashMap<>();
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static MinecraftServer server;
    private static int tick;

    /** One connected player with the mod on their client. */
    private static final class Session {
        String dimension;
        final LongArrayFIFOQueue outgoing = new LongArrayFIFOQueue();
        final LongArrayFIFOQueue glimpses = new LongArrayFIFOQueue();
        Outskirts.Surroundings surroundings = new Outskirts.Surroundings();
        String lastMarkers = "";
        int lastRegions;
        boolean visibleSent;
        /** Taking over the map the client kept itself: how many places came, and whether it is over. */
        int carried;
        boolean carryOver;
    }

    /** The most places a client's own map may bring along. */
    private static final int MOST_CARRIED = 2_000_000;

    private ServerMaps() {
    }

    // ---- lifecycle ----

    public static void onServerStarted(MinecraftServer s) {
        server = s;
        ol1v3.landsyn.Migration.folder(s.getWorldPath(LevelResource.ROOT));
        MAPS.clear();
        SESSIONS.clear();
        CartographyTables.clear();
    }

    public static void onServerStopped() {
        saveAll();
        MAPS.clear();
        SESSIONS.clear();
        CartographyTables.clear();
        MapAll.stop();
        server = null;
    }

    public static void onJoin(ServerPlayer player) {
        PlayerMap map = map(player);
        if (map.setAside != null) {
            player.sendSystemMessage(Component.translatableWithFallback("landsyn.set_aside",
                "Your map file could not be read (made by a newer Landsýn, or damaged), so it was put aside as %s and a new map started.",
                map.setAside.getFileName().toString()));
            map.setAside = null;
        }
    }

    public static void onLeave(ServerPlayer player) {
        PlayerMap map = MAPS.remove(player.getUUID());
        if (map != null) save(player.getUUID(), map);
        Session session = SESSIONS.remove(player.getUUID());
        if (session != null) session.surroundings.drop();
    }

    public static Path dataDir() {
        return server.getWorldPath(LevelResource.ROOT).resolve(Landsyn.MOD_ID);
    }

    public static PlayerMap map(ServerPlayer player) {
        return MAPS.computeIfAbsent(player.getUUID(), id -> PlayerMap.load(file(id)));
    }

    // ---- ticking ----

    public static void tick(MinecraftServer s) {
        if (server != s) server = s;
        tick++;
        MapAll.tick();
        for (ServerPlayer player : s.getPlayerList().getPlayers()) {
            if ((tick + player.getId()) % SAMPLE_INTERVAL == 0) {
                explore(player);
                Discoveries.tick(player, map(player), dimension(player));
                int view = Math.min(player.requestedViewDistance(), s.getPlayerList().getViewDistance());
                Glimpses.look(player, map(player), dimension(player), view, key -> glimpsed(player, key));
            }
            Session session = SESSIONS.get(player.getUUID());
            if (session == null) continue;
            String dim = dimension(player);
            if (!dim.equals(session.dimension)) startSync(player, session);
            flush(player, session);
            if ((tick + player.getId()) % SAMPLE_INTERVAL == 5) flushSurroundings(player, session);
            if ((tick + player.getId()) % 40 == 0) sendMarkersIfChanged(player, session);
            if ((tick + player.getId()) % 40 == 20) sendRegionsIfChanged(player, session);
        }
        if (tick % 20 == 0) sendPlayerPositions(s);
        if (tick % (20 * 60 * 5) == 0) saveAll();
    }

    private static void explore(ServerPlayer player) {
        if (player.isSpectator()) return;
        ServerLevel level = player.level();
        PlayerMap map = map(player);
        String dim = dimension(player);
        Session session = SESSIONS.get(player.getUUID());
        Session synced = session != null && dim.equals(session.dimension) ? session : null;
        boolean sailing = player.getVehicle() instanceof AbstractBoat;
        Explorer.explore(level, map, dim, player.getBlockX(), player.getBlockZ(), sailing ? MapConfig.revealRadiusSailing : MapConfig.revealRadius, 48, (key, isNew) -> {
            if (synced == null) return;
            synced.outgoing.enqueue(key);
            if (isNew && Layers.count(level) == 1) synced.surroundings.explored(map.area(dim), ChunkKey.x(key), ChunkKey.z(key));
        });
    }

    /** Puts a chunk and its structures on everyone's map at once (see {@link MapAll}). */
    static void learnAll(ServerLevel level, String dim, LevelChunk chunk, List<Landmark> structures) {
        int x = chunk.getPos().x(), z = chunk.getPos().z();
        ChunkSummary[] sheets = ChunkSampler.sheets(level, chunk);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            PlayerMap map = map(player);
            ExploredArea area = map.area(Layers.key(dim, 0, sheets.length));
            Portals.look(map, dim, chunk);
            for (Landmark landmark : structures) {
                map.rumours.removeIf(r -> r.id().equals(landmark.id()));
                if (map.landmarks.stream().noneMatch(l -> l.id().equals(landmark.id()))) map.landmarks.add(landmark);
            }
            boolean known = area.get(x, z) != null;
            map.dirty = true;
            if (!Layers.put(map, dim, x, z, sheets)) continue;
            long key = ChunkKey.of(x, z);
            map.glimpses(dim).remove(key);
            Session session = SESSIONS.get(player.getUUID());
            if (session == null || !dim.equals(session.dimension)) continue;
            session.outgoing.enqueue(key);
            if (!known && sheets.length == 1) session.surroundings.explored(area, x, z);
        }
    }

    // ---- syncing ----

    public static void onHello(ServerPlayer player, int protocol) {
        if (protocol != Msg.PROTOCOL) {
            // the client keeps its own map meanwhile, as on a server without the mod
            Landsyn.LOG.info("{} has another map protocol ({} here, {} there): not syncing", player.getName().getString(), Msg.PROTOCOL, protocol);
            player.sendSystemMessage(Component.translatableWithFallback(protocol < Msg.PROTOCOL ? "landsyn.version.older" : "landsyn.version.newer",
                protocol < Msg.PROTOCOL
                    ? "This server has a newer Landsýn than yours. Your map is kept on your side until you update."
                    : "This server has an older Landsýn than yours. Your map is kept on your side until the server updates."));
            return;
        }
        Session session = new Session();
        SESSIONS.put(player.getUUID(), session);
        send(player, Messages.hello(MapConfig.allowSharingPosition, MapConfig.rules));
        startSync(player, session);
    }

    private static void startSync(ServerPlayer player, Session session) {
        String dim = dimension(player);
        session.dimension = dim;
        session.outgoing.clear();
        session.glimpses.clear();
        session.lastMarkers = "";
        session.lastRegions = 0;
        session.surroundings.drop();
        session.surroundings = new Outskirts.Surroundings();
        PlayerMap map = map(player);
        int layers = Layers.count(player.level());
        send(player, Messages.reset(dim, true, player.level().getMinY()));
        for (long key : map.area(Layers.key(dim, 0, layers)).chunks.keySet()) session.outgoing.enqueue(key);
        for (long key : map.glimpses(dim).keySet()) session.glimpses.enqueue(key);
        if (layers == 1) session.surroundings.scan(map.area(dim), player.getBlockX() >> 4, player.getBlockZ() >> 4);
        sendPins(player);
        for (MapPayload part : Messages.ink(map.ink(dim), true)) send(player, part);
        sendSettings(player);
        sendMarkersIfChanged(player, session);
    }

    private static void glimpsed(ServerPlayer player, long key) {
        Session session = SESSIONS.get(player.getUUID());
        if (session != null && dimension(player).equals(session.dimension)) session.glimpses.enqueue(key);
    }

    private static void flushGlimpses(ServerPlayer player, Session session) {
        if (session.glimpses.isEmpty()) return;
        Long2IntOpenHashMap seen = map(player).glimpses(session.dimension);
        List<Long> keys = new ArrayList<>();
        while (!session.glimpses.isEmpty() && keys.size() < 20000) {
            long key = session.glimpses.dequeueLong();
            if (seen.containsKey(key)) keys.add(key);
        }
        send(player, Msg.build(Msg.S_GLIMPSES, out -> {
            out.writeInt(keys.size());
            for (long key : keys) {
                out.writeLong(key);
                out.writeInt(seen.get(key));
            }
        }));
    }

    private static void flushSurroundings(ServerPlayer player, Session session) {
        Outskirts.Surroundings around = session.surroundings;
        var fresh = around.work(player.level(), map(player).area(session.dimension));
        if (fresh.isEmpty()) return;
        send(player, Msg.build(Msg.S_OUTSKIRTS, out -> {
            out.writeInt(fresh.size());
            for (long key : fresh) {
                out.writeLong(key);
                out.writeInt(around.heights.get(key));
            }
        }));
    }

    private static void flush(ServerPlayer player, Session session) {
        flushGlimpses(player, session);
        if (session.outgoing.isEmpty()) return;
        List<Long> keys = new ArrayList<>();
        while (!session.outgoing.isEmpty() && keys.size() < Messages.CHUNKS_PER_PACKET) keys.add(session.outgoing.dequeueLong());
        int layers = Layers.count(player.level());
        for (int i = 0; i < layers; i++) send(player, Messages.chunks(map(player).area(Layers.key(session.dimension, i, layers)), i, keys));
    }

    public static void sendPins(ServerPlayer player) {
        if (!SESSIONS.containsKey(player.getUUID())) return;
        send(player, Messages.pins(map(player).pins(dimension(player)), map(player).trackedPin));
    }

    public static void sendSettings(ServerPlayer player) {
        if (!SESSIONS.containsKey(player.getUUID())) return;
        boolean visible = map(player).visibleToOthers;
        send(player, Msg.build(Msg.S_SETTINGS, out -> out.writeBoolean(visible)));
    }

    /** The bed or respawn anchor and the landmarks of this dimension, sent again whenever they change. */
    private static void sendMarkersIfChanged(ServerPlayer player, Session session) {
        String dim = dimension(player);
        BlockPos home = null;
        //? if >=1.21.9 {
        ServerPlayer.RespawnConfig respawn = player.getRespawnConfig();
        if (respawn != null && respawn.respawnData().globalPos().dimension().equals(player.level().dimension()))
            home = respawn.respawnData().globalPos().pos();
        //?} else {
        /*if (player.getRespawnPosition() != null && player.getRespawnDimension().equals(player.level().dimension()))
            home = player.getRespawnPosition();
        *///?}
        List<Landmark> landmarks = new ArrayList<>();
        for (Landmark landmark : map(player).landmarks) if (landmark.dimension().equals(dim)) landmarks.add(landmark);
        List<Landmark> rumours = new ArrayList<>();
        for (Rumour rumour : map(player).rumours) if (rumour.dimension().equals(dim)) rumours.add(rumour.sketch());
        BlockPos grave = Discoveries.grave(player, map(player), dim);
        PlayerMap.Mooring left = map(player).mooring;
        PlayerMap.Mooring mooring = left != null && left.dimension().equals(dim) ? left : null;
        String signature = home + "|" + landmarks + "|" + rumours + "|" + grave + "|" + mooring;
        if (signature.equals(session.lastMarkers)) return;
        session.lastMarkers = signature;
        send(player, Messages.markers(home, landmarks, rumours, grave, mooring));
    }

    /** What other mods show on the map. */
    private static void sendRegionsIfChanged(ServerPlayer player, Session session) {
        List<MapRegion> regions = new ArrayList<>();
        for (RegionSource source : LandsynApi.regionSources()) {
            try {
                regions.addAll(source.regions(player, player.level()));
            } catch (Exception e) {
                Landsyn.LOG.error("{} could not name its regions", source.getClass().getName(), e);
            }
        }
        int look = 0;
        for (MapRegion region : regions) look = look * 31 + region.look();
        if (look == session.lastRegions) return;
        session.lastRegions = look;
        for (MapPayload part : Messages.regions(regions)) send(player, part);
    }

    private static void sendPlayerPositions(MinecraftServer s) {
        if (SESSIONS.isEmpty()) return;
        List<ServerPlayer> players = s.getPlayerList().getPlayers();
        for (ServerPlayer viewer : players) {
            Session session = SESSIONS.get(viewer.getUUID());
            if (session == null) continue;
            List<ServerPlayer> shown = new ArrayList<>();
            if (MapConfig.allowSharingPosition) {
                for (ServerPlayer other : players) {
                    if (other == viewer || other.isSpectator() || other.level() != viewer.level()) continue;
                    if (map(other).visibleToOthers) shown.add(other);
                }
            }
            if (shown.isEmpty() && !session.visibleSent) continue;
            session.visibleSent = !shown.isEmpty();
            send(viewer, Msg.build(Msg.S_PLAYERS, out -> {
                out.writeInt(shown.size());
                for (ServerPlayer other : shown) {
                    out.writeUTF(other.getGameProfile().name());
                    out.writeFloat((float) other.getX());
                    out.writeFloat((float) other.getZ());
                    out.writeFloat(other.getYRot());
                }
            }));
        }
    }

    // ---- client requests ----

    public static void onAddPin(ServerPlayer player, int x, int z, int type, String label) {
        if (map(player).addPin(dimension(player), x, z, type, label)) sendPins(player);
    }

    public static void onRemovePin(ServerPlayer player, int id) {
        if (map(player).removePin(dimension(player), id)) sendPins(player);
    }

    public static void onCrossPin(ServerPlayer player, int id) {
        if (map(player).crossPin(dimension(player), id)) sendPins(player);
    }

    public static void onEditPin(ServerPlayer player, int id, int x, int z, String label) {
        if (map(player).editPin(dimension(player), id, x, z, label)) sendPins(player);
    }

    public static void onTrackPin(ServerPlayer player, int id) {
        if (map(player).trackPin(id)) sendPins(player);
    }

    public static void onDraw(ServerPlayer player, Stroke line) {
        Stroke kept = !MapConfig.rules.drawing() ? null : map(player).draw(dimension(player), line);
        // none: the client takes back what it drew ahead of the answer
        for (MapPayload part : Messages.ink(kept == null ? List.of() : List.of(kept), false)) send(player, part);
    }

    /** From the map, in creative or spectator mode: onto the ground there, in that layer under a roof. */
    public static void onTeleport(ServerPlayer player, int x, int z, int layer) {
        if (!player.isCreative() && !player.isSpectator() || Math.abs(x) > 29_999_000 || Math.abs(z) > 29_999_000) return;
        ServerLevel level = player.level();
        LevelChunk chunk = level.getChunk(x >> 4, z >> 4);
        int y;
        if (Layers.count(level) == 1) {
            y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1;
            // nothing there to stand on (the void between the End's islands): no teleport
            if (y <= level.getMinY() + 1) return;
        } else {
            y = Integer.MIN_VALUE;
            int from = Math.min(layer, Layers.MOST - 1);
            // the layer looked at first, then the ones below, then above
            for (int tries = 0; tries < Layers.MOST && y == Integer.MIN_VALUE; tries++) {
                int at = tries <= from ? from - tries : tries;
                y = standing(level, chunk, x, z, Layers.bottom(level, at), Layers.bottom(level, at + 1));
            }
            if (y == Integer.MIN_VALUE) return;
        }
        player.teleportTo(level, x + 0.5, y, z + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
    }

    /** The highest spot between those heights with room to stand and no lava underfoot, or MIN_VALUE. */
    private static int standing(ServerLevel level, LevelChunk chunk, int x, int z, int low, int high) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = Math.min(high, Layers.roof(level)) - 2; y > Math.max(low, level.getMinY()); y--) {
            if (!chunk.getBlockState(pos.set(x, y, z)).isAir() || !chunk.getBlockState(pos.set(x, y + 1, z)).isAir()) continue;
            var ground = chunk.getBlockState(pos.set(x, y - 1, z));
            if (ground.isFaceSturdy(level, pos, net.minecraft.core.Direction.UP) && ground.getFluidState().isEmpty()) return y;
        }
        return Integer.MIN_VALUE;
    }

    public static void onErase(ServerPlayer player, int id) {
        map(player).erase(dimension(player), id);
    }

    /** A ripple on the map of everyone in this dimension who shares their position, when the sender does too. */
    public static void onPing(ServerPlayer player, float x, float z) {
        if (!Float.isFinite(x) || !Float.isFinite(z)) return;
        PlayerMap map = map(player);
        if (tick - map.lastPing < 8) return;
        map.lastPing = tick;
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (!SESSIONS.containsKey(other.getUUID()) || other.level() != player.level()) continue;
            if (other != player && !(MapConfig.allowSharingPosition && map.visibleToOthers && map(other).visibleToOthers)) continue;
            send(other, Msg.build(Msg.S_PING, out -> {
                out.writeUTF(player.getGameProfile().name());
                out.writeFloat(x);
                out.writeFloat(z);
            }));
        }
    }

    /** A part of the map this client kept itself before the server had the mod (see {@link Messages#carry}). */
    public static void onCarry(ServerPlayer player, java.io.DataInputStream in) throws java.io.IOException {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || session.carryOver) return;
        PlayerMap map = map(player);
        int part = in.readUnsignedByte();
        if (part == Msg.CARRY_DONE) {
            session.carryOver = true;
            Landsyn.LOG.info("{} brought their own map of this server along: {} places", player.getName().getString(), session.carried);
            if (session.carried > 0) {
                player.sendSystemMessage(Component.translatableWithFallback("landsyn.carried",
                    "The map you kept of this world is now on the server: %s places.", session.carried));
                startSync(player, session);
            }
            return;
        }
        String key = in.readUTF();
        if (!knownArea(key)) return;
        String dim = Layers.dimensionOf(key);
        switch (part) {
            case Msg.CARRY_LAND -> {
                int paletteSize = in.readUnsignedShort();
                String[] palette = new String[paletteSize];
                for (int i = 0; i < paletteSize; i++) palette[i] = in.readUTF();
                int count = in.readInt();
                ExploredArea area = map.area(key);
                for (int i = 0; i < count && session.carried < MOST_CARRIED; i++) {
                    int x = in.readInt(), z = in.readInt();
                    String biome = palette[in.readUnsignedShort()];
                    byte[] data = new byte[ChunkSummary.SIZE];
                    in.readFully(data);
                    // what the server saw itself is newer
                    if (area.chunks.putIfAbsent(ChunkKey.of(x, z), new ChunkSummary(biome, data)) == null) session.carried++;
                }
                map.dirty = true;
            }
            case Msg.CARRY_PINS -> {
                int count = in.readInt();
                for (int i = 0; i < count; i++) {
                    var pin = ol1v3.landsyn.data.Pin.read(in);
                    boolean there = map.pins(dim).stream().anyMatch(p -> p.x() == pin.x() && p.z() == pin.z() && p.label().equals(pin.label()));
                    if (!there && map.addPin(dim, pin.x(), pin.z(), pin.type(), pin.label()) && pin.crossed())
                        map.crossPin(dim, map.pins(dim).get(map.pins(dim).size() - 1).id());
                }
            }
            case Msg.CARRY_INK -> {
                int count = in.readInt();
                for (int i = 0; i < count; i++) map.draw(dim, Stroke.read(in));
            }
            default -> {
            }
        }
    }

    /** A sheet of a dimension this server has: {@code <dimension>} or {@code <dimension>#<sheet>}. */
    private static boolean knownArea(String key) {
        String dim = Layers.dimensionOf(key);
        for (ServerLevel level : server.getAllLevels()) {
            if (!level.dimension().identifier().toString().equals(dim)) continue;
            int count = Layers.count(level);
            for (int i = 0; i < count; i++) if (key.equals(Layers.key(dim, i, count))) return true;
        }
        return false;
    }

    public static void onSetVisible(ServerPlayer player, boolean visible) {
        PlayerMap map = map(player);
        map.visibleToOthers = visible;
        map.dirty = true;
        sendSettings(player);
    }

    // ---- landmarks (the API) ----

    public static void reveal(ServerPlayer player, Landmark landmark) {
        map(player).reveal(landmark);
    }

    public static void forget(ServerPlayer player, String id) {
        PlayerMap map = map(player);
        if (map.landmarks.removeIf(l -> l.id().equals(id))) map.dirty = true;
    }

    /** Adds a rumour unless the player already knows the place; the sketch is drawn 40 to 110 blocks off. */
    public static boolean addRumour(ServerPlayer player, String id, String dimension, int x, int z, String icon, String label) {
        PlayerMap map = map(player);
        var random = player.getRandom();
        double angle = random.nextDouble() * Math.PI * 2, off = 40 + random.nextDouble() * 70;
        return map.addRumour(id, dimension, x, z, x + (int) (Math.cos(angle) * off), z + (int) (Math.sin(angle) * off), icon, label);
    }

    public static void forgetRumour(ServerPlayer player, String id) {
        PlayerMap map = map(player);
        if (map.rumours.removeIf(r -> r.id().equals(id))) map.dirty = true;
    }

    // ---- cartography tables ----

    public static void useTable(ServerPlayer player, ServerLevel level, BlockPos pos) {
        PlayerMap map = map(player);
        Map<String, ExploredArea> table = CartographyTables.get(level, pos);
        int given = 0, learned = 0;
        Set<String> dims = new HashSet<>(map.areas.keySet());
        dims.addAll(table.keySet());
        for (String dim : dims) {
            ExploredArea mine = map.area(dim);
            ExploredArea theirs = table.computeIfAbsent(dim, d -> new ExploredArea());
            int toTable = theirs.mergeFrom(mine), toMe = mine.mergeFrom(theirs);
            // the sheets of one place count once
            if (!dim.endsWith("#1") && !dim.endsWith("#2")) {
                given += toTable;
                learned += toMe;
            }
            map.glimpses(dim).keySet().removeIf(key -> mine.chunks.containsKey(key));
        }
        map.dirty = true;
        CartographyTables.markDirty(level, pos);
        Session session = SESSIONS.get(player.getUUID());
        if (session != null && learned > 0) startSync(player, session);
        Component message;
        if (given == 0 && learned == 0) message = Component.translatable("landsyn.table.nothing");
        else message = Component.translatable("landsyn.table.merged", given, learned);
        player.sendOverlayMessage(message);
    }

    // ---- saving ----

    public static void saveAll() {
        if (server == null) return;
        for (Map.Entry<UUID, PlayerMap> e : MAPS.entrySet()) if (e.getValue().dirty) save(e.getKey(), e.getValue());
        CartographyTables.saveAll();
    }

    private static Path file(UUID id) {
        return dataDir().resolve("players").resolve(id + ".dat");
    }

    private static void save(UUID id, PlayerMap map) {
        if (server != null) map.save(file(id), false);
    }

    // ---- helpers ----

    public static String dimension(ServerPlayer player) {
        return player.level().dimension().identifier().toString();
    }

    public static void send(ServerPlayer player, MapPayload payload) {
        if (ol1v3.landsyn.platform.Platform.get().mapChannelOpen(player.connection))
            player.connection.send(ol1v3.landsyn.net.Packets.toClient(payload));
    }
}
