package ol1v3.wayfarermap.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import ol1v3.wayfarermap.WayfarerMap;
import org.jspecify.annotations.Nullable;

/**
 * Which ink sketch stands for which structure, from {@code assets/<namespace>/wayfarer_map/sketches/*.json} in every
 * resource pack: structure id to sketch, where {@code village} is this mod's and {@code mymod:tower} is
 * {@code assets/mymod/textures/gui/sketches/tower.png}; {@code none} keeps a structure off the map. Structures
 * nobody lists are drawn as a ruin.
 */
public final class Sketches {
    private static final Map<String, String> NAMES = new HashMap<>();
    private static final Map<String, Identifier> ROUGH = new HashMap<>();

    private Sketches() {
    }

    public static void reload() {
        NAMES.clear();
        ROUGH.clear();
        Map<Identifier, Resource> files = Minecraft.getInstance().getResourceManager()
            .listResources(WayfarerMap.MOD_ID + "/sketches", id -> id.getPath().endsWith(".json"));
        files.forEach((name, resource) -> {
            try (Reader reader = resource.openAsReader()) {
                for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(reader).getAsJsonObject().entrySet())
                    NAMES.put(e.getKey(), e.getValue().getAsString());
            } catch (Exception e) {
                WayfarerMap.LOG.warn("Could not read map sketches {}", name, e);
            }
        });
    }

    public static Identifier sketch(String name) {
        // asked for every frame for every landmark: made once
        return SKETCHES.computeIfAbsent(name, Sketches::make);
    }

    private static final Map<String, Identifier> SKETCHES = new java.util.concurrent.ConcurrentHashMap<>();

    private static Identifier make(String name) {
        Identifier id = name.contains(":") ? Identifier.tryParse(name) : null;
        if (id == null) id = Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, name);
        return Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/gui/sketches/" + id.getPath() + ".png");
    }

    /** The sketch of a structure, finished or in rough pencil; null when it is not to be shown. */
    public static @Nullable Identifier of(String structure, boolean rough) {
        String name = NAMES.getOrDefault(structure, "ruin");
        return name.equals("none") ? null : named(name, rough);
    }

    /** A sketch by its own name, finished or in rough pencil. */
    public static Identifier named(String name, boolean rough) {
        Identifier ink = sketch(name);
        if (!rough) return ink;
        return ROUGH.computeIfAbsent(name, n -> {
            Identifier pencil = Identifier.fromNamespaceAndPath(ink.getNamespace(), ink.getPath().replace(".png", "_rough.png"));
            return Minecraft.getInstance().getResourceManager().getResource(pencil).isPresent() ? pencil : ink;
        });
    }
}
