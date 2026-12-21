package ol1v3.landsyn.platform.neoforge;

//? neoforge {
/*import ol1v3.landsyn.Landsyn;
import ol1v3.landsyn.platform.Platform;
import java.nio.file.Path;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;

@Mod(Landsyn.MOD_ID)
public final class NeoForgeEntry implements Platform {
    private final Dist dist;

    public NeoForgeEntry(IEventBus modBus, Dist dist) {
        this.dist = dist;
        Landsyn.init(this);
        modBus.addListener(NeoForgeEntry::payloads);
    }

    // The map payload, both ways; optional, so players and servers without the mod still connect.
    private static void payloads(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playBidirectional(ol1v3.landsyn.net.MapPayload.TYPE, ol1v3.landsyn.net.MapPayload.CODEC,
            (payload, context) -> {
                if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) ol1v3.landsyn.server.ServerNet.handle(player, payload);
            });
    }

    @Override
    public String loader() {
        return "neoforge";
    }

    @Override
    public boolean isClient() {
        return dist.isClient();
    }

    @Override
    public Path gameDir() {
        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public boolean mapChannelOpen(Object packetListener) {
        return packetListener instanceof net.neoforged.neoforge.common.extensions.ICommonPacketListener listener
            && listener.hasChannel(ol1v3.landsyn.net.MapPayload.TYPE);
    }

    @Override
    public boolean isModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }
}
*///?}
