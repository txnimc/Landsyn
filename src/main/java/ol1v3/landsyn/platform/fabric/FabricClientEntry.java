package ol1v3.landsyn.platform.fabric;

//? fabric {
import ol1v3.landsyn.LandsynClient;
import net.fabricmc.api.ClientModInitializer;

public final class FabricClientEntry implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        LandsynClient.init();
    }
}
//?}
