package ol1v3.wayfarermap.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import ol1v3.wayfarermap.client.render.MapView;

/**
 * The way between the world and the map: one camera for both. It lifts out of the player, swings round to the north
 * and leans over to look down the way the map does; from {@link #ALIGNED} on it is exactly the map's own point of view,
 * so when the map fades in from {@link #MAP_FROM} to {@link #WORLD_TO} its hills lie on the real ones, and the two
 * draw back together. A thin cloud drifts over the blend. Closing runs it the other way. {@link #at} is 0 in the body
 * and 1 at the map.
 */
public final class Dive {
    private static final float ALIGNED = 0.42f, MAP_FROM = 0.40f, WORLD_TO = 0.62f;
    private static final float OPEN_MS = 1750, CLOSE_MS = 1450;
    /** The map's zoom when the camera has come into line with it, and how fast (in e-folds) it draws back from there. */
    private static final float NEAR = 0.17f, PULL = 4f;
    /** The map's heights are in steps of two blocks, rounded down, and name the top block, not the ground on it. */
    private static final float SURFACE = 1.5f;

    private static boolean running;
    private static boolean down;
    private static float at;
    private static long last;
    private static boolean moved, arrived;
    /** The zoom at the map's end of the way. */
    private static float far = 1.5f;
    /** Where the player stands this frame, between ticks. */
    private static double x, z;
    private static float feet;
    /** How much of the way back from the player is free of walls and trees. */
    private static float room = 1;
    /** How fast something in the way pushes the camera in, in blocks a second. */
    private static final float SQUEEZE = 80;
    private static float frameMs;
    /** Set by the playtest to look at one moment. */
    private static boolean held;
    /** When the dive was last going on, for {@link #clearView}. */
    private static long lastSeen;

    private Dive() {
    }

    /** Only under the open sky: indoors there is nowhere to rise to. */
    public static boolean possible() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.player.isSleeping() || mc.player.hurtTime > 0) return false;
        BlockPos eye = BlockPos.containing(mc.player.getEyePosition());
        return mc.level.dimensionType().hasSkyLight() && mc.level.canSeeSky(eye) && !mc.player.isUnderWater();
    }

    public static void up(float zoom) {
        start(0, false, zoom);
    }

    public static void down(float zoom) {
        start(1, true, zoom);
    }

    private static void start(float from, boolean goingDown, float zoom) {
        running = true;
        down = goingDown;
        at = from;
        far = zoom;
        last = System.nanoTime();
        held = moved = arrived = false;
        room = 1;
        place(Minecraft.getInstance().player, 1);
        MapSounds.wind();
    }

    public static void stop() {
        running = held = moved = arrived = false;
        at = 0;
    }

    /** For the playtest: freezes the dive at a moment. */
    public static void hold(float where) {
        start(where, false, far);
        held = true;
    }

    private static void place(Entity entity, float partialTicks) {
        if (entity == null) return;
        x = Mth.lerp(partialTicks, entity.xo, entity.getX());
        z = Mth.lerp(partialTicks, entity.zo, entity.getZ());
        var level = entity.level();
        feet = (float) Mth.lerp(partialTicks, entity.yo, entity.getY()) - level.getSeaLevel() - SURFACE;
    }

    /** Once a frame, before the world's camera is set up, so the world and the map are drawn at the same moment. */
    public static void frame(Entity entity, float partialTicks) {
        if (!running) return;
        place(entity, partialTicks);
        move();
        moved = true;
    }

    private static void move() {
        if (held || arrived) return;
        long now = System.nanoTime();
        // a slow frame must not skip the way
        float ms = Math.min(50f, (now - last) / 1_000_000f);
        last = now;
        frameMs = ms;
        at += down ? -ms / CLOSE_MS : ms / OPEN_MS;
        if (at > 0 && at < 1) return;
        at = down ? 0 : 1;
        arrived = true;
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
        return running && at < WORLD_TO;
    }

    static double x() {
        return x;
    }

    static double z() {
        return z;
    }

    /** How far the map has come through, 0 to 1. */
    static float map() {
        return running ? smooth((at - MAP_FROM) / (WORLD_TO - MAP_FROM)) : 1;
    }

    /** 0 as long as the world is there, then to 1: what is the map's own (its middle, its steeper hills) comes in with it. */
    static float alone() {
        return running ? smooth((at - WORLD_TO) / (1 - WORLD_TO)) : 1;
    }

    /** The height the view turns around, in blocks above the sea as the map counts: the player's, at last the map's ground. */
    static float ground(float painted) {
        return Mth.lerp(alone(), feet, painted);
    }

    /** The map's zoom on the way; for the world's camera, its distance. */
    static float zoom() {
        float near = Math.min(NEAR, far * 0.7f);
        float folds = (float) Math.log(far / near);
        float m = Math.clamp(PULL * (1 - ALIGNED) / folds, 0.3f, 2.5f);
        if (at >= ALIGNED) {
            // keeps the speed it comes with, then settles
            float t = Math.clamp((at - ALIGNED) / (1 - ALIGNED), 0f, 1f);
            return near * (float) Math.exp(folds * (t * t * t * (m - 2) + t * t * (3 - 2 * m) + t * m));
        }
        float speed = Math.max(1.5f, m * folds / (1 - ALIGNED) * ALIGNED);
        return near * (float) Math.pow(at / ALIGNED, speed);
    }

    /** How thick the cloud is. */
    static float veil() {
        if (!running) return 0;
        // one long swell, thickest where world and map are half and half
        return 0.85f * (at < 0.51f ? smooth((at - 0.18f) / 0.33f) : 1 - smooth((at - 0.51f) / 0.36f));
    }

    static float wind() {
        return running ? (float) Math.sin(Math.PI * Math.clamp(at * 1.1f, 0f, 1f)) : 0;
    }

    private static float smooth(float x) {
        float t = Math.clamp(x, 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    /** How far the camera has turned from the player's view into the map's. */
    private static float turned() {
        float t = Math.clamp(at / ALIGNED, 0f, 1f);
        return t * t * t * (t * (t * 6 - 15) + 10);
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
        return inWorld() ? Mth.lerp(turned(), own, MapView.FOV) : own;
    }

    /** The camera's place and direction on the way. */
    public record Pose(Vec3 position, float yaw, float pitch) {
    }

    /** From where the camera would be without the dive. */
    public static Pose pose(Entity entity, Vec3 from, float yaw, float pitch) {
        float w = turned();
        MapView map = MapView.of(1, Minecraft.getInstance().getWindow().getGuiScaledHeight(), x, z, feet, zoom(), 1);
        float mapPitch = 90 - map.tilt();
        // round to the north by the shorter side
        float newYaw = yaw + Mth.wrapDegrees(180 - yaw) * w;
        float newPitch = Mth.lerp(w, pitch, mapPitch);
        // back along the view, but never down into the ground when looking up
        Vec3 back = Vec3.directionFromRotation(Mth.lerp(w, Math.max(pitch, 24), mapPitch), newYaw).scale(-map.distance());
        Vec3 middle = from.lerp(new Vec3(x, entity.level().getSeaLevel() + SURFACE + map.centerHeight(), z), w);
        // trees and walls behind: closer to the player, yet as high. Out in the open air they no longer matter
        float clear = 1;
        if (w < 1) {
            HitResult hit = entity.level().clip(new ClipContext(middle, middle.add(back), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
            if (hit.getType() != HitResult.Type.MISS) clear = (float) Math.min(1, hit.getLocation().distanceTo(middle) * 0.85 / Math.max(0.01, back.length()));
        }
        if (held) room = clear;
        else if (clear > room) room += (clear - room) * (1 - (float) Math.exp(-frameMs / 65));
        // a tree that comes into the way on the way down must not snap the camera forward
        else room = Math.max(clear, room - SQUEEZE * frameMs / 1000 / (float) Math.max(0.01, back.length()));
        float side = Mth.lerp(smooth(w * 1.4f - 0.4f), room, 1);
        return new Pose(middle.add(back.x * side, back.y, back.z * side), newYaw, newPitch);
    }
}
