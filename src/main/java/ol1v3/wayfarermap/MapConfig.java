package ol1v3.wayfarermap;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** config/wayfarer_map.properties: a few numbers, written with their defaults the first time. */
public final class MapConfig {
    /** How far around a player the map is revealed, in blocks. */
    public static int revealRadius = 56;
    /** How far around a player on a boat the map is revealed: the sea is open, you see further. */
    public static int revealRadiusSailing = 80;
    /** Whether players can see each other on the map at all (each player still chooses). */
    public static boolean allowSharingPosition = true;

    private MapConfig() {
    }

    public static void load(Path configDir) {
        Path file = configDir.resolve(WayfarerMap.MOD_ID + ".properties");
        Properties p = new Properties();
        try {
            if (Files.isRegularFile(file)) {
                try (Reader reader = Files.newBufferedReader(file)) {
                    p.load(reader);
                }
            }
            revealRadius = Math.clamp(Integer.parseInt(p.getProperty("revealRadius", "" + revealRadius).trim()), 16, 256);
            revealRadiusSailing = Math.clamp(Integer.parseInt(p.getProperty("revealRadiusSailing", "" + revealRadiusSailing).trim()), 16, 256);
            allowSharingPosition = Boolean.parseBoolean(p.getProperty("allowSharingPosition", "" + allowSharingPosition).trim());
            p.setProperty("revealRadius", "" + revealRadius);
            p.setProperty("revealRadiusSailing", "" + revealRadiusSailing);
            p.setProperty("allowSharingPosition", "" + allowSharingPosition);
            Files.createDirectories(configDir);
            try (Writer writer = Files.newBufferedWriter(file)) {
                p.store(writer, "Wayfarer Map. revealRadius and revealRadiusSailing are in blocks (16 to 256).");
            }
        } catch (Exception e) {
            WayfarerMap.LOG.warn("Could not read {}, using defaults", file, e);
        }
    }
}
