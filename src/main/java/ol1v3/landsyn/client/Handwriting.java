package ol1v3.landsyn.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;
import net.minecraft.resources.Identifier;
import ol1v3.landsyn.Landsyn;

/** Writes in the map's own hand (dev/art/handwriting.py). Text with letters it doesn't know uses the game's font. */
public final class Handwriting {
    public static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "textures/gui/handwriting.png");
    /** The height of a line at scale 1, and where the letters' middle is. */
    public static final int CELL_W = 36, CELL_H = 48, MIDDLE = 25;
    private static final int SPACE = 13, PER_ROW = 16;
    private static String chars;
    private static int[] widths;
    private static int sheetW, sheetH;

    private Handwriting() {
    }

    private static void load() {
        if (chars != null) return;
        chars = "";
        try (Reader reader = Minecraft.getInstance().getResourceManager().openAsReader(Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "landsyn/handwriting.json"))) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
            JsonArray w = json.getAsJsonArray("widths"), size = json.getAsJsonArray("size");
            widths = new int[w.size()];
            for (int i = 0; i < widths.length; i++) widths[i] = w.get(i).getAsInt();
            sheetW = size.get(0).getAsInt();
            sheetH = size.get(1).getAsInt();
            chars = json.get("chars").getAsString();
        } catch (Exception e) {
            Landsyn.LOG.warn("Could not read the map's handwriting", e);
        }
    }

    public static boolean knows(String text) {
        load();
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) != ' ' && chars.indexOf(text.charAt(i)) < 0) return false;
        return !chars.isEmpty();
    }

    /** The width in the sheet's pixels, at scale 1. */
    public static int width(String text) {
        int w = 0;
        for (int i = 0; i < text.length(); i++) w += text.charAt(i) == ' ' ? SPACE : widths[chars.indexOf(text.charAt(i))] + 1;
        return w;
    }

    public interface Glyph {
        /** Where a letter goes (x from the text's left, in sheet pixels) and where it is on the sheet. */
        void draw(int x, int u, int v);
    }

    public static void layout(String text, Glyph out) {
        int x = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == ' ') {
                x += SPACE;
                continue;
            }
            int at = chars.indexOf(text.charAt(i));
            out.draw(x, at % PER_ROW * CELL_W, at / PER_ROW * CELL_H);
            x += widths[at] + 1;
        }
    }

    /** Centred on x, y; returns the width on screen. */
    public static float draw(GuiGraphicsExtractor g, String text, float x, float y, float scale, int argb) {
        return draw(g, text, x, y, scale, argb, 0, 0);
    }

    /**
     * Centred on x, y, over a halo of eight copies {@code spread} pixels out; returns the width on screen. All of it is
     * one element for the gui renderer: one per letter made every later element of the frame search through hundreds
     * of them for overlaps (most of the open map's frame time with many notes).
     */
    public static float draw(GuiGraphicsExtractor g, String text, float x, float y, float scale, int argb, int haloArgb, float spread) {
        if (!knows(text)) {
            var font = Minecraft.getInstance().font;
            int w = font.width(text);
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            if (spread > 0) for (int i = 0; i < 8; i++) {
                g.pose().pushMatrix();
                g.pose().translate((float) Math.cos(i * Math.PI / 4) * spread, (float) Math.sin(i * Math.PI / 4) * spread);
                g.text(font, text, -w / 2, -4, haloArgb, false);
                g.pose().popMatrix();
            }
            g.text(font, text, -w / 2, -4, argb, false);
            g.pose().popMatrix();
            return w;
        }
        int w = width(text);
        int letters = 0;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) != ' ') letters++;
        if (letters == 0) return w * scale;
        int copies = spread > 0 ? 9 : 1;
        float[] quads = new float[letters * copies * Letters.STRIDE];
        int[] n = {0};
        for (int c = 0; c < copies; c++) {
            boolean halo = c < copies - 1;
            float dx = halo ? (float) Math.cos(c * Math.PI / 4) * spread / scale : 0, dy = halo ? (float) Math.sin(c * Math.PI / 4) * spread / scale : 0;
            int color = halo ? haloArgb : argb;
            layout(text, (gx, u, v) -> {
                int k = n[0];
                quads[k] = gx + dx;
                quads[k + 1] = -MIDDLE + dy;
                quads[k + 2] = u / (float) sheetW;
                quads[k + 3] = v / (float) sheetH;
                quads[k + 4] = Float.intBitsToFloat(color);
                n[0] = k + Letters.STRIDE;
            });
        }
        Matrix3x2f pose = new Matrix3x2f(g.pose()).translate(x - w * scale / 2, y).scale(scale, scale);
        //? if >=1.21.6 {
        float pad = spread / scale + 1;
        ScreenRectangle bounds = new ScreenRectangle((int) Math.floor(-pad), (int) Math.floor(-MIDDLE - pad), (int) Math.ceil(w + CELL_W + 2 * pad),
            (int) Math.ceil(CELL_H + 2 * pad)).transformMaxBounds(pose);
        var texture = Minecraft.getInstance().getTextureManager().getTexture(TEXTURE);
        ((ol1v3.landsyn.mixin.client.GuiGraphicsExtractorAccessor) g).landsyn$renderState()
            .addGuiElement(new Letters(TextureSetup.singleTexture(texture.textureView(), texture.sampler()), pose, quads, bounds));
        //?} else
        /*g.drawTextured(TEXTURE, out -> new Letters(null, pose, quads, null).buildVertices(out));*/
        return w * scale;
    }

    /** Letter quads, each x, y (top left, in sheet pixels before the pose), u, v (top left) and the colour's bits. */
    private record Letters(TextureSetup textureSetup, Matrix3x2f pose, float[] quads, ScreenRectangle bounds) implements GuiElementRenderState {
        static final int STRIDE = 5;

        @Override
        public GuiPipeline pipeline() {
            return GuiPipeline.TEXTURED;
        }

        @Override
        public @Nullable ScreenRectangle scissorArea() {
            return null;
        }

        private VertexConsumer vertex(VertexConsumer out, float x, float y) {
            return out.addVertex(pose.m00() * x + pose.m10() * y + pose.m20(), pose.m01() * x + pose.m11() * y + pose.m21(), 0);
        }

        @Override
        public void buildVertices(VertexConsumer out) {
            float du = CELL_W / (float) sheetW, dv = CELL_H / (float) sheetH;
            for (int k = 0; k < quads.length; k += STRIDE) {
                float x0 = quads[k], y0 = quads[k + 1], u0 = quads[k + 2], v0 = quads[k + 3];
                int color = Float.floatToRawIntBits(quads[k + 4]);
                vertex(out, x0, y0).setUv(u0, v0).setColor(color);
                vertex(out, x0, y0 + CELL_H).setUv(u0, v0 + dv).setColor(color);
                vertex(out, x0 + CELL_W, y0 + CELL_H).setUv(u0 + du, v0 + dv).setColor(color);
                vertex(out, x0 + CELL_W, y0).setUv(u0 + du, v0).setColor(color);
            }
        }
    }
}
