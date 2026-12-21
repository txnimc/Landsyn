package ol1v3.landsyn;


/** Client-only setup, called by each loader's client entry after {@link Landsyn#init}. Never runs on a dedicated server. */
public final class LandsynClient {
    private LandsynClient() {
    }

    public static void init() {
        // the maps kept here for servers without the mod, under the old name
        var config = ol1v3.landsyn.platform.Platform.get().configDir();
        if (config.getParent() != null) Migration.folder(config.getParent());
        Landsyn.LOG.info("{} client ready", Landsyn.NAME);
    }
}
