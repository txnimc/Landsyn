package ol1v3.wayfarermap.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import ol1v3.wayfarermap.client.render.RegionCache;


/** The key that opens the map (M by default), listed in the game's controls with the other interface keys. */
public final class MapKey {
    public static final KeyMapping KEY = new KeyMapping("key.wayfarer_map.open", InputConstants.KEY_M, KeyMapping.Category.MISC);

    private MapKey() {
    }

    public static void tick(Minecraft minecraft) {
        LocalMap.tick(minecraft);
        ClientMap.tick(minecraft);
        TrackedPin.tick(minecraft);
        // the land around is kept painted, so it is there when the map opens
        if (minecraft.player != null && minecraft.gui.screen() == null && ClientMap.ready() && ClientMap.mappable && minecraft.player.tickCount % 40 == 0)
            RegionCache.prepare(minecraft.player.getX(), minecraft.player.getZ());
        while (KEY.consumeClick()) {
            if (minecraft.gui.screen() == null && minecraft.player != null) minecraft.gui.setScreen(new MapScreen());
        }
    }
}
