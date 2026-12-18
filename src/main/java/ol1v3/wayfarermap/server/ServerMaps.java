package ol1v3.wayfarermap.server;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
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
import java.util.Objects;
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
import ol1v3.wayfarermap.data.Pin;
import ol1v3.wayfarermap.data.PinType;
import ol1v3.wayfarermap.data.Rumour;
import ol1v3.wayfarermap.net.MapPayload;
import ol1v3.wayfarermap.net.Msg;

/**
 * The server half: explores around each player, keeps every player's map in {@code <world>/wayfarer_map/}, and
 * keeps the clients that have the mod up to date. Everything runs on the server thread.
 */
public final class ServerMaps {
    private static final int CHUNKS_PER_PACKET = 1500;
    private static final int SAMPLE_INTERVAL = 10;
    private static final int REFRESH_TICKS = 20 * 60;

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
        ExploredArea area = map.area(dim);
        Long2LongOpenHashMap sampled = map.sampled(dim);
        Session session = SESSIONS.get(player.getUUID());
        long now = level.getGameTime();
        boolean sailing = player.getVehicle() instanceof AbstractBoat;
        int radius = sailing ? MapConfig.revealRadiusSailing : MapConfig.revealRadius;
        int px = player.getBlockX(), pz = player.getBlockZ();
        int r = (radius >> 4) + 1;
        int cx0 = px >> 4, cz0 = pz >> 4;
        int budget = 48;
        for (int dz = -r; dz <= r && budget > 0; dz++) {
            for (int dx = -r; dx <= r && budget > 0; dx++) {
                int cx = cx0 + dx, cz = cz0 + dz;
                // the chunk counts when its nearest point is within the radius
                int nx = Math.clamp(px, cx << 4, (cx << 4) + 15) - px;
                int nz = Math.clamp(pz, cz << 4, (cz << 4) + 15) - pz;
                if (nx * nx + nz * nz > radius * radius) continue;
                long key = ChunkKey.of(cx, cz);
                boolean known = area.chunks.containsKey(key);
                if (known) {
                    // once for everything around since the world was loaded, then only what is close by
                    boolean close = Math.abs(dx) <= 1 && Math.abs(dz) <= 1;
                    if (sampled.containsKey(key) && (!close || now - sampled.get(key) < REFRESH_TICKS)) continue;
                }
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                budget--;
                ChunkSummary summary = ChunkSampler.sample(level, chunk);
                sampled.put(key, now);
                boolean changed = area.put(cx, cz, summary);
                if (!known && session != null && dim.equals(session.dimension)) session.surroundings.explored(area, cx, cz);
                if (changed) {
                    map.dirty = true;
                    map.glimpses(dim).remove(key);
                    if (session != null && dim.equals(session.dimension)) session.outgoing.enqueue(key);
                }
            }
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
        send(player, Msg.build(Msg.S_HELLO, out -> {
            out.writeInt(Msg.PROTOCOL);
            out.writeBoolean(MapConfig.allowSharingPosition);
        }));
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
        send(player, Msg.build(Msg.S_RESET, out -> {
            out.writeUTF(dim);
            out.writeBoolean(mappable);
            out.writeInt(player.level().getMinY());
        }));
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
        while (!session.outgoing.isEmpty() && keys.size() < CHUNKS_PER_PACKET) keys.add(session.outgoing.dequeueLong());
        send(player, Msg.build(Msg.S_CHUNKS, out -> {
            Map<String, Integer> palette = new HashMap<>();
            List<ChunkSummary> summaries = new ArrayList<>(keys.size());
            for (long key : keys) {
                ChunkSummary s = area.chunks.get(key);
                summaries.add(s);
                if (s != null) palette.putIfAbsent(s.biome, palette.size());
            }
            String[] names = new String[palette.size()];
            palette.forEach((name, index) -> names[index] = name);
            out.writeShort(names.length);
            for (String name : names) out.writeUTF(name);
            int count = (int) summaries.stream().filter(Objects::nonNull).count();
            out.writeInt(count);
            for (int i = 0; i < keys.size(); i++) {
                ChunkSummary s = summaries.get(i);
                if (s == null) continue;
                out.writeInt(ChunkKey.x(keys.get(i)));
                out.writeInt(ChunkKey.z(keys.get(i)));
                out.writeShort(palette.get(s.biome));
                out.write(s.data);
            }
        }));
    }

    public static void sendPins(ServerPlayer player) {
        if (!SESSIONS.containsKey(player.getUUID())) return;
        List<Pin> pins = map(player).pins(dimension(player));
        send(player, Msg.build(Msg.S_PINS, out -> {
            out.writeInt(pins.size());
            for (Pin pin : pins) pin.write(out);
        }));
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
        BlockPos homePos = home;
        send(player, Msg.build(Msg.S_MARKERS, out -> {
            out.writeBoolean(homePos != null);
            if (homePos != null) {
                out.writeInt(homePos.getX());
                out.writeInt(homePos.getZ());
            }
            out.writeInt(landmarks.size());
            for (Landmark landmark : landmarks) landmark.write(out);
            out.writeInt(rumours.size());
            for (Landmark rumour : rumours) rumour.write(out);
            out.writeBoolean(grave != null);
            if (grave != null) {
                out.writeInt(grave.getX());
                out.writeInt(grave.getZ());
            }
            out.writeBoolean(mooring != null);
            if (mooring != null) {
                out.writeInt(mooring.x());
                out.writeInt(mooring.z());
                out.writeUTF(mooring.kind());
            }
        }));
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
        PlayerMap map = map(player);
        List<Pin> pins = map.pins(dimension(player));
        if (pins.size() >= 500) return;
        String clean = label.length() > 40 ? label.substring(0, 40) : label;
        pins.add(new Pin(map.nextPinId++, x, z, PinType.of(type).ordinal(), clean, false));
        map.dirty = true;
        sendPins(player);
    }

    public static void onRemovePin(ServerPlayer player, int id) {
        PlayerMap map = map(player);
        if (map.pins(dimension(player)).removeIf(pin -> pin.id() == id)) {
            map.dirty = true;
            sendPins(player);
        }
    }

    public static void onCrossPin(ServerPlayer player, int id) {
        PlayerMap map = map(player);
        map.pins(dimension(player)).replaceAll(pin -> pin.id() == id ? pin.withCrossed(!pin.crossed()) : pin);
        map.dirty = true;
        sendPins(player);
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
        if (map.rumours.stream().anyMatch(r -> r.id().equals(id)) || map.landmarks.stream().anyMatch(l -> l.id().equals(id))) return false;
        var random = player.getRandom();
        double angle = random.nextDouble() * Math.PI * 2, off = 40 + random.nextDouble() * 70;
        map.rumours.add(new Rumour(id, dimension, x, z, x + (int) (Math.cos(angle) * off), z + (int) (Math.sin(angle) * off), icon, label));
        map.dirty = true;
        return true;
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
