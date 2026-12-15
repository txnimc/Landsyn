package ol1v3.wayfarermap.data;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** The explored chunks of one dimension. */
public final class ExploredArea {
    public final Long2ObjectOpenHashMap<ChunkSummary> chunks = new Long2ObjectOpenHashMap<>();

    public ChunkSummary get(int x, int z) {
        return chunks.get(ChunkKey.of(x, z));
    }

    /** True when the chunk was new or changed. */
    public boolean put(int x, int z, ChunkSummary summary) {
        ChunkSummary old = chunks.put(ChunkKey.of(x, z), summary);
        return !summary.sameAs(old);
    }

    /** Copies in what this area does not have yet; returns how many chunks were new. */
    public int mergeFrom(ExploredArea other) {
        int added = 0;
        for (Long2ObjectMap.Entry<ChunkSummary> e : other.chunks.long2ObjectEntrySet()) {
            if (chunks.putIfAbsent(e.getLongKey(), e.getValue()) == null) added++;
        }
        return added;
    }

    public void write(DataOutput out) throws IOException {
        // biome ids once each
        java.util.Map<String, Integer> palette = new java.util.LinkedHashMap<>();
        for (ChunkSummary s : chunks.values()) palette.putIfAbsent(s.biome, palette.size());
        out.writeInt(palette.size());
        for (String biome : palette.keySet()) out.writeUTF(biome);
        out.writeInt(chunks.size());
        for (Long2ObjectMap.Entry<ChunkSummary> e : chunks.long2ObjectEntrySet()) {
            out.writeLong(e.getLongKey());
            out.writeShort(palette.get(e.getValue().biome));
            out.write(e.getValue().data);
        }
    }

    public static ExploredArea read(DataInput in) throws IOException {
        ExploredArea area = new ExploredArea();
        int paletteSize = in.readInt();
        String[] palette = new String[paletteSize];
        for (int i = 0; i < paletteSize; i++) palette[i] = in.readUTF();
        int count = in.readInt();
        for (int i = 0; i < count; i++) {
            long key = in.readLong();
            String biome = palette[in.readUnsignedShort()];
            byte[] data = new byte[ChunkSummary.SIZE];
            in.readFully(data);
            area.chunks.put(key, new ChunkSummary(biome, data));
        }
        return area;
    }
}
