package ol1v3.wayfarermap.playtest;

import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import ol1v3.comparator.api.CheckSet;
import ol1v3.wayfarermap.api.WayfarerMapApi;
import ol1v3.wayfarermap.client.ClientMap;
import ol1v3.wayfarermap.client.MapScreen;
import ol1v3.wayfarermap.client.render.RegionCache;
import ol1v3.wayfarermap.net.Msg;
import ol1v3.wayfarermap.platform.Platform;

/**
 * This mod's playtest checks, run from a script with `java <name> [argument]` (dev/playtest/README.md). This source
 * set (src/playtest) is only part of dev runs: nothing here is in the release jar. It sees all of the mod's code.
 * Comparator calls {@link #register()} once the test world has loaded.
 */
public final class Checks implements CheckSet {
    @Override
    public void register() {
        ol1v3.comparator.api.Checks.register("platform", () -> ol1v3.comparator.api.Checks.result(Platform.get() != null,
            "platform " + (Platform.get() == null ? "missing" : Platform.get().loader())));

        ol1v3.comparator.api.Checks.register("map_server_ready", () -> ol1v3.comparator.api.Checks.result(ClientMap.serverHasMod,
            "server answered the map hello: " + ClientMap.serverHasMod + ", dimension " + ClientMap.dimension));

        ol1v3.comparator.api.Checks.registerWithArgument("map_has_chunks", arg -> {
            int want = Integer.parseInt(arg.trim());
            return ol1v3.comparator.api.Checks.result(ClientMap.CHUNKS.size() >= want,
                ClientMap.CHUNKS.size() + " chunks explored in " + ClientMap.dimension + " (want " + want + ")");
        });

        // a pin of each kind near the explored area, and a revealed boss landmark through the API
        ol1v3.comparator.api.Checks.register("add_test_markers", () -> {
            String[] names = {"Camp", "Old Farm", "Home", "Cave", "", "Lookout"};
            int[][] spots = {{-120, 30}, {60, -110}, {-10, 10}, {200, -60}, {150, 140}, {-260, -120}};
            for (int i = 0; i < spots.length; i++) {
                int type = i;
                int[] s = spots[i];
                String label = names[i];
                ClientMap.send(Msg.build(Msg.C_ADD_PIN, out -> {
                    out.writeInt(s[0]);
                    out.writeInt(s[1]);
                    out.writeByte(type);
                    out.writeUTF(label);
                }));
            }
            var server = Minecraft.getInstance().getSingleplayerServer();
            server.execute(() -> {
                for (ServerPlayer player : server.getPlayerList().getPlayers())
                    WayfarerMapApi.revealLandmark(player, "test:elder", player.level(), 90, 60, "wayfarer_map:boss", "The Elder");
            });
            return ol1v3.comparator.api.Checks.result(true, "asked for 6 pins and a landmark");
        });

        // java open_map <x> <z> <blocks per gui pixel>
        ol1v3.comparator.api.Checks.registerWithArgument("open_map", arg -> {
            String[] p = arg.trim().split("\\s+");
            MapScreen screen = Minecraft.getInstance().gui.screen() instanceof MapScreen open ? open : new MapScreen();
            screen.lookAt(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Float.parseFloat(p[2]));
            if (Minecraft.getInstance().gui.screen() != screen) Minecraft.getInstance().gui.setScreen(screen);
            return ol1v3.comparator.api.Checks.result(true, "map open at " + arg.trim());
        });

        ol1v3.comparator.api.Checks.register("map_painted", () -> ol1v3.comparator.api.Checks.result(RegionCache.pending() == 0,
            "regions still to paint: " + RegionCache.pending() + ", chunks " + ClientMap.CHUNKS.size()
                + ", pins " + ClientMap.pins.size() + ", landmarks " + ClientMap.landmarks.size()));
    }
}
