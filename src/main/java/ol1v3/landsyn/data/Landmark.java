package ol1v3.landsyn.data;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/**
 * A place a game or mod revealed on a player's map through the API (a boss altar, a ruin). {@code icon} is an icon
 * id: {@code landsyn:boss} and the others under {@code textures/gui/icons/}, or any namespaced texture of a
 * resource pack at {@code <namespace>:textures/gui/landsyn/<path>.png}.
 */
public record Landmark(String id, String dimension, int x, int z, String icon, String label) {
    public void write(DataOutput out) throws IOException {
        out.writeUTF(id);
        out.writeUTF(dimension);
        out.writeInt(x);
        out.writeInt(z);
        out.writeUTF(icon);
        out.writeUTF(label);
    }

    public static Landmark read(DataInput in) throws IOException {
        return new Landmark(ol1v3.landsyn.Migration.id(in.readUTF()), in.readUTF(), in.readInt(), in.readInt(), ol1v3.landsyn.Migration.id(in.readUTF()), in.readUTF());
    }
}
