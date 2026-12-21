package ol1v3.landsyn.client.legacy;

//? if <1.21 {
/*import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.function.Consumer;

/// {@link Meshes} for the game's older vertex builder.
final class OldMeshes {
    private OldMeshes() {
    }

    static void draw(VertexFormat format, Consumer<VertexConsumer> build) {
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
