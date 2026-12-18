package ol1v3.wayfarermap.data;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** A pin a player put on their map. {@code type} is an index into {@link PinType}; a crossed one is done with. */
public record Pin(int id, int x, int z, int type, String label, boolean crossed) {
    public void write(DataOutput out) throws IOException {
        out.writeInt(id);
        out.writeInt(x);
        out.writeInt(z);
        out.writeByte(type);
        out.writeUTF(label);
        out.writeBoolean(crossed);
    }

    public static Pin read(DataInput in) throws IOException {
        return read(in, true);
    }

    /** {@code hasCrossed}: false for maps saved before pins could be crossed off. */
    public static Pin read(DataInput in, boolean hasCrossed) throws IOException {
        return new Pin(in.readInt(), in.readInt(), in.readInt(), in.readUnsignedByte(), in.readUTF(), hasCrossed && in.readBoolean());
    }

    public Pin withCrossed(boolean value) {
        return new Pin(id, x, z, type, label, value);
    }
}
