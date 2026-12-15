package ol1v3.wayfarermap.client.palette;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import ol1v3.wayfarermap.WayfarerMap;

/**
 * Biome to palette, read from {@code assets/<namespace>/wayfarer_map/palettes/*.json} in every resource pack. An entry
 * matching the biome's id wins; then the matching tag entry with the highest priority (the later one on a tie); then
 * a palette made from the biome's own colours and climate, so modded biomes always get something sensible.
 * Client thread only.
 */
public final class Palettes {
    private record Entry(List<Identifier> ids, List<Identifier> tags, int priority, int order, JsonObject json) {
    }

    private static List<Entry> entries;
    private static int fingerprint;
    private static final Map<String, BiomePalette> CACHE = new HashMap<>();

    private Palettes() {
    }

    /** Reads the palette files again; true when they changed since the last read. */
    public static boolean reload() {
        List<Entry> list = new ArrayList<>();
        StringBuilder all = new StringBuilder();
        try {
            Map<Identifier, Resource> files = Minecraft.getInstance().getResourceManager()
                .listResources(WayfarerMap.MOD_ID + "/palettes", id -> id.getPath().endsWith(".json"));
            List<Identifier> names = new ArrayList<>(files.keySet());
            names.sort(Comparator.comparing((Identifier id) -> !id.getNamespace().equals(WayfarerMap.MOD_ID)).thenComparing(Identifier::toString));
            for (Identifier name : names) {
                try (Reader reader = files.get(name).openAsReader()) {
                    JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                    all.append(name).append(root);
                    JsonArray array = root.getAsJsonArray("entries");
                    if (array == null) continue;
                    for (JsonElement element : array) {
                        JsonObject json = element.getAsJsonObject();
                        List<Identifier> ids = new ArrayList<>(), tags = new ArrayList<>();
                        for (JsonElement m : json.getAsJsonArray("match")) {
                            String s = m.getAsString();
                            if (s.startsWith("#")) tags.add(Identifier.parse(s.substring(1)));
                            else ids.add(Identifier.parse(s));
                        }
                        int priority = json.has("priority") ? json.get("priority").getAsInt() : 0;
                        list.add(new Entry(ids, tags, priority, list.size(), json));
                    }
                } catch (Exception e) {
                    WayfarerMap.LOG.warn("Could not read map palette {}", name, e);
                }
            }
        } catch (Exception e) {
            WayfarerMap.LOG.warn("Could not list map palettes", e);
        }
        int print = all.toString().hashCode();
        boolean changed = entries == null || print != fingerprint;
        entries = list;
        fingerprint = print;
        if (changed) CACHE.clear();
        return changed;
    }

    public static BiomePalette get(String biomeId) {
        if (entries == null) reload();
        return CACHE.computeIfAbsent(biomeId, Palettes::resolve);
    }

    private static BiomePalette resolve(String biomeId) {
        Identifier id = Identifier.tryParse(biomeId);
        Optional<? extends Holder<Biome>> holder = Optional.empty();
        var level = Minecraft.getInstance().level;
        if (level != null && id != null)
            holder = level.registryAccess().lookupOrThrow(Registries.BIOME).get(ResourceKey.create(Registries.BIOME, id));

        Entry best = null;
        for (Entry e : entries) if (id != null && e.ids.contains(id)) best = e;
        if (best == null && holder.isPresent()) {
            for (Entry e : entries) {
                for (Identifier tag : e.tags) {
                    if (holder.get().is(TagKey.create(Registries.BIOME, tag))) {
                        if (best == null || e.priority >= best.priority) best = e;
                        break;
                    }
                }
            }
        }
        if (best != null) return fromJson(best.json);
        return holder.map(h -> derive(h.value())).orElse(BiomePalette.DEFAULT);
    }

    private static BiomePalette fromJson(JsonObject json) {
        Style style = json.has("style") ? Style.byName(json.get("style").getAsString(), Style.MEADOW) : Style.MEADOW;
        return new BiomePalette(style,
            color(json, "ground", style.ground), color(json, "ground_dark", style.groundDark),
            color(json, "canopy", style.canopy), color(json, "canopy_light", style.canopyLight),
            color(json, "sand", style.sand), color(json, "rock", style.rock), color(json, "snow", style.snow),
            color(json, "water", style.water), color(json, "water_deep", style.waterDeep), color(json, "flowers", style.flowers));
    }

    private static int color(JsonObject json, String key, int fallback) {
        if (!json.has(key)) return fallback;
        String s = json.get(key).getAsString().trim();
        if (s.startsWith("#")) s = s.substring(1);
        try {
            return Integer.parseInt(s, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** A palette from the biome itself: its climate picks the style, its grass and leaves tint the greens. */
    private static BiomePalette derive(Biome biome) {
        float temperature = biome.getBaseTemperature();
        Style style;
        if (temperature < 0.15f) style = Style.SNOW;
        else if (temperature > 1.5f && !biome.hasPrecipitation()) style = Style.DESERT;
        else if (temperature > 1.0f) style = Style.SAVANNA;
        else style = Style.FOREST;
        BiomePalette base = BiomePalette.of(style);
        if (style == Style.SNOW || style == Style.DESERT) return base;
        int grass = biome.getGrassColor(0, 0) & 0xFFFFFF;
        int foliage = biome.getFoliageColor() & 0xFFFFFF;
        int ground = Colors.mix(base.ground(), Colors.mute(grass), 0.55f);
        int canopy = Colors.mix(base.canopy(), Colors.scale(Colors.mute(foliage), 0.55f), 0.55f);
        return new BiomePalette(style, ground, Colors.scale(ground, 0.8f), canopy, Colors.mix(canopy, ground, 0.6f),
            base.sand(), base.rock(), base.snow(), base.water(), base.waterDeep(), base.flowers());
    }
}
