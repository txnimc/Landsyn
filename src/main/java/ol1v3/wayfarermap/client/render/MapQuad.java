package ol1v3.wayfarermap.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

/**
 * A quad for the map pipelines. Its texture coordinates are world positions in region units (256 blocks), so the
 * shaders' noise sits still on the world; the vertex colour's red and green mark the corner (0 or 1), from which the
 * vertex shader recovers which region the quad is; blue is free and alpha fades the whole quad.
 */
public record MapQuad(GuiPipeline pipeline, TextureSetup textureSetup, Matrix3x2f pose,
                      float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, int blue, int alpha,
                      @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements GuiElementRenderState {

    public static MapQuad of(GuiPipeline pipeline, TextureSetup textures, Matrix3x2f pose, float x0, float y0, float x1, float y1,
                             float u0, float v0, float u1, float v1, int blue, int alpha, @Nullable ScreenRectangle scissor) {
        ScreenRectangle bounds = new ScreenRectangle((int) Math.floor(x0), (int) Math.floor(y0),
            (int) Math.ceil(x1 - x0) + 1, (int) Math.ceil(y1 - y0) + 1).transformMaxBounds(pose);
        if (scissor != null) bounds = scissor.intersection(bounds);
        return new MapQuad(pipeline, textures, new Matrix3x2f(pose), x0, y0, x1, y1, u0, v0, u1, v1, blue, alpha, scissor, bounds);
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        consumer.addVertexWith2DPose(pose, x0, y0).setUv(u0, v0).setColor(0, 0, blue, alpha);
        consumer.addVertexWith2DPose(pose, x0, y1).setUv(u0, v1).setColor(0, 255, blue, alpha);
        consumer.addVertexWith2DPose(pose, x1, y1).setUv(u1, v1).setColor(255, 255, blue, alpha);
        consumer.addVertexWith2DPose(pose, x1, y0).setUv(u1, v0).setColor(255, 0, blue, alpha);
    }
}
