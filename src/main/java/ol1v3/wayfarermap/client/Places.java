package ol1v3.wayfarermap.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import ol1v3.wayfarermap.data.Landmark;
import ol1v3.wayfarermap.data.Pin;
import ol1v3.wayfarermap.data.PinType;

/** Everything on this map that has a place, for the list one can search: pins first, then the rest, nearest first. */
final class Places {
    /** {@code ink}: the picture is an ink sketch, not a white icon. {@code pin} is 0 for what is no pin. */
    record Place(String name, Identifier icon, boolean ink, double x, double z, int pin, boolean crossed) {
        double distance(double px, double pz) {
            return Math.hypot(x - px, z - pz);
        }
    }

    private Places() {
    }

    static List<Place> find(String words, double px, double pz) {
        List<Place> all = new ArrayList<>();
        for (Pin pin : ClientMap.pins) {
            String name = pin.label().isEmpty() ? text("pin") : pin.label();
            all.add(new Place(name, MapScreen.icon("pin_" + PinType.of(pin.type()).id), false, pin.x() + 0.5, pin.z() + 0.5, pin.id(), pin.crossed()));
        }
        if (ClientMap.homeX != null) all.add(new Place(text("home"), MapScreen.icon("bed"), false, ClientMap.homeX + 0.5, ClientMap.homeZ + 0.5, 0, false));
        if (ClientMap.grave != null) all.add(new Place(text("grave"), MapScreen.icon("grave"), false, ClientMap.grave.getX() + 0.5, ClientMap.grave.getZ() + 0.5, 0, false));
        if (ClientMap.mooring != null)
            all.add(new Place(text(ClientMap.mooringKind), MapScreen.icon(ClientMap.mooringKind.equals("boat") ? "boat" : "mount"), false, ClientMap.mooring.getX() + 0.5, ClientMap.mooring.getZ() + 0.5, 0, false));
        for (Landmark l : ClientMap.landmarks) add(all, l, false);
        for (Landmark l : ClientMap.rumours) add(all, l, true);
        String[] wanted = words.toLowerCase(Locale.ROOT).trim().split("\\s+");
        all.removeIf(place -> {
            String name = place.name.toLowerCase(Locale.ROOT);
            for (String word : wanted) if (!name.contains(word)) return true;
            return false;
        });
        all.sort(Comparator.<Place>comparingInt(p -> p.pin != 0 && p.pin == ClientMap.tracked ? 0 : p.pin != 0 ? 1 : 2).thenComparingDouble(p -> p.distance(px, pz)));
        return all;
    }

    private static void add(List<Place> all, Landmark l, boolean heard) {
        Identifier picture = MapScreen.landmarkTexture(l.icon(), heard);
        if (picture == null) return;
        boolean ink = l.icon().startsWith("structure/") || l.icon().startsWith("sketch/");
        String name = l.label().isEmpty() ? readable(l.icon()) : l.label();
        all.add(new Place(heard ? name + "?" : name, picture, ink, l.x() + 0.5, l.z() + 0.5, 0, false));
    }

    private static String text(String key) {
        return Component.translatable("wayfarer_map.place." + key).getString();
    }

    /** {@code structure/minecraft:village_plains} as Village Plains. */
    private static String readable(String icon) {
        StringBuilder name = new StringBuilder();
        for (String word : icon.substring(Math.max(icon.lastIndexOf('/'), icon.lastIndexOf(':')) + 1).split("_")) {
            if (word.isEmpty()) continue;
            if (!name.isEmpty()) name.append(' ');
            name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return name.toString();
    }
}
