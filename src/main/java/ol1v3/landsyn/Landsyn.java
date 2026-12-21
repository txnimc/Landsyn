package ol1v3.landsyn;

import ol1v3.landsyn.platform.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Common entry point. Every loader's entry class (platform/<loader>) calls {@link #init} first, on the client and on
 * a dedicated server. Keep loader-specific code out of here: ask {@link Platform#get()} for what differs.
 */
public final class Landsyn {
    public static final String MOD_ID = "landsyn";
    public static final String NAME = "Landsýn";
    public static final Logger LOG = LoggerFactory.getLogger(NAME);

    private Landsyn() {
    }

    public static void init(Platform platform) {
        Platform.set(platform);
        MapConfig.load(platform.configDir());
        LOG.info("{} loaded on {}", NAME, platform.loader());
    }
}
