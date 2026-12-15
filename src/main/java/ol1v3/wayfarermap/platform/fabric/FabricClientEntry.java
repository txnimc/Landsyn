package ol1v3.wayfarermap.platform.fabric;

//? fabric {
import ol1v3.wayfarermap.WayfarerMapClient;
import net.fabricmc.api.ClientModInitializer;

public final class FabricClientEntry implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        WayfarerMapClient.init();
    }
}
//?}
