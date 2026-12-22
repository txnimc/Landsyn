package ol1v3.landsyn.client.legacy;

//? if <1.21 {
/*import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.function.Consumer;

/// {@link Meshes} for the game's older vertex builder.
final class OldMeshes {
    /// The entity format under another identity: shader loaders (Iris, Oculus) widen meshes in the game's own entity
    /// format and rewrite their normals, where the map keeps its tree and mark data.
    private static final VertexFormat ENTITY = new VertexFormat(com.google.common.collect.ImmutableMap.<String, com.mojang.blaze3d.vertex.VertexFormatElement>builder()
        .put("Position", DefaultVertexFormat.ELEMENT_POSITION).put("Color", DefaultVertexFormat.ELEMENT_COLOR)
        .put("UV0", DefaultVertexFormat.ELEMENT_UV0).put("UV1", DefaultVertexFormat.ELEMENT_UV1)
        .put("UV2", DefaultVertexFormat.ELEMENT_UV2).put("Normal", DefaultVertexFormat.ELEMENT_NORMAL)
        .put("Padding", DefaultVertexFormat.ELEMENT_PADDING).build());

    private OldMeshes() {
    }

    static void draw(VertexFormat format, Consumer<VertexConsumer> build) {
        if (format == DefaultVertexFormat.NEW_ENTITY) format = ENTITY;
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, format);
        VertexConsumer out = new VertexConsumer(buffer);
        build.accept(out);
        out.finish();
        BufferBuilder.RenderedBuffer mesh = buffer.end();
        if (out.count == 0) {
            mesh.release();
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        BufferUploader.drawWithShader(mesh);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }
}
*///?}
