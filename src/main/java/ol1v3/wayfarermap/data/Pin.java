package ol1v3.wayfarermap.data;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** A pin a player put on their map. {@code type} is an index into {@link PinType}. */
public record Pin(int id, int x, int z, int type, String label) {
    public void write(DataOutput out) throws IOException {
        out.writeInt(id);
        out.writeInt(x);
        out.writeInt(z);
        out.writeByte(type);
        out.writeUTF(label);
    }

    public static Pin read(DataInput in) throws IOException {
        return new Pin(in.readInt(), in.readInt(), in.readInt(), in.readUnsignedByte(), in.readUTF());
    }
}
