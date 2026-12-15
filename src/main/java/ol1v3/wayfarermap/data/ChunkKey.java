package ol1v3.wayfarermap.data;

/** Chunk coordinates packed into a long, as the game does. */
public final class ChunkKey {
    private ChunkKey() {
    }

    public static long of(int x, int z) {
        return (x & 0xFFFFFFFFL) | ((z & 0xFFFFFFFFL) << 32);
    }

    public static int x(long key) {
        return (int) key;
    }

    public static int z(long key) {
        return (int) (key >>> 32);
    }
}
