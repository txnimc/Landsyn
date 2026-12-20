package ol1v3.wayfarermap.api.client;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * For other mods on the client. Works on every server, also where nothing is installed. For what a server knows
 * (claims, territories) see {@link ol1v3.wayfarermap.api.WayfarerMapApi#addRegions}.
 */
public final class WayfarerMapClientApi {
    private static final List<MapOverlay> OVERLAYS = new CopyOnWriteArrayList<>();

    private WayfarerMapClientApi() {
    }

    /** Once, when your mod starts. */
    public static void addOverlay(MapOverlay overlay) {
        OVERLAYS.add(overlay);
    }

    public static List<MapOverlay> overlays() {
        return OVERLAYS;
    }
}
