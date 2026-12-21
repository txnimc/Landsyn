package ol1v3.landsyn.api.client;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * For other mods on the client. Works on every server, also where nothing is installed. For what a server knows
 * (claims, territories) see {@link ol1v3.landsyn.api.LandsynApi#addRegions}.
 */
public final class LandsynClientApi {
    private static final List<MapOverlay> OVERLAYS = new CopyOnWriteArrayList<>();

    private LandsynClientApi() {
    }

    /** Once, when your mod starts. */
    public static void addOverlay(MapOverlay overlay) {
        OVERLAYS.add(overlay);
    }

    public static List<MapOverlay> overlays() {
        return OVERLAYS;
    }
}
