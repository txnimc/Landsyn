package ol1v3.wayfarermap.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;


/** The key that opens the map (M by default), listed in the game's controls with the other interface keys. */
public final class MapKey {
    public static final KeyMapping KEY = new KeyMapping("key.wayfarer_map.open", InputConstants.KEY_M, KeyMapping.Category.MISC);

    private MapKey() {
    }

    public static void tick(Minecraft minecraft) {
        while (KEY.consumeClick()) {
            if (minecraft.gui.screen() == null && minecraft.player != null) minecraft.gui.setScreen(new MapScreen());
        }
    }
}
