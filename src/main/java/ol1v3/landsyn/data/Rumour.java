package ol1v3.landsyn.data;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/**
 * A place a player has only heard of. The sketch on the map stands at {@code sketchX, sketchZ}, some way off from the
 * real spot, which stays on the server. Coming near the real spot turns the rumour into a landmark.
 */
public record Rumour(String id, String dimension, int x, int z, int sketchX, int sketchZ, String icon, String label) {
    public void write(DataOutput out) throws IOException {
        out.writeUTF(id);
        out.writeUTF(dimension);
        out.writeInt(x);
        out.writeInt(z);
        out.writeInt(sketchX);
        out.writeInt(sketchZ);
        out.writeUTF(icon);
        out.writeUTF(label);
    }

    public static Rumour read(DataInput in) throws IOException {
        return new Rumour(ol1v3.landsyn.Migration.id(in.readUTF()), in.readUTF(), in.readInt(), in.readInt(), in.readInt(), in.readInt(), ol1v3.landsyn.Migration.id(in.readUTF()), in.readUTF());
    }

    /** What the client may know of it. */
    public Landmark sketch() {
        return new Landmark(id, dimension, sketchX, sketchZ, icon, label);
    }
}
