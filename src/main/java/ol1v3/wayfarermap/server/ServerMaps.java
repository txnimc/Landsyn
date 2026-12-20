package ol1v3.wayfarermap.server;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelResource;
import ol1v3.wayfarermap.MapConfig;
import ol1v3.wayfarermap.WayfarerMap;
import ol1v3.wayfarermap.data.ChunkKey;
import ol1v3.wayfarermap.data.ChunkSummary;
import ol1v3.wayfarermap.data.ExploredArea;
import ol1v3.wayfarermap.data.Landmark;
import ol1v3.wayfarermap.data.Rumour;
import ol1v3.wayfarermap.net.MapPayload;
import ol1v3.wayfarermap.net.Messages;
import ol1v3.wayfarermap.net.Msg;

/**
 * The server half: explores around each player, keeps every player's map in {@code <world>/wayfarer_map/}, and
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
        boolean visibleSent;
    }

    private ServerMaps() {
    }

    // ---- lifecycle ----

    public static void onServerStarted(MinecraftServer s) {
        server = s;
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
        map(player);
    }

    public static void onLeave(ServerPlayer player) {
        PlayerMap map = MAPS.remove(player.getUUID());
        if (map != null) save(player.getUUID(), map);
        Session session = SESSIONS.remove(player.getUUID());
        if (session != null) session.surroundings.drop();
    }

    public static Path dataDir() {
        return server.getWorldPath(LevelResource.ROOT).resolve(WayfarerMap.MOD_ID);
    }

    public static PlayerMap map(ServerPlayer player) {
        return MAPS.computeIfAbsent(player.getUUID(), ServerMaps::load);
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
                Glimpses.look(player, map(player), dimension(player));
            }
            Session session = SESSIONS.get(player.getUUID());
            if (session == null) continue;
            String dim = dimension(player);
            if (!dim.equals(session.dimension)) startSync(player, session);
            flush(player, session);
            if ((tick + player.getId()) % SAMPLE_INTERVAL == 5) flushSurroundings(player, session);
            if ((tick + player.getId()) % 40 == 0) sendMarkersIfChanged(player, session);
        }
        if (tick % 20 == 0) sendPlayerPositions(s);
        if (tick % (20 * 60 * 5) == 0) saveAll();
    }

    private static void explore(ServerPlayer player) {
        if (player.isSpectator()) return;
        ServerLevel level = player.level();
        if (level.dimensionType().hasCeiling()) return;
        PlayerMap map = map(player);
        String dim = dimension(player);
        Session session = SESSIONS.get(player.getUUID());
        Session synced = session != null && dim.equals(session.dimension) ? session : null;
        boolean sailing = player.getVehicle() instanceof AbstractBoat;
        Explorer.explore(level, map, dim, player.getBlockX(), player.getBlockZ(), sailing ? MapConfig.revealRadiusSailing : MapConfig.revealRadius, (key, isNew) -> {
            if (synced == null) return;
            synced.outgoing.enqueue(key);
            if (isNew) synced.surroundings.explored(map.area(dim), ChunkKey.x(key), ChunkKey.z(key));
        });
    }

    /** Puts a chunk and its structures on everyone's map at once (see {@link MapAll}). */
    static void learnAll(ServerLevel level, String dim, LevelChunk chunk, List<Landmark> structures) {
        if (level.dimensionType().hasCeiling()) return;
        int x = chunk.getPos().x(), z = chunk.getPos().z();
        ChunkSummary summary = ChunkSampler.sample(level, chunk);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            PlayerMap map = map(player);
            ExploredArea area = map.area(dim);
            Portals.look(map, dim, chunk);
            for (Landmark landmark : structures) {
                map.rumours.removeIf(r -> r.id().equals(landmark.id()));
                if (map.landmarks.stream().noneMatch(l -> l.id().equals(landmark.id()))) map.landmarks.add(landmark);
            }
            boolean known = area.get(x, z) != null;
            map.dirty = true;
            if (!area.put(x, z, summary)) continue;
            long key = ChunkKey.of(x, z);
            map.glimpses(dim).remove(key);
            Session session = SESSIONS.get(player.getUUID());
            if (session == null || !dim.equals(session.dimension)) continue;
            session.outgoing.enqueue(key);
            if (!known) session.surroundings.explored(area, x, z);
        }
    }

    // ---- syncing ----

    public static void onHello(ServerPlayer player, int protocol) {
        if (protocol != Msg.PROTOCOL) {
            WayfarerMap.LOG.info("{} has another map protocol ({} here, {} there): not syncing", player.getName().getString(), Msg.PROTOCOL, protocol);
            return;
        }
        Session session = new Session();
        SESSIONS.put(player.getUUID(), session);
        send(player, Messages.hello(MapConfig.allowSharingPosition));
        startSync(player, session);
    }

    private static void startSync(ServerPlayer player, Session session) {
        String dim = dimension(player);
        session.dimension = dim;
        session.outgoing.clear();
        session.glimpses.clear();
        session.lastMarkers = "";
        session.surroundings.drop();
        session.surroundings = new Outskirts.Surroundings();
        PlayerMap map = map(player);
        boolean mappable = !player.level().dimensionType().hasCeiling();
        send(player, Messages.reset(dim, mappable, player.level().getMinY()));
        for (long key : map.area(dim).chunks.keySet()) session.outgoing.enqueue(key);
        for (long key : map.glimpses(dim).keySet()) session.glimpses.enqueue(key);
        if (mappable) session.surroundings.scan(map.area(dim), player.getBlockX() >> 4, player.getBlockZ() >> 4);
        sendPins(player);
        sendSettings(player);
        sendMarkersIfChanged(player, session);
    }

    static void glimpsed(ServerPlayer player, String dim, long key) {
        Session session = SESSIONS.get(player.getUUID());
        if (session != null && dim.equals(session.dimension)) session.glimpses.enqueue(key);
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
        var fresh = around.work(player, map(player).area(session.dimension));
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
        ExploredArea area = map(player).area(session.dimension);
        List<Long> keys = new ArrayList<>();
        while (!session.outgoing.isEmpty() && keys.size() < Messages.CHUNKS_PER_PACKET) keys.add(session.outgoing.dequeueLong());
        send(player, Messages.chunks(area, keys));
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
        ServerPlayer.RespawnConfig respawn = player.getRespawnConfig();
        BlockPos home = null;
        if (respawn != null && respawn.respawnData().globalPos().dimension().equals(player.level().dimension()))
            home = respawn.respawnData().globalPos().pos();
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

    public static void onSetVisible(ServerPlayer player, boolean visible) {
        PlayerMap map = map(player);
        map.visibleToOthers = visible;
        map.dirty = true;
        sendSettings(player);
    }

    // ---- landmarks (the API) ----

    public static void reveal(ServerPlayer player, Landmark landmark) {
        PlayerMap map = map(player);
        map.landmarks.removeIf(l -> l.id().equals(landmark.id()));
        map.landmarks.add(landmark);
        map.dirty = true;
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
            given += theirs.mergeFrom(mine);
            learned += mine.mergeFrom(theirs);
            map.glimpses(dim).keySet().removeIf(key -> mine.chunks.containsKey(key));
        }
        map.dirty = true;
        CartographyTables.markDirty(level, pos);
        Session session = SESSIONS.get(player.getUUID());
        if (session != null && learned > 0) startSync(player, session);
        Component message;
        if (given == 0 && learned == 0) message = Component.translatable("wayfarer_map.table.nothing");
        else message = Component.translatable("wayfarer_map.table.merged", given, learned);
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

    private static PlayerMap load(UUID id) {
        Path file = file(id);
        if (!Files.isRegularFile(file)) return new PlayerMap();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            return PlayerMap.read(in);
        } catch (Exception e) {
            WayfarerMap.LOG.error("Could not read the map of {}: starting a new one (the old file is kept as .broken)", id, e);
            try {
                Files.copy(file, file.resolveSibling(id + ".dat.broken"), StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception ignored) {
            }
            return new PlayerMap();
        }
    }

    private static void save(UUID id, PlayerMap map) {
        if (server == null) return;
        Path file = file(id);
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(id + ".dat.tmp");
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temp))))) {
                map.write(out);
            }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            map.dirty = false;
        } catch (Exception e) {
            WayfarerMap.LOG.error("Could not save the map of {}", id, e);
        }
    }

    // ---- helpers ----

    public static String dimension(ServerPlayer player) {
        return player.level().dimension().identifier().toString();
    }

    public static void send(ServerPlayer player, MapPayload payload) {
        player.connection.send(new ClientboundCustomPayloadPacket(payload));
    }
}
