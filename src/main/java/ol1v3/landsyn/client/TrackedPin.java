package ol1v3.landsyn.client;

//? if >=1.21.6 {
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.waypoints.TrackedWaypoint;
import net.minecraft.world.waypoints.Waypoint;
import net.minecraft.world.waypoints.WaypointStyleAssets;
import ol1v3.landsyn.Landsyn;
import ol1v3.landsyn.data.Pin;
import ol1v3.landsyn.data.PinType;

/// The one pin the player follows, on the game's own locator bar.
public final class TrackedPin {
    private static final UUID ID = UUID.nameUUIDFromBytes("landsyn:tracked_pin".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static boolean shown;

    private TrackedPin() {
    }

    static void clear() {
        shown = false;
    }

    static void tick(Minecraft minecraft) {
        var player = minecraft.player;
        if (player == null) return;
        Pin pin = null;
        for (Pin p : ClientMap.pins) if (p.id() == ClientMap.tracked) pin = p;
        var bar = player.connection.getWaypointManager();
        if (pin == null) {
            if (shown) bar.untrackWaypoint(TrackedWaypoint.empty(ID));
            shown = false;
            return;
        }
        Waypoint.Icon icon = new Waypoint.Icon();
        icon.style = ResourceKey.create(WaypointStyleAssets.ROOT_ID, Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "pin_" + PinType.of(pin.type()).id));
        icon.color = Optional.of(0xFFFFFFFF);
        // level with the eye: a map knows no heights, so the bar shows no arrow up or down
        bar.trackWaypoint(TrackedWaypoint.setPosition(ID, icon, new Vec3i(pin.x(), (int) Math.floor(player.getEyeY()), pin.z())));
        shown = true;
    }
}
//?} else {
/*import net.minecraft.client.Minecraft;

/// Before the locator bar (1.21.6) a held compass points to the followed pin instead (CompassMixin).
public final class TrackedPin {
    private TrackedPin() {
    }

    static void clear() {
    }

    static void tick(Minecraft minecraft) {
    }

    /// Where a held compass points: the followed pin when it is in this dimension, else null (spawn, as ever).
    public static net.minecraft.core.@org.jspecify.annotations.Nullable GlobalPos compassTarget(net.minecraft.world.level.Level level) {
        if (ClientMap.tracked == 0 || !ClientMap.dimension.equals(level.dimension().location().toString())) return null;
        for (ol1v3.landsyn.data.Pin pin : ClientMap.pins) {
            if (pin.id() == ClientMap.tracked)
                return net.minecraft.core.GlobalPos.of(level.dimension(), new net.minecraft.core.BlockPos(pin.x(), level.getSeaLevel(), pin.z()));
        }
        return null;
    }
}
*///?}
