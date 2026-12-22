package ol1v3.landsyn.client;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.DataInputStream;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import ol1v3.landsyn.MapConfig;
import ol1v3.landsyn.Landsyn;
import ol1v3.landsyn.api.MapRegion;
import ol1v3.landsyn.client.render.RegionCache;
import ol1v3.landsyn.data.ChunkKey;
import ol1v3.landsyn.data.ChunkSummary;
import ol1v3.landsyn.data.Landmark;
import ol1v3.landsyn.data.Pin;
import ol1v3.landsyn.data.Stroke;
import ol1v3.landsyn.net.MapPayload;
import ol1v3.landsyn.net.Msg;
import ol1v3.landsyn.server.Layers;

/** What this client knows of its player's map, as the server sends it. Client thread only. */
public final class ClientMap {
    public record OtherPlayer(String name, float x, float z, float yaw) {
    }

    /** A ripple someone sent; {@code at} the clock in milliseconds when it arrived. */
    public record Ping(String name, float x, float z, long at) {
        public static final long LIFE = 12000;
    }

    public static boolean serverHasMod;
    public static boolean sharingAllowed = true;
    private static MapConfig.Rules serverRules = MapConfig.Rules.NONE;
    /** Areas other mods on the server show. */
    public static final List<MapRegion> REGIONS = new ArrayList<>();
    public static String dimension = "";
    public static boolean mappable = true;
    public static int minY = -64;
    private static final List<Long2ObjectOpenHashMap<ChunkSummary>> SHEETS = java.util.stream.IntStream.range(0, Layers.MOST).mapToObj(i -> new Long2ObjectOpenHashMap<ChunkSummary>()).toList();
    /** Which layer of a world with a roof is looked at, and which one the player is in: see {@link Layers}. */
    private static int layer, own = -1;
    public static List<Pin> pins = List.of();
    /** The pin on the locator bar, 0 for none. */
    public static int tracked;
    /** Lines in ink; those with the number 0 are on their way to whoever keeps the map. */
    public static final List<Stroke> INK = new ArrayList<>();
    /** When lines that were just drawn were put down, by their points: they dry. */
    public static final java.util.Map<float[], Long> WET = new java.util.IdentityHashMap<>();
    public static List<Landmark> landmarks = List.of();
    public static List<OtherPlayer> players = List.of();
    /** Land only seen from afar (bit 31 marks an entry, the rest is the server's Glimpses.pack). */
    public static final Long2IntOpenHashMap GLIMPSES = new Long2IntOpenHashMap();
    /** How high the land is around what is explored (the server's Outskirts.pack). */
    public static final Long2IntOpenHashMap OUTSKIRTS = new Long2IntOpenHashMap();
    public static List<Landmark> rumours = List.of();
    public static BlockPos grave;
    public static BlockPos mooring;
    public static String mooringKind = "boat";
    public static final List<Ping> PINGS = new ArrayList<>();
    public static Integer homeX, homeZ;
    public static boolean visibleToOthers = true;
    /** Bumped whenever chunks change, so screens know to look again. */
    public static int revision;

    /** Whether there is a map to look at: the server's, or the client's own where the server has none. */
    public static boolean ready() {
        return serverHasMod || LocalMap.running();
    }

    /** What the pack or the server allows. */
    public static MapConfig.Rules rules() {
        return serverHasMod ? serverRules : MapConfig.rules;
    }

    private ClientMap() {
    }

    /** The chunks of the sheet that is looked at. */
    public static Long2ObjectOpenHashMap<ChunkSummary> chunks() {
        return SHEETS.get(layer);
    }

    public static Long2ObjectOpenHashMap<ChunkSummary> chunks(int layer) {
        return SHEETS.get(layer);
    }

    public static int layer() {
        return layer;
    }

    public static int ownLayer() {
        return Math.max(own, 0);
    }

    /** The dimension whose map was last found to have void in it. */
    private static String hollow = "";

    public static void sawVoid() {
        hollow = dimension;
    }

    /**
     * Islands over the void (the End, or any dimension whose map shows void): drawn flat, without clouds or birds. Islands
     * risen in relief would stand on walls down to the bottom of the world.
     */
    public static boolean floating() {
        var level = Minecraft.getInstance().level;
        return level != null && !layered() && (hollow.equals(dimension) || level.dimension() == net.minecraft.world.level.Level.END);
    }

    public static boolean layered() {
        var level = Minecraft.getInstance().level;
        return level != null && Layers.count(level) > 1;
    }

    /** Looks at another layer than the player's own, until that changes or the map is opened again. */
    public static void look(int at) {
        if (at == layer) return;
        layer = at;
        revision++;
    }

    static void tick(Minecraft minecraft) {
        if (minecraft.player == null || minecraft.level == null) return;
        int now = Layers.at(minecraft.level, minecraft.player.getY(), own);
        if (now == own) return;
        own = now;
        look(now);
    }

    private static void clearSheets() {
        for (var sheet : SHEETS) sheet.clear();
        layer = 0;
        own = -1;
    }

    public static ChunkSummary chunk(int x, int z) {
        return chunks().get(ChunkKey.of(x, z));
    }

    public static void onDisconnect() {
        LocalMap.stop();
        serverHasMod = false;
        dimension = "";
        clearSheets();
        GLIMPSES.clear();
        OUTSKIRTS.clear();
        rumours = List.of();
        grave = mooring = null;
        PINGS.clear();
        pins = List.of();
        INK.clear();
        REGIONS.clear();
        WET.clear();
        tracked = 0;
        TrackedPin.clear();
        landmarks = List.of();
        players = List.of();
        homeX = homeZ = null;
        RegionCache.clear();
    }

    /** Puts a line on the map, here at once and then wherever it is kept. */
    public static void draw(Stroke line) {
        INK.add(line);
        WET.put(line.points(), System.nanoTime());
        send(Msg.build(Msg.C_DRAW, line::write));
    }

    public static void erase(Stroke line) {
        if (line.id() == 0 || !INK.remove(line)) return;
        send(Msg.build(Msg.C_ERASE, out -> out.writeInt(line.id())));
    }

    public static void sendHello() {
        toServer(Msg.build(Msg.C_HELLO, out -> out.writeInt(Msg.PROTOCOL)));
        LocalMap.waitForServer();
    }

    /** To whoever keeps the map. */
    public static void send(MapPayload payload) {
        if (serverHasMod) toServer(payload);
        else LocalMap.handle(payload);
    }

    private static void toServer(MapPayload payload) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null && ol1v3.landsyn.platform.Platform.get().mapChannelOpen(connection))
            connection.send(ol1v3.landsyn.net.Packets.toServer(payload));
    }

    public static void handle(MapPayload payload) {
        try {
            DataInputStream in = Msg.read(payload);
            switch (payload.kind()) {
                case Msg.S_HELLO -> {
                    // another version on the server: the map stays on this side, as without the mod there
                    if (in.readInt() != Msg.PROTOCOL) return;
                    sharingAllowed = in.readBoolean();
                    serverRules = new MapConfig.Rules(in.readUTF(), in.readBoolean(), in.readBoolean(), in.readBoolean(), in.readBoolean());
                    LocalMap.stop();
                    serverHasMod = true;
                    LocalMap.carryLater();
                }
                case Msg.S_RESET -> {
                    dimension = in.readUTF();
                    mappable = in.readBoolean();
                    minY = in.readInt();
                    clearSheets();
                    REGIONS.clear();
                    GLIMPSES.clear();
                    OUTSKIRTS.clear();
                    PINGS.clear();
                    RegionCache.clear();
                    revision++;
                }
                case Msg.S_CHUNKS -> {
                    int sheet = in.readUnsignedByte();
                    int paletteSize = in.readUnsignedShort();
                    String[] palette = new String[paletteSize];
                    for (int i = 0; i < paletteSize; i++) palette[i] = in.readUTF();
                    int count = in.readInt();
                    for (int i = 0; i < count; i++) {
                        int x = in.readInt(), z = in.readInt();
                        String biome = palette[in.readUnsignedShort()];
                        byte[] data = new byte[ChunkSummary.SIZE];
                        in.readFully(data);
                        SHEETS.get(sheet).put(ChunkKey.of(x, z), new ChunkSummary(biome, data));
                        GLIMPSES.remove(ChunkKey.of(x, z));
                        OUTSKIRTS.remove(ChunkKey.of(x, z));
                        RegionCache.explored(sheet, x, z);
                    }
                    revision++;
                }
                case Msg.S_PINS -> {
                    int count = in.readInt();
                    List<Pin> list = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) list.add(Pin.read(in));
                    pins = list;
                    tracked = in.readInt();
                }
                case Msg.S_INK -> {
                    boolean all = in.readBoolean();
                    if (all) INK.clear();
                    int count = in.readInt();
                    Stroke waiting = all ? null : INK.stream().filter(line -> line.id() == 0).findFirst().orElse(null);
                    for (int i = 0; i < count; i++) {
                        Stroke line = Stroke.read(in);
                        // the answer to one drawn here: the same points
                        if (waiting != null && count == 1) INK.set(INK.indexOf(waiting), new Stroke(line.id(), waiting.points()));
                        else INK.add(line);
                    }
                    if (count == 0 && waiting != null) INK.remove(waiting);
                }
                case Msg.S_REGIONS -> {
                    if (in.readBoolean()) REGIONS.clear();
                    int count = in.readInt();
                    for (int i = 0; i < count; i++) REGIONS.add(MapRegion.read(in));
                }
                case Msg.S_MARKERS -> {
                    if (in.readBoolean()) {
                        homeX = in.readInt();
                        homeZ = in.readInt();
                    } else {
                        homeX = homeZ = null;
                    }
                    int count = in.readInt();
                    List<Landmark> list = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) list.add(Landmark.read(in));
                    landmarks = list;
                    int told = in.readInt();
                    List<Landmark> heard = new ArrayList<>(told);
                    for (int i = 0; i < told; i++) heard.add(Landmark.read(in));
                    rumours = heard;
                    grave = in.readBoolean() ? new BlockPos(in.readInt(), 0, in.readInt()) : null;
                    mooring = in.readBoolean() ? new BlockPos(in.readInt(), 0, in.readInt()) : null;
                    if (mooring != null) mooringKind = in.readUTF();
                }
                case Msg.S_GLIMPSES -> {
                    int count = in.readInt();
                    for (int i = 0; i < count; i++) {
                        long key = in.readLong();
                        int bits = in.readInt();
                        if (chunks().containsKey(key)) continue;
                        GLIMPSES.put(key, bits | 1 << 31);
                        RegionCache.chunkChanged(0, ChunkKey.x(key), ChunkKey.z(key));
                    }
                    revision++;
                }
                case Msg.S_OUTSKIRTS -> {
                    int count = in.readInt();
                    for (int i = 0; i < count; i++) {
                        long key = in.readLong();
                        int heights = in.readInt();
                        if (chunks().containsKey(key)) continue;
                        OUTSKIRTS.put(key, heights);
                        RegionCache.chunkChanged(0, ChunkKey.x(key), ChunkKey.z(key));
                    }
                }
                case Msg.S_PING -> {
                    PINGS.add(new Ping(in.readUTF(), in.readFloat(), in.readFloat(), System.nanoTime() / 1_000_000));
                    MapSounds.ping();
                }
                case Msg.S_PLAYERS -> {
                    int count = in.readInt();
                    List<OtherPlayer> list = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) list.add(new OtherPlayer(in.readUTF(), in.readFloat(), in.readFloat(), in.readFloat()));
                    players = list;
                }
                case Msg.S_SETTINGS -> visibleToOthers = in.readBoolean();
                default -> Landsyn.LOG.debug("Unknown map message {}", payload.kind());
            }
        } catch (Exception e) {
            Landsyn.LOG.warn("Bad map message {} from the server", payload.kind(), e);
        }
    }
}
