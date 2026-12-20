package ol1v3.wayfarermap.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.storage.LevelResource;
import ol1v3.wayfarermap.WayfarerMap;
import ol1v3.wayfarermap.data.Pin;
import ol1v3.wayfarermap.data.PinType;
import ol1v3.wayfarermap.net.Msg;

/**
 * Waypoints that Xaero's Minimap and JourneyMap left in the game's folder for this world and dimension, to take over
 * as pins. Only their files are read; neither mod has to be there any more. Death points are left out.
 */
public final class OtherMaps {
    public record Waypoint(String name, int x, int z) {
    }

    private OtherMaps() {
    }

    /** Those that are no pins yet. */
    public static List<Waypoint> find() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return List.of();
        String dim = minecraft.level.dimension().identifier().toString();
        Path game = minecraft.gameDirectory.toPath();
        var here = minecraft.getSingleplayerServer();
        String world = here == null ? null : here.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString();
        var server = minecraft.getCurrentServer();
        List<Waypoint> found = new ArrayList<>();
        xaero(game, world, server == null ? null : server.ip, dim, found);
        journeyMap(game, world, server == null ? null : server.name, dim, found);
        List<Waypoint> fresh = new ArrayList<>();
        for (Waypoint w : found) if (!known(w) && !fresh.contains(w)) fresh.add(w);
        return fresh;
    }

    private static boolean known(Waypoint w) {
        for (Pin pin : ClientMap.pins) if (pin.x() == w.x && pin.z() == w.z) return true;
        return false;
    }

    /** Adds them all as pins, as many as fit; returns how many. */
    public static int take() {
        List<Waypoint> all = find();
        int room = Math.max(0, 500 - ClientMap.pins.size()), n = Math.min(room, all.size());
        for (Waypoint w : all.subList(0, n)) {
            ClientMap.send(Msg.build(Msg.C_ADD_PIN, out -> {
                out.writeInt(w.x);
                out.writeInt(w.z);
                out.writeByte(kind(w.name).ordinal());
                out.writeUTF(w.name);
            }));
        }
        return n;
    }

    private static PinType kind(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.matches(".*\\b(home|house|base|village|town)\\b.*")) return PinType.HOUSE;
        if (n.matches(".*\\b(cave|mine|ravine|cavern)\\b.*")) return PinType.CAVE;
        if (n.matches(".*\\b(camp|fire)\\b.*")) return PinType.FIRE;
        return PinType.DOT;
    }

    // ---- Xaero's Minimap: lines of text, per world, dimension and set ----

    private static void xaero(Path game, String world, String address, String dim, List<Waypoint> found) {
        String folder = world != null ? world : address == null ? null : "Multiplayer_" + address.split(":")[0];
        if (folder == null) return;
        for (String root : new String[] {"xaero/minimap", "XaeroWaypoints"}) {
            // the folder's name with whatever the mod had to write differently
            for (Path place : matching(game.resolve(root), folder)) {
                for (String name : xaeroDimensions(dim)) {
                    for (Path file : files(place.resolve(name), ".txt")) {
                        try {
                            for (String line : Files.readString(file, StandardCharsets.UTF_8).split("\n")) {
                                Waypoint w = xaeroLine(line.trim());
                                if (w != null) found.add(w);
                            }
                        } catch (Exception e) {
                            WayfarerMap.LOG.warn("Could not read the waypoints in {}", file, e);
                        }
                    }
                }
            }
        }
    }

    static String[] xaeroDimensions(String dim) {
        return switch (dim) {
            case "minecraft:overworld" -> new String[] {"dim%0"};
            case "minecraft:the_nether" -> new String[] {"dim%-1"};
            case "minecraft:the_end" -> new String[] {"dim%1"};
            default -> new String[] {"dim%" + dim.replace(":", "$").replace("/", "%")};
        };
    }

    /** {@code waypoint:name:initials:x:y:z:color:disabled:type:...}; a colon in the name is written as §§. */
    static Waypoint xaeroLine(String line) {
        if (!line.startsWith("waypoint:")) return null;
        String[] p = line.split(":");
        if (p.length < 9) return null;
        try {
            String name = p[1].replace("§§", ":");
            boolean death = !p[8].equals("0") || name.startsWith("gui.xaero");
            return death ? null : new Waypoint(tidy(name), Integer.parseInt(p[3]), Integer.parseInt(p[5]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---- JourneyMap: one file of tags (newer) or a JSON file for each (older) ----

    private static void journeyMap(Path game, String world, String name, String dim, List<Waypoint> found) {
        String folder = world != null ? world : name;
        if (folder == null) return;
        for (Path place : matching(game.resolve("journeymap/data").resolve(world != null ? "sp" : "mp"), folder)) {
            Path points = place.resolve("waypoints");
            Path all = points.resolve("WaypointData.dat");
            if (Files.isRegularFile(all)) {
                try {
                    CompoundTag list = tags(all).getCompoundOrEmpty("waypoints");
                    for (String id : list.keySet()) {
                        CompoundTag w = list.getCompoundOrEmpty(id), pos = w.getCompoundOrEmpty("pos");
                        if (w.getStringOr("groupId", "").equals("journeymap_death")) continue;
                        ListTag dims = w.getListOrEmpty("dimensions");
                        boolean here = pos.getStringOr("dimension", "").equals(dim);
                        for (int i = 0; i < dims.size(); i++) here |= dims.getStringOr(i, "").equals(dim);
                        if (here) found.add(new Waypoint(tidy(w.getStringOr("name", "")), pos.getIntOr("x", 0), pos.getIntOr("z", 0)));
                    }
                } catch (Exception e) {
                    WayfarerMap.LOG.warn("Could not read the waypoints in {}", all, e);
                }
            }
            for (Path file : files(points, ".json")) {
                try {
                    Waypoint w = journeyMapJson(Files.readString(file, StandardCharsets.UTF_8), dim);
                    if (w != null) found.add(w);
                } catch (Exception e) {
                    WayfarerMap.LOG.warn("Could not read the waypoint in {}", file, e);
                }
            }
        }
    }

    static Waypoint journeyMapJson(String text, String dim) {
        JsonObject w = JsonParser.parseString(text).getAsJsonObject();
        if (!w.has("x") || !w.has("z") || w.has("type") && w.get("type").getAsString().equalsIgnoreCase("death")) return null;
        boolean here = false;
        if (w.has("dimensions")) for (JsonElement d : w.getAsJsonArray("dimensions")) here |= old(d.getAsString()).equals(dim);
        return here ? new Waypoint(tidy(w.has("name") ? w.get("name").getAsString() : ""), w.get("x").getAsInt(), w.get("z").getAsInt()) : null;
    }

    private static String old(String dim) {
        return switch (dim) {
            case "0" -> "minecraft:overworld";
            case "-1" -> "minecraft:the_nether";
            case "1" -> "minecraft:the_end";
            default -> dim;
        };
    }

    private static CompoundTag tags(Path file) throws Exception {
        boolean packed;
        try (InputStream in = Files.newInputStream(file)) {
            packed = in.read() == 0x1F && in.read() == 0x8B;
        }
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(file)); DataInputStream in = new DataInputStream(packed ? new GZIPInputStream(raw) : raw)) {
            return NbtIo.read(in, NbtAccounter.unlimitedHeap());
        }
    }

    // ---- folders ----

    /** Folders of that name, however it was made fit for a file system; JourneyMap puts a world's id behind it. */
    private static List<Path> matching(Path root, String name) {
        List<Path> fit = new ArrayList<>();
        if (!Files.isDirectory(root)) return fit;
        String wanted = plain(name);
        try (DirectoryStream<Path> all = Files.newDirectoryStream(root, Files::isDirectory)) {
            for (Path p : all) {
                String has = plain(p.getFileName().toString().replaceFirst("_[0-9a-f]{8}~[0-9a-f]{4}~[0-9a-f]{4}~[0-9a-f]{4}~[0-9a-f]{12}$", ""));
                if (has.equals(wanted)) fit.add(p);
            }
        } catch (Exception e) {
            WayfarerMap.LOG.warn("Could not look into {}", root, e);
        }
        return fit;
    }

    static String plain(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("%us%", "_").replaceAll("[^\\p{L}\\p{N}().-]+", "_");
    }

    private static List<Path> files(Path folder, String ending) {
        List<Path> fit = new ArrayList<>();
        if (!Files.isDirectory(folder)) return fit;
        try (DirectoryStream<Path> all = Files.newDirectoryStream(folder, "*" + ending)) {
            for (Path p : all) if (Files.isRegularFile(p)) fit.add(p);
        } catch (Exception e) {
            WayfarerMap.LOG.warn("Could not look into {}", folder, e);
        }
        fit.sort(null);
        return fit;
    }

    private static String tidy(String name) {
        String n = name.replaceAll("§.", "").trim();
        return n.length() > 40 ? n.substring(0, 40) : n;
    }
}
