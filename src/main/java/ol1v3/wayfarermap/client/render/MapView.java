package ol1v3.wayfarermap.client.render;

/**
 * Where the map is looked at from: a spot in the world at the middle of the screen, blocks per gui pixel, and how far
 * the land has risen. Far out (relief 0) this is a flat map; coming closer the sheet tilts away and heights count, as
 * if leaning over a model on a table. North is always up, so drawing from north to south needs no depth buffer.
 * <p>
 * Heights are in blocks above the sea, already exaggerated.
 */
public record MapView(float midX, float midY, float screenHeight, double centerX, double centerZ, float centerHeight,
                      float zoom, float relief, float cos, float sin, float distance) {
    /** Blocks per pixel where the land starts to rise, and where it has fully risen. */
    public static final float FLAT = 1.15f, RISEN = 0.4f;
    private static final double TILT = Math.toRadians(52);
    private static final float EXAGGERATE = 1.5f;

    public static MapView of(int width, int height, double centerX, double centerZ, float centerGround, float zoom) {
        float t = Math.clamp((FLAT - zoom) / (FLAT - RISEN), 0f, 1f);
        float relief = t * t * (3 - 2 * t);
        double tilt = TILT * relief;
        return new MapView(width / 2f, height / 2f, height, centerX, centerZ, centerGround * EXAGGERATE * relief, zoom, relief,
            (float) Math.cos(tilt), (float) Math.sin(tilt), height * zoom * 1.35f);
    }

    /** The height to project for ground this many blocks above the sea. */
    public float rise(float ground) {
        return ground * EXAGGERATE * relief - centerHeight;
    }

    private float perspective(double dz, float h) {
        double toward = dz * sin + h * cos;
        return (float) (distance / Math.max(distance * 0.12, distance - toward));
    }

    /** Pixels per block at this spot. */
    public float scale(double wz, float h) {
        return perspective(wz - centerZ, h) / zoom;
    }

    public float x(double wx, double wz, float h) {
        return (float) (midX + (wx - centerX) * scale(wz, h));
    }

    public float y(double wz, float h) {
        double dz = wz - centerZ;
        return (float) (midY + (dz * cos - h * sin) * scale(wz, h));
    }

    /** The world z under a screen row, on a plane at height {@code h}. */
    public double worldZ(double sy, float h) {
        double s = (sy - midY) * zoom;
        double below = distance * cos + s * sin;
        return centerZ + (s * (distance - h * cos) + distance * h * sin) / Math.max(below, distance * 0.05);
    }

    public double worldX(double sx, double wz, float h) {
        return centerX + (sx - midX) / scale(wz, h);
    }
}
