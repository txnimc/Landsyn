package ol1v3.wayfarermap.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The way between the world and the map: the view lifts out of the player, over their shoulder and up into a cloud;
 * behind the cloud the world is swapped for the map, which parts from the cloud close up and draws back. Closing runs
 * it the other way. {@link #at} is 0 in the body and 1 at the map; the swap is at {@link #SWAP}.
 */
public final class Dive {
    public static final float SWAP = 0.45f;
    private static final float OPEN_MS = 1250, CLOSE_MS = 1000;

    private static boolean running;
    private static boolean down;
    private static float at;
    private static long last;
    /** Set by the playtest to look at one moment. */
    private static boolean held;

    private Dive() {
    }

    /** Only under the open sky: indoors there is nowhere to rise to. */
    public static boolean possible() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.player.isSleeping() || mc.player.hurtTime > 0) return false;
        BlockPos eye = BlockPos.containing(mc.player.getEyePosition());
        return mc.level.dimensionType().hasSkyLight() && mc.level.canSeeSky(eye) && !mc.player.isUnderWater();
    }

    public static void up() {
        start(0, false);
    }

    public static void down() {
        start(1, true);
    }

    private static void start(float from, boolean goingDown) {
        running = true;
        down = goingDown;
        at = from;
        last = System.nanoTime();
        held = false;
        MapSounds.wind();
    }

    public static void stop() {
        running = false;
        held = false;
        at = 0;
    }

    /** For the playtest: freezes the dive at a moment. */
    public static void hold(float where) {
        start(where, false);
        held = true;
    }

    /** Moves on by the time since the last frame; true when it has just arrived. */
    static boolean advance() {
        if (!running || held) return false;
        long now = System.nanoTime();
        // a slow frame (the world loading in behind the cloud) must not skip the cloud
        float ms = Math.min(50f, (now - last) / 1_000_000f);
        last = now;
        at += down ? -ms / CLOSE_MS : ms / OPEN_MS;
        if (at > 0 && at < 1) return false;
        running = false;
        at = down ? 0 : 1;
        return true;
    }

    public static boolean running() {
        return running;
    }

    public static boolean goingDown() {
        return running && down;
    }

    public static float at() {
        return at;
    }

    /** Whether the world is what is on screen, seen from somewhere on the way up. */
    public static boolean inWorld() {
        return running && at < SWAP;
    }

    /** How far the map has drawn back from the cloud, 0 to 1. */
    static float reveal() {
        if (!running) return 1;
        float t = Math.clamp((at - SWAP) / (1 - SWAP), 0f, 1f);
        // slow first, so the risen land is seen before it lies down into a map
        return t * t * (3 - 2 * t);
    }

    /** How thick the cloud is. */
    static float veil() {
        if (!running) return 0;
        float off = at - SWAP;
        return off < 0 ? smooth((off + 0.30f) / 0.24f) : 1 - smooth((off - 0.03f) / 0.2f);
    }

    static float wind() {
        return running ? (float) Math.sin(Math.PI * Math.clamp(at * 1.1f, 0f, 1f)) : 0;
    }

    private static float smooth(float x) {
        float t = Math.clamp(x, 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    /** The camera's place and pitch on the way, from where it would be in the player's eyes. */
    public record Pose(Vec3 position, float yaw, float pitch) {
    }

    public static Pose pose(Entity entity, Vec3 eye, float yaw, float pitch) {
        float t = Math.clamp(at / SWAP, 0f, 1f);
        float rise = t * t * t;
        float back = smooth(t * 1.6f) * 4.2f + rise * 26;
        double a = Math.toRadians(yaw);
        // behind the right shoulder first, then up and away
        double side = Math.sin(Math.PI * Math.clamp(t * 1.3f, 0f, 1f)) * 0.9;
        Vec3 behind = new Vec3(Math.sin(a) * back - Math.cos(a) * side, smooth(t * 1.6f) * 1.3 + rise * 85, -Math.cos(a) * back - Math.sin(a) * side);
        Vec3 target = eye.add(behind);
        HitResult hit = entity.level().clip(new ClipContext(eye, target, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
        if (hit.getType() != HitResult.Type.MISS) {
            // a wall or a branch behind: stay this side of it, and go up from there
            Vec3 near = eye.lerp(hit.getLocation(), 0.8);
            target = new Vec3(near.x, Math.max(near.y, eye.y + rise * 85), near.z);
        }
        float look = smooth(t * 1.15f);
        return new Pose(target, yaw, pitch + (46 - pitch) * look);
    }
}
