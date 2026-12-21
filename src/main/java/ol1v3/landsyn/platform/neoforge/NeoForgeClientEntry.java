package ol1v3.landsyn.platform.neoforge;

//? neoforge {
/*import ol1v3.landsyn.Landsyn;
import ol1v3.landsyn.LandsynClient;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;

// A second @Mod class for the client only: a dedicated server never loads it.
@Mod(value = Landsyn.MOD_ID, dist = Dist.CLIENT)
public final class NeoForgeClientEntry {
    public NeoForgeClientEntry(net.neoforged.bus.api.IEventBus modBus) {
        LandsynClient.init();
        modBus.addListener((net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent event) ->
            event.register(ol1v3.landsyn.net.MapPayload.TYPE, (payload, context) -> ol1v3.landsyn.client.ClientMap.handle(payload)));
    }
}
*///?}
