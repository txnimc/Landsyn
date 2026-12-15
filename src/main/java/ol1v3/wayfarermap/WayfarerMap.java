package ol1v3.wayfarermap;

import ol1v3.wayfarermap.platform.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Common entry point. Every loader's entry class (platform/<loader>) calls {@link #init} first, on the client and on
 * a dedicated server. Keep loader-specific code out of here: ask {@link Platform#get()} for what differs.
 */
public final class WayfarerMap {
    public static final String MOD_ID = "wayfarer_map";
    public static final String NAME = "Wayfarer Map";
    public static final Logger LOG = LoggerFactory.getLogger(NAME);

    private WayfarerMap() {
    }

    public static void init(Platform platform) {
        Platform.set(platform);
        MapConfig.load(platform.configDir());
        LOG.info("{} loaded on {}", NAME, platform.loader());
    }
}
