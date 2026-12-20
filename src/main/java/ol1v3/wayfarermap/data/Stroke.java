package ol1v3.wayfarermap.data;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** One line drawn on a map in ink: x, z and how wide it is there, in blocks, for every point. */
public record Stroke(int id, float[] points) {
    public static final int MOST_POINTS = 600;

    public int size() {
        return points.length / 3;
    }

    public float x(int i) {
        return points[i * 3];
    }

    public float z(int i) {
        return points[i * 3 + 1];
    }

    public float width(int i) {
        return points[i * 3 + 2];
    }

    public Stroke withId(int other) {
        return new Stroke(other, points);
    }

    /** Whether it can be kept: a client may send anything. */
    public boolean sound() {
        if (size() < 2 || size() > MOST_POINTS) return false;
        for (float f : points) if (!Float.isFinite(f) || Math.abs(f) > 3.1e7f) return false;
        for (int i = 0; i < size(); i++) if (width(i) < 0 || width(i) > 400) return false;
        return true;
    }

    public void write(DataOutput out) throws IOException {
        out.writeInt(id);
        out.writeShort(size());
        for (float f : points) out.writeFloat(f);
    }

    public static Stroke read(DataInput in) throws IOException {
        int id = in.readInt();
        float[] points = new float[in.readUnsignedShort() * 3];
        for (int i = 0; i < points.length; i++) points[i] = in.readFloat();
        return new Stroke(id, points);
    }
}
