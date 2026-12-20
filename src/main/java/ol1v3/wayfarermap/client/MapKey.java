package ol1v3.wayfarermap.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import ol1v3.wayfarermap.client.render.RegionCache;


/** The key that opens the map (M by default), listed in the game's controls with the other interface keys. */
public final class MapKey {
    public static final KeyMapping KEY = new KeyMapping("key.wayfarer_map.open", InputConstants.KEY_M, KeyMapping.Category.MISC);

    private MapKey() {
    }

    /** Where a pack asks for an item to open the map: whether it is there, and if not, says so. */
    public static boolean carriesMap(Player player) {
        String wanted = ClientMap.rules().item();
        if (wanted.isEmpty() || player.isSpectator()) return true;
        boolean tag = wanted.startsWith("#");
        Identifier id = Identifier.tryParse(tag ? wanted.substring(1) : wanted);
        if (id == null) return true;
        Component name;
        if (tag) {
            TagKey<Item> key = TagKey.create(Registries.ITEM, id);
            if (player.getInventory().contains(stack -> stack.is(key))) return true;
            var items = BuiltInRegistries.ITEM.get(key);
            if (items.isEmpty() || items.get().size() == 0) return true;
            name = new ItemStack(items.get().get(0).value()).getHoverName();
        } else {
            Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
            if (item == null || player.getInventory().contains(stack -> stack.is(item))) return true;
            name = new ItemStack(item).getHoverName();
        }
        player.sendOverlayMessage(Component.translatable("wayfarer_map.needs", name));
        return false;
    }

    public static void tick(Minecraft minecraft) {
        LocalMap.tick(minecraft);
        ClientMap.tick(minecraft);
        TrackedPin.tick(minecraft);
        // the land around is kept painted, so it is there when the map opens
        if (minecraft.player != null && minecraft.gui.screen() == null && ClientMap.ready() && ClientMap.mappable && minecraft.player.tickCount % 40 == 0)
            RegionCache.prepare(minecraft.player.getX(), minecraft.player.getZ());
        while (KEY.consumeClick()) {
            if (minecraft.gui.screen() == null && minecraft.player != null && carriesMap(minecraft.player)) minecraft.gui.setScreen(new MapScreen());
        }
    }
}
