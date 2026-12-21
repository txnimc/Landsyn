package ol1v3.landsyn.client.legacy;

//? if <1.21 {
/*import com.mojang.blaze3d.vertex.BufferBuilder;

/// The newer game's vertex calls, written to the older builder. Elements come in the format's order (position,
/// colour, uv, overlay, light, normal; or position, uv, colour), as the map's meshes give them.
public final class VertexConsumer {
    private final BufferBuilder buffer;
    private boolean open;
    int count;

    VertexConsumer(BufferBuilder buffer) {
        this.buffer = buffer;
    }

    public VertexConsumer addVertex(float x, float y, float z) {
        if (open) buffer.endVertex();
        buffer.vertex(x, y, z);
        open = true;
        count++;
        return this;
    }

    public VertexConsumer setColor(int r, int g, int b, int a) {
        buffer.color(r, g, b, a);
        return this;
    }

    public VertexConsumer setColor(int argb) {
        buffer.color(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24);
        return this;
    }

    public VertexConsumer setUv(float u, float v) {
        buffer.uv(u, v);
        return this;
    }

    public VertexConsumer setUv1(int u, int v) {
        buffer.overlayCoords(u, v);
        return this;
    }

    public VertexConsumer setUv2(int u, int v) {
        buffer.uv2(u, v);
        return this;
    }

    public VertexConsumer setNormal(float x, float y, float z) {
        buffer.normal(x, y, z);
        return this;
    }

    void finish() {
        if (open) buffer.endVertex();
        open = false;
    }
}
*///?}
