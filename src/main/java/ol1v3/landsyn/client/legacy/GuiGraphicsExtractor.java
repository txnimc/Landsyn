package ol1v3.landsyn.client.legacy;

//? if <1.21.6 {
/*import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;

/// The newer game's gui graphics, as far as the map uses them, over the older {@link GuiGraphics}: a 2D pose stack
/// (applied to each draw), text, fills, icons, and the map's own meshes drawn right away with its shaders.
public final class GuiGraphicsExtractor {
    private final GuiGraphics graphics;
    private final Matrix3x2fStack pose = new Matrix3x2fStack(32);
    private final int mouseX, mouseY;

    public GuiGraphicsExtractor(GuiGraphics graphics, int mouseX, int mouseY) {
        this.graphics = graphics;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
    }

    public GuiGraphics vanilla() {
        return graphics;
    }

    public Matrix3x2fStack pose() {
        return pose;
    }

    public int mouseX() {
        return mouseX;
    }

    public int mouseY() {
        return mouseY;
    }

    private void push() {
        PoseStack stack = graphics.pose();
        stack.pushPose();
        stack.last().pose().mul(new Matrix4f(
            pose.m00(), pose.m01(), 0, 0,
            pose.m10(), pose.m11(), 0, 0,
            0, 0, 1, 0,
            pose.m20(), pose.m21(), 0, 1));
    }

    private void pop() {
        graphics.pose().popPose();
    }

    public void fill(int x0, int y0, int x1, int y1, int argb) {
        push();
        graphics.fill(x0, y0, x1, y1, argb);
        pop();
    }

    public void text(Font font, Component text, int x, int y, int argb, boolean shadow) {
        push();
        graphics.drawString(font, text, x, y, argb, shadow);
        pop();
    }

    public void text(Font font, String text, int x, int y, int argb, boolean shadow) {
        push();
        graphics.drawString(font, text, x, y, argb, shadow);
        pop();
    }

    public void text(Font font, FormattedCharSequence text, int x, int y, int argb, boolean shadow) {
        push();
        graphics.drawString(font, text, x, y, argb, shadow);
        pop();
    }

    public void blit(RenderPipeline pipeline, ResourceLocation texture, int x, int y, float u, float v, int width, int height,
                     int uWidth, int vHeight, int textureWidth, int textureHeight, int argb) {
        push();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
        graphics.blit(texture, x, y, width, height, u, v, uWidth, vHeight, textureWidth, textureHeight);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        pop();
    }

    /// One of the map's meshes, in the entity vertex format, with its shader and textures.
    public void draw(RenderPipeline pipeline, TextureSetup textures, Consumer<VertexConsumer> build) {
        ShaderInstance shader = pipeline.shader();
        if (shader == null) return;
        graphics.flush();
        RenderSystem.setShader(() -> shader);
        bind(0, textures.texure0(), textures.sampler0());
        bind(1, textures.texure1(), textures.sampler1());
        bind(2, textures.texure2(), textures.sampler2());
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        build.accept(buffer);
        drawBuffer(buffer);
    }

    /// Textured, coloured quads in the gui's own format (position, uv, colour), already posed.
    public void drawTextured(ResourceLocation texture, Consumer<VertexConsumer> build) {
        graphics.flush();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, texture);
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        build.accept(buffer);
        drawBuffer(buffer);
    }

    private static void drawBuffer(BufferBuilder buffer) {
        MeshData mesh = buffer.build();
        if (mesh == null) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        BufferUploader.drawWithShader(mesh);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void bind(int unit, GpuTextureView texture, GpuSampler sampler) {
        RenderSystem.setShaderTexture(unit, texture.id);
        GlStateManager._bindTexture(texture.id);
        int wrap = sampler.repeat() ? GL11.GL_REPEAT : GL12.GL_CLAMP_TO_EDGE;
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, wrap);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, wrap);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, !sampler.linear() ? GL11.GL_NEAREST
            : sampler.mipmaps() ? GL11.GL_LINEAR_MIPMAP_LINEAR : GL11.GL_LINEAR);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, sampler.linear() ? GL11.GL_LINEAR : GL11.GL_NEAREST);
    }
}
*///?}
