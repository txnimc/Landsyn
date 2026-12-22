package ol1v3.landsyn.client.render;

/**
 * Where the map is looked at from: a real camera {@link #distance} blocks from a spot in the world that is in the
 * middle of the screen, {@link #tilt} degrees off straight down. Far out (relief 0) that is a flat map; coming closer
 * the sheet tilts away and the land rises, as if leaning over a model on a table. A map at rest has north up; during
 * the {@link ol1v3.landsyn.client.Dive} it has the direction of the game's own camera, which looks at the same spot
 * from the same place, so the two pictures lie on each other whatever the camera does.
 * <p>
 * Heights are in blocks above the sea, already exaggerated.
 *
 * @param zoom   blocks per gui pixel in the middle of the screen
 * @param relief how far the land has risen, 0 to 1: how it is painted and lit
 * @param rising what its heights are multiplied by
 * @param yaw    the direction looked in, as the game counts: 180 is north
 * @param rightX the direction to the right of the screen, in the world
 */
public record MapView(float midX, float midY, double centerX, double centerZ, float centerHeight, float zoom, float relief, float rising,
                      float yaw, double rightX, double rightZ, float tilt, float cos, float sin, float distance) {
    /** Blocks per pixel where the land starts to rise, and where it has fully risen. */
    public static final float FLAT = 1.15f, RISEN = 0.4f;
    private static final float TILT = 52;
    private static final float EXAGGERATE = 1.5f;
    /** How far off the camera of a map at rest is, in screen heights, and the field of view that makes, in degrees. */
    private static final float FOCAL = 1.35f;
    public static final float FOV = (float) Math.toDegrees(2 * Math.atan(0.5 / FOCAL));

    /** A map at rest. */
    public static MapView of(int width, int height, double centerX, double centerZ, float centerGround, float zoom) {
        return looking(width, height, centerX, centerZ, centerGround * steepness(zoom), 180, tilt(zoom), distance(height, zoom), FOV, relief(zoom), steepness(zoom));
    }

    /** Any other view. */
    public static MapView looking(int width, int height, double centerX, double centerZ, float centerHeight, float yaw, float tilt, float distance, float fov,
                                  float relief, float rising) {
        double lean = Math.toRadians(tilt), turn = Math.toRadians(yaw);
        float zoom = (float) (distance * 2 * Math.tan(Math.toRadians(fov) / 2) / height);
        // exactly, for a map at rest
        double rightX = yaw == 180 ? 1 : -Math.cos(turn), rightZ = yaw == 180 ? 0 : -Math.sin(turn);
        return new MapView(width / 2f, height / 2f, centerX, centerZ, centerHeight, zoom, relief, rising, yaw, rightX, rightZ, tilt,
            (float) Math.cos(lean), (float) Math.sin(lean), distance);
    }

    /** How far the land has risen on a map at rest. */
    public static float relief(float zoom) {
        // under a roof the land lies flat: its floors and ledges stand up as a jumble; islands over the void too, which
        // would stand on walls down to the bottom of the world
        if (ol1v3.landsyn.client.ClientMap.layered() || ol1v3.landsyn.client.ClientMap.floating()) return 0;
        float t = Math.clamp((FLAT - zoom) / (FLAT - RISEN), 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    public static float tilt(float zoom) {
        return TILT * relief(zoom);
    }

    /** What heights are multiplied by on a map at rest. */
    public static float steepness(float zoom) {
        return EXAGGERATE * relief(zoom);
    }

    public static float distance(int height, float zoom) {
        return height * zoom * FOCAL;
    }

    /** The height to project for ground this many blocks above the sea. */
    public float rise(float ground) {
        return ground * rising - centerHeight;
    }

    // ---- the world to the screen: first turned, so that "across" is to the right and "near" down the sheet ----

    private double across(double wx, double wz) {
        return (wx - centerX) * rightX + (wz - centerZ) * rightZ;
    }

    private double near(double wx, double wz) {
        return (wz - centerZ) * rightX - (wx - centerX) * rightZ;
    }

    private float perspective(double near, float h) {
        return (float) (distance / Math.max(distance * 0.12, distance - near * sin - h * cos));
    }

    /** Pixels per block at this spot. */
    public float scale(double wx, double wz, float h) {
        return perspective(near(wx, wz), h) / zoom;
    }

    public float x(double wx, double wz, float h) {
        return (float) (midX + across(wx, wz) * scale(wx, wz, h));
    }

    public float y(double wx, double wz, float h) {
        double near = near(wx, wz);
        return (float) (midY + (near * cos - h * sin) * perspective(near, h) / zoom);
    }

    /** The spot in the world (x, z) under a point of the screen, on a plane at height {@code h}. */
    public double[] world(double sx, double sy, float h) {
        double s = (sy - midY) * zoom;
        double below = distance * cos + s * sin;
        double near = (s * (distance - h * cos) + distance * h * sin) / Math.max(below, distance * 0.05);
        double across = (sx - midX) * zoom / perspective(near, h);
        return new double[] {centerX + across * rightX - near * rightZ, centerZ + across * rightZ + near * rightX};
    }

    // ---- what is in front of what ----

    /** Whether the land is drawn in strips along z, not along x: whichever lies more across the view. */
    public boolean stripsAlongZ() {
        return Math.abs(rightZ) > Math.abs(rightX) + 1e-6;
    }

    /** Whether strips come nearer with growing coordinates (looking north they do: the south is near). */
    public boolean nearerUp() {
        return stripsAlongZ() ? rightZ < 0 : rightX > 0;
    }

    /** Where the camera stands along the strips: what is closer to it is drawn over what is further to the sides. */
    public double standing() {
        return stripsAlongZ() ? centerZ + rightX * distance * sin : centerX - rightZ * distance * sin;
    }
}
