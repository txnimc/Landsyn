package ol1v3.wayfarermap.net;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Message kinds and small helpers to write and read a message body. */
public final class Msg {
    public static final int PROTOCOL = 1;

    // server to client
    public static final int S_HELLO = 1;
    public static final int S_RESET = 2;
    public static final int S_CHUNKS = 3;
    public static final int S_PINS = 4;
    public static final int S_MARKERS = 5;
    public static final int S_PLAYERS = 6;
    public static final int S_SETTINGS = 7;
    public static final int S_NOTICE = 8;

    // client to server
    public static final int C_HELLO = 101;
    public static final int C_ADD_PIN = 102;
    public static final int C_REMOVE_PIN = 103;
    public static final int C_SET_VISIBLE = 104;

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
