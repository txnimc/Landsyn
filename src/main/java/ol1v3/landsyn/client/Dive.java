package ol1v3.landsyn.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import ol1v3.landsyn.client.render.MapView;
import ol1v3.landsyn.client.render.RegionCache;
import org.jspecify.annotations.Nullable;

/**
 * The way between the world and the map: one camera for both, in one movement. It lifts out of the player and, all the
 * way to the map, at once turns to the north, leans over to look down and draws back. At every moment the map is seen
 * from exactly where the game's camera is ({@link #view}), so it fades in already turning with the world, its hills on
 * the real ones, and carries the movement on when the world is gone. A thin cloud drifts over the blend. Closing runs
 * it the other way. {@link #at} is 0 in the body and 1 at the map; everything eases in and out over all of it.
 */
public final class Dive {
    private static final float OPEN_MS = 1900, CLOSE_MS = 1600;
    /** From how many blocks away the map comes through, and where the world is gone: it has to be loaded that far. */
    private static final float MAP_FROM = 30, WORLD_TO = 200;
    /** Drawing back, the distance grows evenly up to about this, then by ever the same factor. */
    private static final float CLOSE = 6;
    /** It leans over to this first, and only with the rest of the way to the map's own angle: hills show best at a slant. */
    private static final float SLANT = 44;
    /** By when the camera looks straight at the middle of the map; the map is not to be seen before. */
    private static final float SETTLED = 0.34f;
    /** The map's heights are in steps of two blocks, rounded down, and name the top block, not the ground on it. */
    private static final float SURFACE = 1.5f;
    /** How fast something in the way pushes the camera in, in blocks a second. */
    private static final float SQUEEZE = 80;

    private static boolean running;
    private static boolean down;
    private static float at;
    private static long last;
    /** How fast it goes, per millisecond: turned around halfway, it swings over instead of bouncing. */
    private static float speed;
    private static float frameMs;
    private static boolean moved, arrived;
    /** The zoom at the map's end of the way, and its middle when that is not the player. */
    private static float far = 1.5f;
    private static double farX, farZ;
    private static boolean elsewhere;
    /** Which way round to the north, kept so that it cannot flip halfway. */
    private static float turn = Float.NaN;
    /** Where the game's camera would be without the dive. */
    private static Vec3 from = Vec3.ZERO;
    private static float fromYaw, fromPitch, fromFov = 70;
    private static @Nullable Eye eye;
    /** How much of the way back from the player is free of walls and trees. */
    private static float room = 1;
    /** Set by the playtest to look at one moment. */
    private static boolean held;
    /** When the dive was last going on, for {@link #clearView}. */
    private static long lastSeen;

    /** This frame's camera and the spot it looks at, for the world and the map alike; the last two are the map's, see {@link MapView}. */
    private record Eye(Vec3 middle, Vec3 position, float yaw, float pitch, float distance, float fov, float relief, float rising) {
    }

    /** The camera's place and direction on the way. */
    public record Pose(Vec3 position, float yaw, float pitch) {
    }

    private Dive() {
    }

    /** Only under the open sky: indoors there is nowhere to rise to. */
    public static boolean possible() {
        if (!ClientMap.rules().dive()) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.player.isSleeping() || mc.player.hurtTime > 0) return false;
        BlockPos eyes = BlockPos.containing(mc.player.getEyePosition());
        // over the void the map lies flat, and the flight is made for risen land: the map fades in there
        return mc.level.dimensionType().hasSkyLight() && !ClientMap.floating() && mc.level.canSeeSky(eyes) && !mc.player.isUnderWater();
    }

    public static void up(float zoom) {
        elsewhere = false;
        start(0, false, zoom);
    }

    /** From a map with this middle. */
    public static void down(float zoom, double centerX, double centerZ) {
        elsewhere = true;
        farX = centerX;
        farZ = centerZ;
        start(1, true, zoom);
    }

    private static void start(float where, boolean goingDown, float zoom) {
        running = true;
        down = goingDown;
        at = where;
        speed = pace();
        far = zoom;
        last = System.nanoTime();
        held = moved = arrived = false;
        room = 1;
        turn = Float.NaN;
        eye = null;
        MapSounds.wind();
    }

    private static float pace() {
        return down ? -1 / CLOSE_MS : 1 / OPEN_MS;
    }

    /** Back to where it came from, from wherever it is now. */
    public static void turnBack() {
        down = !down;
        if (held) last = System.nanoTime();
        held = arrived = false;
        MapSounds.wind();
    }

    public static void stop() {
        running = held = moved = arrived = false;
        at = 0;
    }

    /** For the playtest: freezes the dive at a moment. */
    public static void hold(float where) {
        elsewhere = false;
        start(where, false, far);
        held = true;
    }

    /** Once a frame, before the world's camera is set up, so the world and the map are drawn at the same moment. */
    public static void frame() {
        if (!running) return;
        move();
        moved = true;
    }

    private static void move() {
        if (held || arrived) return;
        long now = System.nanoTime();
        // a slow frame must not skip the way
        frameMs = Math.min(50f, (now - last) / 1_000_000f);
        last = now;
        speed += (pace() - speed) * (1 - (float) Math.exp(-frameMs / 90));
        at = Math.clamp(at + speed * frameMs, 0f, 1f);
        arrived = at == (down ? 0 : 1);
    }

    /** For the map's frame, after the world's; true when the dive has just arrived. */
    static boolean advance() {
        if (!running) return false;
        if (!moved) move();
        moved = false;
        if (!arrived) return false;
        running = arrived = false;
        return true;
    }

    public static boolean running() {
        return running;
    }

    public static float at() {
        return at;
    }

    /** Whether the world is still to be seen, from somewhere on the way up. */
    public static boolean inWorld() {
        return running && map() < 1;
    }

    /** How far the map has come through, 0 to 1: by how far away the land is, not by time. */
    static float map() {
        if (!running || at >= 1) return 1;
        if (at <= SETTLED) return 0;
        float to = gone(), start = to * MAP_FROM / WORLD_TO;
        return smooth((float) (Math.log(distance() / start) / Math.log(to / start))) * smooth((at - SETTLED) / 0.08f);
    }

    /** From how far away the world is gone. */
    private static float gone() {
        int loaded = Minecraft.getInstance().options.getEffectiveRenderDistance() * 16;
        return Math.min(Math.min(WORLD_TO, loaded * 0.9f), end() * 0.75f);
    }

    private static float end() {
        return MapView.distance(Minecraft.getInstance().getWindow().getGuiScaledHeight(), far);
    }

    /** How far the camera has drawn back, in blocks. */
    private static float distance() {
        float end = end();
        double folds = Math.log(1 + end / CLOSE);
        return (float) (end * Math.expm1(folds * ease((float) Math.pow(at, 0.9))) / Math.expm1(folds));
    }

    /** How thick the cloud is: one long swell, thickest where world and map are half and half. */
    static float veil() {
        if (!running || at <= 0 || at >= 1) return 0;
        double first = gone() * 0.014, t = Math.log(distance() / first) / Math.log(gone() * 6 / first);
        if (t <= 0 || t >= 1) return 0;
        double swell = Math.sin(Math.PI * t);
        return (float) (swell * swell) * smooth((1 - at) / 0.35f);
    }

    static float wind() {
        return running ? (float) Math.sin(Math.PI * Math.clamp(at * 1.1f, 0f, 1f)) : 0;
    }

    private static float smooth(float x) {
        float t = Math.clamp(x, 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    /** From 0 to 1 without a jerk at either end, and not too hurried in between. */
    private static float ease(float x) {
        float t = Math.clamp(x, 0f, 1f);
        return t * t * t * (t * (t * 6 - 15) + 10) * 0.6f + t * t * (3 - 2 * t) * 0.4f;
    }

    /** Leans over sooner than it turns: the map can only be seen from above. */
    private static float leaned() {
        return ease((float) Math.pow(at, 0.55));
    }

    /**
     * Whether land has to show at once: the game fades in chunks it draws for the first time, and from up there that is
     * most of them, as a blue haze. A little longer than the dive, or the last ones would vanish again when it ends.
     */
    public static boolean clearView() {
        long now = System.nanoTime();
        if (running) lastSeen = now;
        return running || lastSeen != 0 && now - lastSeen < 2_000_000_000L;
    }

    public static float fov(float own) {
        if (!running) return own;
        fromFov = own;
        return inWorld() ? Mth.lerp(leaned(), own, MapView.FOV) : own;
    }

    /** From where the camera would be without the dive; null when the world is not to be seen. */
    public static @Nullable Pose pose(Entity entity, float partialTicks, Vec3 position, float yaw, float pitch) {
        if (!running) return null;
        from = position;
        fromYaw = yaw;
        fromPitch = pitch;
        eye = look(entity, partialTicks);
        return inWorld() ? new Pose(eye.position, eye.yaw, eye.pitch) : null;
    }

    private static Eye look(Entity entity, float partialTicks) {
        float lean = leaned(), distance = distance(), settled = smooth(at / SETTLED);
        // round to the north by the shorter side
        float rest = Mth.wrapDegrees(180 - fromYaw);
        if (Float.isNaN(turn)) turn = rest;
        else if (rest - turn > 180) rest -= 360;
        else if (rest - turn < -180) rest += 360;
        float yaw = 180 - rest * (1 - ease(at));

        // whoever looks up at the sky still has to see the land by the time the map comes
        float pitchEnd = 90 - MapView.tilt(far);
        float slanted = Math.min(SLANT, pitchEnd), over = ease((float) Math.pow(at, 1.25));
        float pitch = Mth.lerp(over, Mth.lerp(lean, Mth.lerp(settled, fromPitch, Math.max(fromPitch, 25)), slanted), pitchEnd);
        // back along the view, but never down into the ground
        float backPitch = Mth.lerp(settled, Mth.lerp(lean, Math.max(fromPitch, 24), slanted), pitch);
        Vec3 back = Vec3.directionFromRotation(backPitch, yaw).scale(-distance);

        // the middle goes from the player's eyes to the ground at their feet, or wherever the map was
        float alone = smooth((at - 0.58f) / 0.42f), steepEnd = MapView.steepness(far);
        double x = Mth.lerp(partialTicks, entity.xo, entity.getX()), z = Mth.lerp(partialTicks, entity.zo, entity.getZ());
        if (elsewhere) {
            x = Mth.lerp(alone * alone, x, farX);
            z = Mth.lerp(alone * alone, z, farZ);
        }
        double sea = entity.level().getSeaLevel() + SURFACE;
        double y = Mth.lerp(alone, Mth.lerp(partialTicks, entity.yo, entity.getY()), sea + RegionCache.ground(x, z) * steepEnd);
        Vec3 middle = from.lerp(new Vec3(x, y, z), lean);

        // trees and walls behind: closer to the player, yet as high. Up in the open air they no longer matter
        float open = smooth((at - 0.22f) / 0.2f);
        if (open < 1) {
            float clear = 1;
            Vec3 start = middle.add(0, 0.2, 0);
            HitResult hit = entity.level().clip(new ClipContext(start, start.add(back), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
            if (hit.getType() != HitResult.Type.MISS) clear = (float) Math.min(1, hit.getLocation().distanceTo(start) * 0.85 / Math.max(0.01, back.length()));
            // nor inside of one further up: straight above the player there is only sky
            while (clear > 0 && !free(entity, middle.add(back.x * clear, back.y, back.z * clear))) clear = Math.max(0, clear - 0.08f);
            if (held) room = clear;
            else if (clear > room) room += (clear - room) * (1 - (float) Math.exp(-frameMs / 65));
            // a tree that comes into the way on the way down must not snap the camera forward
            else room = Math.max(clear, room - SQUEEZE * frameMs / 1000 / (float) Math.max(0.01, back.length()));
            float side = Mth.lerp(open, room, 1) - 1;
            middle = middle.add(back.x * side, 0, back.z * side);
        }
        // as long as the world is there the hills are as high as they are, and stand up whole
        return new Eye(middle, middle.add(back), yaw, pitch, distance, Mth.lerp(lean, fromFov, MapView.FOV),
            Mth.lerp(alone, 1, MapView.relief(far)), Mth.lerp(alone, 1, steepEnd));
    }

    private static boolean free(Entity entity, Vec3 spot) {
        return entity.level().noCollision(entity, new AABB(spot, spot).inflate(0.4));
    }

    /** The map as the game's camera would see it. */
    static MapView view(int width, int height) {
        var player = Minecraft.getInstance().player;
        if (player == null) return MapView.of(width, height, farX, farZ, 0, far);
        if (eye == null) {
            // the world has not been drawn yet
            from = player.getEyePosition();
            fromYaw = player.getYRot();
            fromPitch = player.getXRot();
            eye = look(player, 1);
        }
        float centerHeight = (float) (eye.middle.y - player.level().getSeaLevel() - SURFACE);
        return MapView.looking(width, height, eye.middle.x, eye.middle.z, centerHeight, eye.yaw, 90 - eye.pitch, eye.distance, eye.fov, eye.relief, eye.rising);
    }
}
