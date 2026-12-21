package ol1v3.landsyn;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.stream.Stream;

/**
 * Before 0.9 the mod was called Wayfarer Map, id {@code wayfarer_map}. What it saved under that name is copied over once,
 * the first time it is needed: the maps of a world, the maps kept on the client for servers without the mod, the
 * config file and the map key. The old files are never moved, changed or deleted.
 */
public final class Migration {
    public static final String OLD_ID = "wayfarer_map";

    private Migration() {
    }

    /** {@code <parent>/wayfarer_map/} copied to {@code <parent>/landsyn/}, unless that is there already. */
    public static void folder(Path parent) {
        Path old = parent.resolve(OLD_ID), now = parent.resolve(Landsyn.MOD_ID);
        if (!Files.isDirectory(old) || Files.exists(now)) return;
        // copied beside it first, then moved into place at once: a copy that broke off is never taken for the real one
        Path temp = parent.resolve(Landsyn.MOD_ID + ".copying");
        try {
            deleteTemp(temp);
            try (Stream<Path> files = Files.walk(old)) {
                for (Path from : (Iterable<Path>) files::iterator) {
                    if (from.getFileName().toString().endsWith(".tmp")) continue;
                    Path to = temp.resolve(old.relativize(from).toString());
                    if (Files.isDirectory(from)) Files.createDirectories(to);
                    else Files.copy(from, to, StandardCopyOption.COPY_ATTRIBUTES);
                }
            }
            Files.move(temp, now, StandardCopyOption.ATOMIC_MOVE);
            Landsyn.LOG.info("Copied the Wayfarer Map saves in {} to {} (the old folder is left as it was)", old, now);
        } catch (Exception e) {
            Landsyn.LOG.error("Could not copy the Wayfarer Map saves in {} to {}", old, now, e);
            try {
                deleteTemp(temp);
            } catch (Exception ignored) {
            }
        }
    }

    /** Only ever our own half-made copy. */
    private static void deleteTemp(Path temp) throws IOException {
        if (!Files.exists(temp)) return;
        try (Stream<Path> files = Files.walk(temp)) {
            List<Path> all = files.sorted(java.util.Comparator.reverseOrder()).toList();
            for (Path p : all) Files.delete(p);
        }
    }

    /** {@code config/wayfarer_map.properties} copied to {@code config/landsyn.properties}, unless that is there. */
    public static void config(Path configDir) {
        Path old = configDir.resolve(OLD_ID + ".properties"), now = configDir.resolve(Landsyn.MOD_ID + ".properties");
        if (!Files.isRegularFile(old) || Files.exists(now)) return;
        try {
            Files.copy(old, now);
            Landsyn.LOG.info("Copied the Wayfarer Map settings to {}", now);
        } catch (Exception e) {
            Landsyn.LOG.error("Could not copy {} to {}", old, now, e);
        }
    }

    /** Ids and icons saved with the old namespace. */
    public static String id(String id) {
        return id.startsWith(OLD_ID + ":") ? Landsyn.MOD_ID + id.substring(OLD_ID.length()) : id;
    }

    /**
     * The map key as it was bound under the old name: added to options.txt under the new one before the game reads
     * it, so a key someone chose is kept. The old line stays.
     */
    public static void options(Path optionsFile, String newKeyName) {
        try {
            if (!Files.isRegularFile(optionsFile)) return;
            List<String> lines = Files.readAllLines(optionsFile, java.nio.charset.StandardCharsets.UTF_8);
            String was = "key_key." + OLD_ID + ".open:", now = "key_" + newKeyName + ":";
            if (lines.stream().anyMatch(l -> l.startsWith(now))) return;
            for (String line : lines) {
                if (!line.startsWith(was)) continue;
                Files.writeString(optionsFile, now + line.substring(was.length()) + System.lineSeparator(),
                    java.nio.charset.StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.APPEND);
                Landsyn.LOG.info("Kept the map key bound as it was under Wayfarer Map");
                return;
            }
        } catch (Exception e) {
            Landsyn.LOG.error("Could not carry the map key over in {}", optionsFile, e);
        }
    }
}
