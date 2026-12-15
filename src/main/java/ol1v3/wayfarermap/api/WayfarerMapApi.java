package ol1v3.wayfarermap.api;

import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import ol1v3.wayfarermap.data.Landmark;
import ol1v3.wayfarermap.server.ServerMaps;

/**
 * For other mods and games built on this one: put earned places on a player's map. Server thread only.
 * <p>
 * A landmark has an id of your choosing (revealing the same id again moves or relabels it), a position and an icon:
 * {@code wayfarer_map:boss}, {@code wayfarer_map:ruin}, {@code wayfarer_map:portal}, or your own
 * {@code <namespace>:<path>}, read from {@code assets/<namespace>/textures/gui/wayfarer_map/<path>.png} (white on
 * transparent, square). The label is shown under the icon.
 */
public final class WayfarerMapApi {
    private WayfarerMapApi() {
    }

    public static void revealLandmark(ServerPlayer player, String id, ServerLevel level, int x, int z, String icon, String label) {
        ServerMaps.reveal(player, new Landmark(id, level.dimension().identifier().toString(), x, z, icon, label));
    }

    public static void forgetLandmark(ServerPlayer player, String id) {
        ServerMaps.forget(player, id);
    }

    public static List<Landmark> landmarks(ServerPlayer player) {
        return List.copyOf(ServerMaps.map(player).landmarks);
    }

    /** Whether the player has seen the chunk at these block coordinates. */
    public static boolean hasExplored(ServerPlayer player, ServerLevel level, int blockX, int blockZ) {
        return ServerMaps.map(player).area(level.dimension().identifier().toString()).get(blockX >> 4, blockZ >> 4) != null;
    }
}
