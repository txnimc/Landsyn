package ol1v3.wayfarermap;


/** Client-only setup, called by each loader's client entry after {@link WayfarerMap#init}. Never runs on a dedicated server. */
public final class WayfarerMapClient {
    private WayfarerMapClient() {
    }

    public static void init() {
        WayfarerMap.LOG.info("{} client ready", WayfarerMap.NAME);
    }
}
