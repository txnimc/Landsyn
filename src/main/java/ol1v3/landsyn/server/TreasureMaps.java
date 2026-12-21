package ol1v3.landsyn.server;

import java.util.Map;
import net.minecraft.core.BlockPos;
//? if >=1.21 {
import net.minecraft.core.component.DataComponents;
//?}
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
//? if >=1.21 {
import net.minecraft.world.item.component.MapDecorations;
//?}
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/** Treasure and explorer maps a player carries: the place they mark is copied onto the player's own map, in pencil. */
public final class TreasureMaps {
    /** What vanilla's explorer maps mark with each sign; anything else becomes a plain cross. */
    private static final Map<String, String> STRUCTURES = Map.ofEntries(
        Map.entry("minecraft:mansion", "minecraft:mansion"), Map.entry("minecraft:monument", "minecraft:monument"),
        Map.entry("minecraft:village_desert", "minecraft:village_desert"), Map.entry("minecraft:village_plains", "minecraft:village_plains"),
        Map.entry("minecraft:village_savanna", "minecraft:village_savanna"), Map.entry("minecraft:village_snowy", "minecraft:village_snowy"),
        Map.entry("minecraft:village_taiga", "minecraft:village_taiga"), Map.entry("minecraft:jungle_temple", "minecraft:jungle_pyramid"),
        Map.entry("minecraft:swamp_hut", "minecraft:swamp_hut"), Map.entry("minecraft:trial_chambers", "minecraft:trial_chambers"),
        Map.entry("minecraft:ancient_city", "minecraft:ancient_city"), Map.entry("minecraft:desert_pyramid", "minecraft:desert_pyramid"),
        Map.entry("minecraft:mineshaft", "minecraft:mineshaft"), Map.entry("minecraft:ocean_ruin_warm", "minecraft:ocean_ruin_warm"));

    private TreasureMaps() {
    }

    public static void look(Player player, PlayerMap map, String dim) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) continue;
            //? if >=1.21 {
            MapDecorations marks = stack.get(DataComponents.MAP_DECORATIONS);
            if (marks == null || marks.decorations().isEmpty()) continue;
            //?} else {
            /*net.minecraft.nbt.CompoundTag tag = stack.getTag();
            if (tag == null || !tag.contains("Decorations", 9)) continue;
            *///?}
            var data = net.minecraft.world.item.MapItem.getSavedData(stack, player.level());
            // the other side of a portal does not say where a place in this dimension is
            String where = data == null ? Level.OVERWORLD.identifier().toString() : data.dimension.identifier().toString();
            //? if >=1.21 {
            for (MapDecorations.Entry mark : marks.decorations().values()) {
                Identifier type = mark.type().unwrapKey().map(key -> key.identifier()).orElse(null);
                if (type == null) continue;
                int x = (int) Math.floor(mark.x()), z = (int) Math.floor(mark.z());
            //?} else {
            /*for (net.minecraft.nbt.Tag entry : tag.getList("Decorations", 10)) {
                net.minecraft.nbt.CompoundTag mark = (net.minecraft.nbt.CompoundTag) entry;
                String type = "minecraft:" + net.minecraft.world.level.saveddata.maps.MapDecoration.Type.byIcon(mark.getByte("type")).name().toLowerCase(java.util.Locale.ROOT);
                int x = (int) Math.floor(mark.getDouble("x")), z = (int) Math.floor(mark.getDouble("z"));
            *///?}
                String structure = STRUCTURES.get(type.toString());
                String id = structure == null ? "treasure@" + x + "," + z : Discoveries.structureId(structure, ChunkPos.containing(new BlockPos(x, 0, z)));
                String icon = structure == null ? "sketch/treasure" : "structure/" + structure;
                if (map.addRumour(id, where, x, z, x, z, icon, "") && where.equals(dim))
                    player.sendOverlayMessage(Component.translatable("landsyn.treasure"));
            }
        }
    }
}
