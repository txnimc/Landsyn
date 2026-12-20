package ol1v3.wayfarermap.client;

import ol1v3.wayfarermap.data.Stroke;
import org.jspecify.annotations.Nullable;

/**
 * The pen in the player's hand. Its nib does not sit on the cursor, it glides after it, so a shaky hand still makes a
 * flowing line; it leaves less ink the faster it goes and more along its slant than across it; and it is set down and
 * lifted off, which draws both ends out to a point.
 */
final class InkPen {
    interface Paper {
        /** The spot in the world under a point of the screen. */
        double[] at(double x, double y);
    }

    /** How quickly the nib follows, per second; twice, one after the other. */
    private static final float FOLLOW = 34;
    /** In pixels: the widest line, the thinnest, how far apart points are, and how long the ends are. */
    private static final float WIDE = 4.1f, THIN = 0.9f, APART = 1.6f, DOWN = 11, OFF = 20;
    /** Pixels a second at which the line is at its thinnest. */
    private static final float FAST = 950;

    private double handX, handY, nibX, nibY, lastX, lastY;
    private float width, speed, length;
    private float[] points = new float[256 * 3], along = new float[256];
    private int count;
    private long last;
    private boolean lifted;
    private long liftedAt;
    private final float zoom;

    InkPen(double x, double y, float zoom, Paper paper) {
        handX = nibX = lastX = x;
        handY = nibY = lastY = y;
        this.zoom = zoom;
        width = WIDE * 0.7f;
        last = System.nanoTime();
        add(paper);
    }

    void lift() {
        lifted = true;
        liftedAt = System.nanoTime();
    }

    /** Once a frame, with the cursor; true when the pen is off the paper and the line is done. */
    boolean move(double cursorX, double cursorY, Paper paper) {
        long now = System.nanoTime();
        float seconds = Math.min(0.05f, (now - last) / 1e9f);
        last = now;
        advance(cursorX, cursorY, seconds, paper);
        if (!lifted) return false;
        return Math.hypot(cursorX - nibX, cursorY - nibY) < 0.6 || now - liftedAt > 300_000_000L || full();
    }

    /** In small steps, so a slow frame draws the same curve as several quick ones. */
    void advance(double cursorX, double cursorY, float seconds, Paper paper) {
        int steps = Math.max(1, (int) Math.ceil(seconds / 0.003f));
        float dt = seconds / steps, k = 1 - (float) Math.exp(-dt * FOLLOW);
        for (int i = 0; i < steps && !full(); i++) {
            handX += (cursorX - handX) * k;
            handY += (cursorY - handY) * k;
            double dx = (handX - nibX) * k, dy = (handY - nibY) * k;
            nibX += dx;
            nibY += dy;
            float way = (float) Math.hypot(dx, dy);
            length += way;
            speed += (way / Math.max(dt, 1e-4f) - speed) * (1 - (float) Math.exp(-dt * 18));
            float quick = Math.clamp(speed / FAST, 0f, 1f);
            // a nib cut at a slant: broad going down to the right, narrow across it
            float slant = way < 1e-4f ? 0.5f : (float) Math.abs(Math.sin(Math.atan2(dy, dx) + 0.7));
            float wanted = (WIDE + (THIN - WIDE) * (float) Math.sqrt(quick)) * (0.48f + 0.62f * slant);
            width += (wanted - width) * (1 - (float) Math.exp(-dt * 14));
            if (Math.hypot(nibX - lastX, nibY - lastY) >= APART) add(paper);
        }
    }

    private boolean full() {
        return count >= Stroke.MOST_POINTS - 4;
    }

    private void add(Paper paper) {
        if (count + 1 >= along.length) {
            points = java.util.Arrays.copyOf(points, points.length * 2);
            along = java.util.Arrays.copyOf(along, along.length * 2);
        }
        double[] at = paper.at(nibX, nibY);
        points[count * 3] = (float) at[0];
        points[count * 3 + 1] = (float) at[1];
        points[count * 3 + 2] = width * zoom;
        along[count++] = length;
        lastX = nibX;
        lastY = nibY;
    }

    /** The line as it is now; null while there is nothing to see. */
    @Nullable Stroke line() {
        if (count < 2) return null;
        float[] out = java.util.Arrays.copyOf(points, count * 3);
        float end = along[count - 1], down = Math.min(DOWN, end * 0.35f), off = Math.min(OFF, end * 0.45f);
        for (int i = 0; i < count; i++)
            out[i * 3 + 2] *= ease((along[i] + 0.8f) / Math.max(down, 0.1f)) * ease((end - along[i]) / Math.max(off, 0.1f));
        return new Stroke(0, out);
    }

    /** The finished line. A tap leaves a drop. */
    Stroke finish(Paper paper) {
        if (length >= 3) {
            add(paper);
            return line();
        }
        float[] drop = new float[15];
        for (int i = 0; i < 5; i++) {
            double[] at = paper.at(nibX + (i - 2) * 0.75, nibY + (i - 2) * 0.6);
            drop[i * 3] = (float) at[0];
            drop[i * 3 + 1] = (float) at[1];
            drop[i * 3 + 2] = zoom * 3.6f * (float) Math.sqrt(Math.max(0, 1 - (i - 2) * (i - 2) / 4.2f));
        }
        return new Stroke(0, drop);
    }

    private static float ease(float x) {
        return (float) Math.sin(Math.clamp(x, 0f, 1f) * Math.PI / 2);
    }
}
