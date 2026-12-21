package ol1v3.landsyn;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * config/landsyn.properties: a few choices for pack makers and server owners, written with their defaults the
 * first time. A server's choices hold for everyone on it; a client's own only where the server does not have the mod.
 */
public final class MapConfig {
    /** How far around a player the map is revealed, in blocks. */
    public static int revealRadius = 56;
    /** How far around a player on a boat the map is revealed: the sea is open, you see further. */
    public static int revealRadiusSailing = 80;
    /** Whether players can see each other on the map at all (each player still chooses). */
    public static boolean allowSharingPosition = true;
    /** Whether the places one passes are sketched on the map, and traders tell of far ones. */
    public static boolean structures = true, rumours = true;
    /** What the map screen allows. */
    public static Rules rules = Rules.NONE;

    /** {@code item}: an item or #tag one has to carry to open the map, empty for none. */
    public record Rules(String item, boolean dive, boolean coordinates, boolean drawing, boolean importing) {
        public static final Rules NONE = new Rules("", true, true, true, true);
    }

    private MapConfig() {
    }

    public static void load(Path configDir) {
        Migration.config(configDir);
        Path file = configDir.resolve(Landsyn.MOD_ID + ".properties");
        Properties p = new Properties();
        try {
            if (Files.isRegularFile(file)) {
                try (Reader reader = Files.newBufferedReader(file)) {
                    p.load(reader);
                }
            }
            revealRadius = Math.clamp(Integer.parseInt(p.getProperty("revealRadius", "" + revealRadius).trim()), 16, 256);
            revealRadiusSailing = Math.clamp(Integer.parseInt(p.getProperty("revealRadiusSailing", "" + revealRadiusSailing).trim()), 16, 256);
            allowSharingPosition = flag(p, "allowSharingPosition");
            structures = flag(p, "structures");
            rumours = flag(p, "rumours");
            rules = new Rules(p.getProperty("requiredItem", "").trim(), flag(p, "dive"), flag(p, "coordinates"), flag(p, "drawing"), flag(p, "importWaypoints"));
            Files.createDirectories(configDir);
            String text = text();
            if (!Files.isRegularFile(file) || !Files.readString(file).equals(text)) Files.writeString(file, text);
        } catch (Exception e) {
            Landsyn.LOG.warn("Could not read {}, using defaults", file, e);
        }
    }

    private static boolean flag(Properties p, String name) {
        return !p.getProperty(name, "true").trim().equalsIgnoreCase("false");
    }

    private static String text() {
        return """
            # Landsýn. On a server these hold for everyone who plays there; a client's own file only counts in
            # singleplayer and on servers without the mod. Changes are read when the game starts.

            # How far the map is revealed around a player, and around one in a boat, in blocks (16 to 256).
            revealRadius=%s
            revealRadiusSailing=%s

            # An item one has to carry to open the map, such as minecraft:compass, or a tag such as #minecraft:compasses.
            # Empty: none. The land one walks through is put on the map either way.
            requiredItem=%s

            # The camera rises into the map and dives back out of it. Without it the map fades in.
            dive=%s

            # The coordinates and distance of the spot under the cursor.
            coordinates=%s

            # Places such as villages are sketched on the map when a player comes by.
            structures=%s

            # Traders now and then tell of a far place.
            rumours=%s

            # Drawing on the map in ink.
            drawing=%s

            # The map offers to take over the waypoints Xaero's Minimap or JourneyMap left for the same world.
            importWaypoints=%s

            # Players can see each other on the map (each still chooses).
            allowSharingPosition=%s
            """.formatted(revealRadius, revealRadiusSailing, rules.item, rules.dive, rules.coordinates, structures, rumours, rules.drawing, rules.importing, allowSharingPosition);
    }
}
