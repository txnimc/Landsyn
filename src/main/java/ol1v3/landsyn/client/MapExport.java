package ol1v3.landsyn.client;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import ol1v3.landsyn.Landsyn;
import ol1v3.landsyn.client.render.Noise;
import ol1v3.landsyn.client.render.RegionCache;
import ol1v3.landsyn.client.render.RegionPainter;
import ol1v3.landsyn.data.ChunkKey;
import ol1v3.landsyn.data.Landmark;
import ol1v3.landsyn.data.Pin;
import ol1v3.landsyn.data.PinType;
import ol1v3.landsyn.data.Stroke;
import org.jspecify.annotations.Nullable;

/** Saves everything explored in this dimension as one picture in the screenshots folder, painted on its own thread. */
public final class MapExport {
    private static final int LARGEST = 6144;
    private static volatile boolean working;
    private static volatile Component message;
    private static volatile long messageAt;

    private record Stamp(Identifier texture, double x, double z, int size, boolean crossed, String text, boolean note) {
    }

    private MapExport() {
    }

    /** What to show about the last export, or null. */
    static Component message() {
        return working ? Component.translatable("landsyn.export.working") : message != null && System.nanoTime() - messageAt < 6_000_000_000L ? message : null;
    }

    public static boolean working() {
        return working;
    }

    private static void done(Component text) {
        message = text;
        messageAt = System.nanoTime();
        working = false;
    }

    public static void start() {
        if (working || ClientMap.chunks().isEmpty()) return;
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        TreeSet<Long> keys = new TreeSet<>();
        for (long key : ClientMap.chunks().keySet()) {
            int x = ChunkKey.x(key), z = ChunkKey.z(key);
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x);
            z0 = Math.min(z0, z);
            z1 = Math.max(z1, z);
            for (int dz = -1; dz <= 1; dz += 2)
                for (int dx = -1; dx <= 1; dx += 2)
                    keys.add(ChunkKey.of(Math.floorDiv(x + dx * 2, RegionPainter.REGION_CHUNKS), Math.floorDiv(z + dz * 2, RegionPainter.REGION_CHUNKS)));
        }
        working = true;
        List<RegionPainter.Snapshot> snapshots = new ArrayList<>(keys.size());
        for (long key : keys) snapshots.add(RegionCache.snapshot(ChunkKey.x(key), ChunkKey.z(key)));
        List<Stamp> stamps = stamps();
        List<Stroke> lines = List.copyOf(ClientMap.INK);
        int edge = 6; // chunks of bare paper around it
        int bx = (x0 - edge) * 16, bz = (z0 - edge) * 16, w = (x1 - x0 + 1 + 2 * edge) * 16, h = (z1 - z0 + 1 + 2 * edge) * 16;
        File folder = new File(Minecraft.getInstance().gameDirectory, "screenshots");
        Thread thread = new Thread(() -> {
            try {
                File file = new File(folder, "map_" + Util.getFilenameFormattedDateTime() + ".png");
                folder.mkdirs();
                write(snapshots, stamps, lines, bx, bz, w, h, file);
                done(Component.translatable("landsyn.export.done", "screenshots/" + file.getName()));
            } catch (Throwable t) {
                Landsyn.LOG.error("Could not save the map as a picture", t);
                done(Component.translatable("landsyn.export.failed"));
            }
        }, "Landsýn export");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    private static List<Stamp> stamps() {
        List<Stamp> list = new ArrayList<>();
        for (Landmark landmark : ClientMap.landmarks) {
            boolean sketch = landmark.icon().startsWith("structure/") || landmark.icon().startsWith("sketch/");
            Identifier texture = MapScreen.landmarkTexture(landmark.icon(), false);
            if (texture != null) list.add(new Stamp(texture, landmark.x(), landmark.z(), sketch ? 56 : 32, false, landmark.label(), false));
        }
        if (ClientMap.homeX != null) list.add(new Stamp(MapScreen.icon("bed"), ClientMap.homeX, ClientMap.homeZ, 26, false, "", false));
        for (Pin pin : ClientMap.pins) {
            PinType type = PinType.of(pin.type());
            list.add(new Stamp(MapScreen.icon("pin_" + type.id), pin.x(), pin.z(), 24, pin.crossed(), pin.label(), type == PinType.NOTE));
        }
        return list;
    }

    private static void write(List<RegionPainter.Snapshot> snapshots, List<Stamp> stamps, List<Stroke> lines, int bx, int bz, int w, int h, File file) throws IOException {
        double scale = Math.min(1, LARGEST / (double) Math.max(w, h));
        int iw = Math.max(1, (int) (w * scale)), ih = Math.max(1, (int) (h * scale));
        BufferedImage image = new BufferedImage(iw, ih, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < ih; y++) {
            for (int x = 0; x < iw; x++) {
                float wx = (float) (x / scale), wz = (float) (y / scale);
                float stain = Noise.fbm(wx / 300, wz / 300, 51, 3), grain = Noise.rand(x, y, 52);
                float edge = Math.min(1, Math.min(Math.min(x, iw - x), Math.min(y, ih - y)) / (0.06f * Math.min(iw, ih)));
                float k = (1.02f - 0.24f * stain + 0.04f * grain) * (0.76f + 0.24f * edge);
                image.setRGB(x, y, rgb(213 * k, 190 * k, 149 * k));
            }
        }
        int size = RegionPainter.REGION_BLOCKS;
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        BufferedImage tile = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        for (RegionPainter.Snapshot snapshot : snapshots) {
            RegionPainter.Result result = RegionPainter.paint(snapshot);
            for (int z = 0; z < size; z++) {
                for (int x = 0; x < size; x++) {
                    int mask = result.mask()[x / 2 + z / 2 * RegionPainter.MASK];
                    float wobble = Noise.fbm((snapshot.rx() * size + x) / 42f, (snapshot.rz() * size + z) / 42f, 53, 3) - 0.5f;
                    float edge = (mask >> 16 & 255) / 255f + wobble * 0.4f;
                    float reveal = smooth((edge - 0.40f) / 0.18f);
                    float pencil = Math.max((mask >> 8 & 255) / 255f * 0.7f, (mask & 255) / 255f * ((x + size - z) % 8 < 3 ? 0.5f : 0)) * (1 - reveal);
                    int paint = result.paint()[x + z * size] & 0xFFFFFF;
                    // over the void, still stars (on the map they drift)
                    if ((mask >>> 24) < 128) paint = star(snapshot.rx() * size + x, snapshot.rz() * size + z, paint);
                    tile.setRGB(x, z, reveal >= pencil ? Math.round(reveal * 255) << 24 | paint : Math.round(pencil * 255) << 24 | 0x453A33);
                }
            }
            int px0 = (int) Math.round(((double) snapshot.rx() * size - bx) * scale), pz0 = (int) Math.round(((double) snapshot.rz() * size - bz) * scale);
            int px1 = (int) Math.round(((snapshot.rx() + 1.0) * size - bx) * scale), pz1 = (int) Math.round(((snapshot.rz() + 1.0) * size - bz) * scale);
            g.drawImage(tile, px0, pz0, px1, pz1, 0, 0, size, size, null);
        }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new java.awt.Color(0x241812));
        for (Stroke line : lines) {
            for (int i = 1; i < line.size(); i++) {
                double x = (line.x(i - 1) - bx) * scale, y = (line.z(i - 1) - bz) * scale, dx = (line.x(i) - bx) * scale - x, dy = (line.z(i) - bz) * scale - y;
                int n = Math.max(1, (int) Math.ceil(Math.hypot(dx, dy) / 0.6));
                for (int k = 0; k < n; k++) {
                    double t = k / (double) n, wide = (line.width(i - 1) + (line.width(i) - line.width(i - 1)) * t) * scale;
                    g.fill(new java.awt.geom.Ellipse2D.Double(x + dx * t - wide / 2, y + dy * t - wide / 2, wide, wide));
                }
            }
        }
        Map<Identifier, BufferedImage> textures = new HashMap<>();
        for (Stamp stamp : stamps) {
            double x = (stamp.x + 0.5 - bx) * scale, y = (stamp.z + 0.5 - bz) * scale;
            if (stamp.note) {
                text(g, textures, stamp.text, x, y, 0.9);
                continue;
            }
            stamp(g, textures, stamp.texture, x, y, stamp.size);
            if (stamp.crossed) stamp(g, textures, MapScreen.icon("strike"), x, y, stamp.size * 1.3);
            label(g, stamp.text, x, y + stamp.size * 0.5 + 18);
        }
        g.drawImage(texture(textures, Sketches.sketch("compass")), 40, 40, 150, 150, null);
        g.dispose();
        ImageIO.write(image, "png", file);
    }

    private static int star(int wx, int wz, int paint) {
        int cx = Math.floorDiv(wx, 5), cz = Math.floorDiv(wz, 5);
        float there = Noise.rand(cx, cz, 183);
        if (there < 0.82f) return paint;
        float sx = cx * 5 + 1 + 3 * Noise.rand(cx, cz, 184), sz = cz * 5 + 1 + 3 * Noise.rand(cx, cz, 185);
        float d = (float) Math.hypot(wx + 0.5 - sx, wz + 0.5 - sz);
        float lit = Math.max(0, 1 - d / 1.3f) * (0.4f + (there - 0.82f) * 3f);
        int r = paint >> 16 & 255, g = paint >> 8 & 255, b = paint & 255;
        return (int) (r + (219 - r) * lit) << 16 | (int) (g + (214 - g) * lit) << 8 | (int) (b + (242 - b) * lit);
    }

    private static void stamp(Graphics2D g, Map<Identifier, BufferedImage> textures, Identifier id, double x, double y, double size) {
        BufferedImage picture = texture(textures, id);
        if (picture == null) return;
        if (!id.getPath().contains("/sketches/")) {
            BufferedImage light = textures.computeIfAbsent(id.withSuffix("_light"), i -> tint(picture, 0x58E6D5B2));
            for (int i = 0; i < 8; i++)
                g.drawImage(light, (int) (x - size / 2 + Math.cos(i * Math.PI / 4) * 2.5), (int) (y - size / 2 + Math.sin(i * Math.PI / 4) * 2.5), (int) size, (int) size, null);
        }
        g.drawImage(picture, (int) (x - size / 2), (int) (y - size / 2), (int) size, (int) size, null);
    }

    private static void text(Graphics2D g, Map<Identifier, BufferedImage> textures, String text, double x, double y, double scale) {
        if (text.isEmpty() || !Handwriting.knows(text)) return;
        BufferedImage sheet = texture(textures, Handwriting.TEXTURE);
        if (sheet == null) return;
        BufferedImage light = textures.computeIfAbsent(Handwriting.TEXTURE.withSuffix("_light"), i -> tint(sheet, 0x58E6D5B2));
        for (int i = 0; i < 8; i++) write(g, light, text, x + Math.cos(i * Math.PI / 4) * 3.5 * scale, y + Math.sin(i * Math.PI / 4) * 3.5 * scale, scale);
        write(g, sheet, text, x, y, scale);
    }

    private static java.awt.@Nullable Font labelFont;

    /** A pin or place name in EB Garamond, as on the map, dark on a halo of paper. */
    private static void label(Graphics2D g, String text, double x, double y) {
        if (text.isEmpty()) return;
        if (labelFont == null) {
            try (InputStream in = Minecraft.getInstance().getResourceManager().open(Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "font/eb_garamond.ttf"))) {
                labelFont = java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, in).deriveFont(24f);
            } catch (Exception e) {
                Landsyn.LOG.warn("Could not read the label font for the picture", e);
                return;
            }
        }
        g.setFont(labelFont);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        float left = (float) (x - g.getFontMetrics().stringWidth(text) / 2.0), base = (float) y;
        g.setColor(new java.awt.Color(0xE6, 0xD5, 0xB2, 0x90));
        for (int i = 0; i < 8; i++) g.drawString(text, left + (float) Math.cos(i * Math.PI / 4) * 2, base + (float) Math.sin(i * Math.PI / 4) * 2);
        g.setColor(new java.awt.Color(0x34, 0x24, 0x18));
        g.drawString(text, left, base);
    }

    private static BufferedImage tint(BufferedImage of, int argb) {
        BufferedImage out = new BufferedImage(of.getWidth(), of.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < out.getHeight(); y++)
            for (int x = 0; x < out.getWidth(); x++) out.setRGB(x, y, (of.getRGB(x, y) >>> 24) * (argb >>> 24) / 255 << 24 | argb & 0xFFFFFF);
        return out;
    }

    private static void write(Graphics2D g, BufferedImage sheet, String text, double x, double y, double scale) {
        double left = x - Handwriting.width(text) * scale / 2, top = y - Handwriting.MIDDLE * scale;
        Handwriting.layout(text, (gx, u, v) -> g.drawImage(sheet, (int) (left + gx * scale), (int) top, (int) (left + (gx + Handwriting.CELL_W) * scale),
            (int) (top + Handwriting.CELL_H * scale), u, v, u + Handwriting.CELL_W, v + Handwriting.CELL_H, null));
    }

    /** A texture as ink: the white icons and letters turned dark, drawings kept as they are. */
    private static BufferedImage texture(Map<Identifier, BufferedImage> textures, Identifier id) {
        return textures.computeIfAbsent(id, i -> {
            try (InputStream in = Minecraft.getInstance().getResourceManager().open(i)) {
                BufferedImage read = ImageIO.read(in);
                BufferedImage out = new BufferedImage(read.getWidth(), read.getHeight(), BufferedImage.TYPE_INT_ARGB);
                boolean white = !i.getPath().contains("/sketches/");
                for (int y = 0; y < out.getHeight(); y++)
                    for (int x = 0; x < out.getWidth(); x++) out.setRGB(x, y, white ? read.getRGB(x, y) & 0xFF000000 | 0x342418 : read.getRGB(x, y));
                return out;
            } catch (Exception e) {
                return null;
            }
        });
    }

    private static float smooth(float x) {
        float t = Math.clamp(x, 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    private static int rgb(float r, float g, float b) {
        return Math.clamp((int) r, 0, 255) << 16 | Math.clamp((int) g, 0, 255) << 8 | Math.clamp((int) b, 0, 255);
    }
}
