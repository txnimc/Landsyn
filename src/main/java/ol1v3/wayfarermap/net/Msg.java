package ol1v3.wayfarermap.net;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Message kinds and small helpers to write and read a message body. */
public final class Msg {
    public static final int PROTOCOL = 5;

    // server to client
    public static final int S_HELLO = 1;
    public static final int S_RESET = 2;
    public static final int S_CHUNKS = 3;
    public static final int S_PINS = 4;
    public static final int S_MARKERS = 5;
    public static final int S_PLAYERS = 6;
    public static final int S_SETTINGS = 7;
    public static final int S_NOTICE = 8;
    public static final int S_PING = 9;
    public static final int S_GLIMPSES = 10;
    public static final int S_OUTSKIRTS = 11;
    public static final int S_INK = 12;
    public static final int S_REGIONS = 13;

    // client to server
    public static final int C_HELLO = 101;
    public static final int C_ADD_PIN = 102;
    public static final int C_REMOVE_PIN = 103;
    public static final int C_SET_VISIBLE = 104;
    public static final int C_CROSS_PIN = 105;
    public static final int C_PING = 106;
    public static final int C_EDIT_PIN = 107;
    public static final int C_TRACK_PIN = 108;
    public static final int C_DRAW = 109;
    public static final int C_ERASE = 110;
    public static final int C_TELEPORT = 111;
    /** The map a client kept itself before this server had the mod, in parts: see {@link Messages#carry}. */
    public static final int C_CARRY = 112;

    /** Parts of {@link #C_CARRY}. */
    public static final int CARRY_LAND = 0, CARRY_PINS = 1, CARRY_INK = 2, CARRY_DONE = 3;

    private Msg() {
    }

    public interface Writer {
        void write(DataOutputStream out) throws IOException;
    }

    public static MapPayload build(int kind, Writer writer) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            writer.write(out);
            out.flush();
            return new MapPayload(kind, bytes.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static DataInputStream read(MapPayload payload) {
        return new DataInputStream(new ByteArrayInputStream(payload.body()));
    }
}
