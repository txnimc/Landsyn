package ol1v3.wayfarermap.api;

import java.util.Collection;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Says which areas a player sees on their map of a dimension. Asked about every two seconds for each player whose
 * client has the mod, on the server thread; the map sends only what changed and keeps nothing. Build the
 * {@link MapRegion}s when your own data changes, not here.
 */
@FunctionalInterface
public interface RegionSource {
    Collection<MapRegion> regions(ServerPlayer player, ServerLevel level);
}
