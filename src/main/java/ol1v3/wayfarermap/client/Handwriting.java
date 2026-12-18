package ol1v3.wayfarermap.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import ol1v3.wayfarermap.WayfarerMap;

/** Writes in the map's own hand (dev/art/handwriting.py). Text with letters it doesn't know uses the game's font. */
public final class Handwriting {
    public static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, "textures/gui/handwriting.png");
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
        try (Reader reader = Minecraft.getInstance().getResourceManager().openAsReader(Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, "wayfarer_map/handwriting.json"))) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
            JsonArray w = json.getAsJsonArray("widths"), size = json.getAsJsonArray("size");
            widths = new int[w.size()];
            for (int i = 0; i < widths.length; i++) widths[i] = w.get(i).getAsInt();
            sheetW = size.get(0).getAsInt();
            sheetH = size.get(1).getAsInt();
            chars = json.get("chars").getAsString();
        } catch (Exception e) {
            WayfarerMap.LOG.warn("Could not read the map's handwriting", e);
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
        if (!knows(text)) {
            var font = Minecraft.getInstance().font;
            int w = font.width(text);
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.text(font, text, -w / 2, -4, argb, false);
            g.pose().popMatrix();
            return w;
        }
        int w = width(text);
        g.pose().pushMatrix();
        g.pose().translate(x - w * scale / 2, y);
        g.pose().scale(scale, scale);
        layout(text, (gx, u, v) -> g.blit(GuiPipeline.TEXTURED, TEXTURE, gx, -MIDDLE, u, v, CELL_W, CELL_H, CELL_W, CELL_H, sheetW, sheetH, argb));
        g.pose().popMatrix();
        return w * scale;
    }
}
