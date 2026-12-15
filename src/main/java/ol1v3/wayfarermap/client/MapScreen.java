package ol1v3.wayfarermap.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import ol1v3.wayfarermap.WayfarerMap;
import ol1v3.wayfarermap.client.palette.Palettes;
import ol1v3.wayfarermap.client.render.GpuImage;
import ol1v3.wayfarermap.client.render.MapPipelines;
import ol1v3.wayfarermap.client.render.MapQuad;
import ol1v3.wayfarermap.client.render.ProceduralTextures;
import ol1v3.wayfarermap.client.render.RegionCache;
import ol1v3.wayfarermap.client.render.RegionPainter;
import ol1v3.wayfarermap.data.ChunkSummary;
import ol1v3.wayfarermap.data.Landmark;
import ol1v3.wayfarermap.data.Pin;
import ol1v3.wayfarermap.data.PinType;
import ol1v3.wayfarermap.net.Msg;
import org.joml.Matrix3x2f;

/** The map: a sheet of parchment over the game, painted where you have been. */
public class MapScreen extends Screen {
    private static final float MIN_ZOOM = 0.5f, MAX_ZOOM = 16f;
    private static final int MARGIN = 0;
    /** Opening: a short fade, and a zoom out to the remembered zoom around where you stand. */
    private static final float FADE_MS = 50f, OPEN_MS = 420f, OPEN_START = 0.6f;
    private static final int TEXT = 0xFFF2EBDD;
    private static final int TEXT_DIM = 0xCCE8DFCC;

    /** Remembered between openings, like a map you left folded at the same place. */
    private static float lastZoom = 1.5f;
    private static int selectedPin;

    private double centerX, centerZ;
    private float zoom = lastZoom;
    /** The zoom on screen: zoom, except while the opening animation runs. */
    private float view = lastZoom * OPEN_START;
    private long openedAt = System.nanoTime();
    private boolean opening = true;
    private float alpha;
    private boolean dragged;
    private EditBox nameBox;
    private int pendingX, pendingZ;

    public MapScreen() {
        super(Component.translatable("wayfarer_map.title"));
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            centerX = mc.player.getX();
            centerZ = mc.player.getZ();
        }
        if (Palettes.reload()) RegionCache.repaintAll();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        lastZoom = zoom;
    }

    // ---- geometry ----

    private int left() {
        return MARGIN;
    }

    private int top() {
        return MARGIN;
    }

    private int right() {
        return width - MARGIN;
    }

    private int bottom() {
        return height - MARGIN;
    }

    private ScreenRectangle panel() {
        return new ScreenRectangle(left(), top(), right() - left(), bottom() - top());
    }

    private float midX() {
        return (left() + right()) / 2f;
    }

    private float midY() {
        return (top() + bottom()) / 2f;
    }

    private float screenX(double worldX) {
        return (float) (midX() + (worldX - centerX) / view);
    }

    private float screenY(double worldZ) {
        return (float) (midY() + (worldZ - centerZ) / view);
    }

    private double worldX(double sx) {
        return centerX + (sx - midX()) * view;
    }

    private double worldZ(double sy) {
        return centerZ + (sy - midY()) * view;
    }

    private boolean inPanel(double x, double y) {
        return x >= left() && x < right() && y >= top() && y < bottom();
    }

    // ---- drawing ----

    private void animate() {
        float ms = (System.nanoTime() - openedAt) / 1_000_000f;
        alpha = Math.clamp(ms / FADE_MS, 0f, 1f);
        if (opening && ms < OPEN_MS) {
            float t = ms / OPEN_MS;
            float ease = 1 - (1 - t) * (1 - t) * (1 - t); // ease out (cubic)
            view = zoom * (OPEN_START + (1 - OPEN_START) * ease);
        } else {
            stopOpening();
        }
    }

    /** Any pan or zoom by the player ends the opening animation where it is. */
    private void stopOpening() {
        opening = false;
        view = zoom;
    }

    private int fade(int argb) {
        int a = Math.round(((argb >>> 24) & 255) * alpha);
        return (a << 24) | (argb & 0xFFFFFF);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        animate();
        g.fill(0, 0, width, height, fade(0x99000000));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        animate();
        RegionCache.beginFrame();
        ScreenRectangle panel = panel();
        Matrix3x2f pose = new Matrix3x2f(g.pose());

        GpuImage noise = ProceduralTextures.noise();
        TextureSetup paperTextures = new TextureSetup(noise.view, noise.view, noise.view,
            ProceduralTextures.repeat(), ProceduralTextures.repeat(), ProceduralTextures.repeat());
        float u0 = (float) (worldX(left()) / RegionPainter.REGION_BLOCKS), u1 = (float) (worldX(right()) / RegionPainter.REGION_BLOCKS);
        float v0 = (float) (worldZ(top()) / RegionPainter.REGION_BLOCKS), v1 = (float) (worldZ(bottom()) / RegionPainter.REGION_BLOCKS);
        submit(g, MapQuad.of(MapPipelines.PAPER, paperTextures, pose, left(), top(), right(), bottom(), u0, v0, u1, v1, 0, Math.round(255 * alpha), panel));

        if (ClientMap.mappable) drawRegions(g, pose, panel, noise);

        g.enableScissor(left(), top(), right(), bottom());
        drawMarkers(g);
        g.disableScissor();

        drawInterface(g);
        super.extractRenderState(g);
    }

    private void drawRegions(GuiGraphicsExtractor g, Matrix3x2f pose, ScreenRectangle panel, GpuImage noise) {
        int size = RegionPainter.REGION_BLOCKS;
        int rx0 = Math.floorDiv((int) Math.floor(worldX(left())), size), rx1 = Math.floorDiv((int) Math.floor(worldX(right())), size);
        int rz0 = Math.floorDiv((int) Math.floor(worldZ(top())), size), rz1 = Math.floorDiv((int) Math.floor(worldZ(bottom())), size);
        for (int rz = rz0; rz <= rz1; rz++) {
            for (int rx = rx0; rx <= rx1; rx++) {
                RegionCache.Region region = RegionCache.get(rx, rz);
                if (region == null || !region.ready()) continue;
                TextureSetup textures = new TextureSetup(region.paintView(), region.maskView(), noise.view,
                    RegionCache.paintSampler(), RegionCache.maskSampler(), ProceduralTextures.repeat());
                float x0 = screenX((double) rx * size), x1 = screenX((double) (rx + 1) * size);
                float y0 = screenY((double) rz * size), y1 = screenY((double) (rz + 1) * size);
                submit(g, MapQuad.of(MapPipelines.TERRAIN, textures, pose, x0, y0, x1, y1, rx, rz, rx + 1, rz + 1, 0, Math.round(255 * alpha), panel));
            }
        }
    }

    private void drawMarkers(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (ClientMap.homeX != null) icon(g, "bed", ClientMap.homeX + 0.5, ClientMap.homeZ + 0.5, 12, 0xFFFFFFFF, 0);
        for (Landmark landmark : ClientMap.landmarks) {
            Identifier texture = landmarkTexture(landmark.icon());
            float x = screenX(landmark.x() + 0.5), y = screenY(landmark.z() + 0.5);
            iconAt(g, texture, x, y, 14, 0xFFFFFFFF, 0);
            if (!landmark.label().isEmpty()) label(g, Component.literal(landmark.label()), x, y + 9);
        }
        for (Pin pin : ClientMap.pins) {
            float x = screenX(pin.x() + 0.5), y = screenY(pin.z() + 0.5);
            iconAt(g, pinTexture(PinType.of(pin.type())), x, y, 11, 0xFFFFFFFF, 0);
            if (!pin.label().isEmpty()) label(g, Component.literal(pin.label()), x, y + 7);
        }
        for (ClientMap.OtherPlayer other : ClientMap.players) {
            float x = screenX(other.x()), y = screenY(other.z());
            iconAt(g, icon("other_player"), x, y, 10, 0xFFE9E2D0, other.yaw() + 180f);
            label(g, Component.literal(other.name()), x, y + 7);
        }
        if (mc.player != null) icon(g, "player", mc.player.getX(), mc.player.getZ(), 12, 0xFFFFFFFF, mc.player.getYRot() + 180f);
    }

    private void icon(GuiGraphicsExtractor g, String name, double wx, double wz, int size, int color, float rotation) {
        iconAt(g, icon(name), screenX(wx), screenY(wz), size, color, rotation);
    }

    /** A white silhouette with a soft dark shadow, centred on x, y. */
    private void iconAt(GuiGraphicsExtractor g, Identifier texture, float x, float y, int size, int color, float rotation) {
        if (x < left() - size || x > right() + size || y < top() - size || y > bottom() + size) return;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        if (rotation != 0) g.pose().rotate(rotation * Mth.DEG_TO_RAD);
        int half = size / 2;
        g.blit(GuiPipeline.TEXTURED, texture, -half + 1, -half + 1, 0, 0, size, size, 64, 64, 64, 64, fade(0x70000000));
        g.blit(GuiPipeline.TEXTURED, texture, -half, -half, 0, 0, size, size, 64, 64, 64, 64, fade(color));
        g.pose().popMatrix();
    }

    private void label(GuiGraphicsExtractor g, Component text, float x, float y) {
        int w = font.width(text);
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(0.75f, 0.75f);
        g.text(font, text, -w / 2, 0, fade(TEXT), true);
        g.pose().popMatrix();
    }

    private void drawInterface(GuiGraphicsExtractor g) {
        int mx = g.mouseX(), my = g.mouseY();

        // biome under the cursor (or where you stand), top right
        Component biome = biomeName(inPanel(mx, my) ? worldX(mx) : centerOfPlayerX(), inPanel(mx, my) ? worldZ(my) : centerOfPlayerZ());
        if (biome != null) {
            int w = font.width(biome);
            g.text(font, biome, right() - 10 - w, top() + 9, fade(TEXT), true);
        }

        if (!ClientMap.mappable) {
            centered(g, Component.translatable("wayfarer_map.unmappable"), midY());
        } else if (!ClientMap.serverHasMod) {
            centered(g, Component.translatable("wayfarer_map.no_server"), midY());
        }

        // pin shapes, down the right edge
        PinType[] types = PinType.values();
        int px = right() - 24, py = top() + 34;
        for (int i = 0; i < types.length; i++) {
            int y = py + i * 20;
            boolean selected = i == selectedPin;
            if (selected) g.fill(px - 3, y - 3, px + 17, y + 17, fade(0x55000000));
            boolean hover = mx >= px - 3 && mx < px + 17 && my >= y - 3 && my < y + 17;
            int color = selected ? 0xFFFFFFFF : hover ? 0xEEFFFFFF : 0xAAFFFFFF;
            g.blit(GuiPipeline.TEXTURED, pinTexture(types[i]), px + 1, y + 1, 0, 0, 14, 14, 64, 64, 64, 64, fade(0x60000000));
            g.blit(GuiPipeline.TEXTURED, pinTexture(types[i]), px, y, 0, 0, 14, 14, 64, 64, 64, 64, fade(color));
        }

        // hints, bottom left
        int hy = bottom() - 12;
        g.text(font, Component.translatable("wayfarer_map.hint.remove"), left() + 10, hy, fade(TEXT_DIM), true);
        g.text(font, Component.translatable("wayfarer_map.hint.add"), left() + 10, hy - 11, fade(TEXT_DIM), true);

        // visible to other players, bottom right
        if (ClientMap.serverHasMod && ClientMap.sharingAllowed) {
            Component text = Component.translatable("wayfarer_map.visible");
            int w = font.width(text);
            int bx = right() - 10 - w - 14, by = bottom() - 13;
            g.fill(bx, by, bx + 9, by + 9, fade(0xFFE8DFCC));
            g.fill(bx + 1, by + 1, bx + 8, by + 8, fade(0xFF3a2a1c));
            if (ClientMap.visibleToOthers) g.fill(bx + 2, by + 2, bx + 7, by + 7, fade(0xFFE8DFCC));
            g.text(font, text, bx + 14, by + 1, fade(TEXT), true);
        }

        if (nameBox != null) {
            float x = screenX(pendingX + 0.5), y = screenY(pendingZ + 0.5);
            iconAt(g, pinTexture(PinType.of(selectedPin)), x, y, 11, 0xFFFFFFFF, 0);
        }
    }

    private void centered(GuiGraphicsExtractor g, Component text, float y) {
        g.text(font, text, (int) (midX() - font.width(text) / 2f), (int) y, fade(TEXT), true);
    }

    private double centerOfPlayerX() {
        var p = Minecraft.getInstance().player;
        return p == null ? centerX : p.getX();
    }

    private double centerOfPlayerZ() {
        var p = Minecraft.getInstance().player;
        return p == null ? centerZ : p.getZ();
    }

    private static Component biomeName(double x, double z) {
        ChunkSummary chunk = ClientMap.chunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
        if (chunk == null) return null;
        Identifier id = Identifier.tryParse(chunk.biome);
        if (id == null) return null;
        return Component.translatable("biome." + id.getNamespace() + "." + id.getPath());
    }

    private static void submit(GuiGraphicsExtractor g, MapQuad quad) {
        ((ol1v3.wayfarermap.mixin.client.GuiGraphicsExtractorAccessor) g).wayfarer_map$renderState().addGuiElement(quad);
    }

    public static Identifier icon(String name) {
        return Identifier.fromNamespaceAndPath(WayfarerMap.MOD_ID, "textures/gui/icons/" + name + ".png");
    }

    private static Identifier pinTexture(PinType type) {
        return icon("pin_" + type.id);
    }

    private static Identifier landmarkTexture(String icon) {
        Identifier id = Identifier.tryParse(icon);
        if (id == null) return icon("boss");
        if (id.getNamespace().equals(WayfarerMap.MOD_ID)) return icon(id.getPath());
        return Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/gui/wayfarer_map/" + id.getPath() + ".png");
    }

    // ---- input ----

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (nameBox != null && nameBox.isMouseOver(event.x(), event.y())) return super.mouseClicked(event, doubleClick);
        double mx = event.x(), my = event.y();
        dragged = false;

        PinType[] types = PinType.values();
        int px = right() - 24, py = top() + 34;
        for (int i = 0; i < types.length; i++) {
            int y = py + i * 20;
            if (mx >= px - 3 && mx < px + 17 && my >= y - 3 && my < y + 17) {
                selectedPin = i;
                return true;
            }
        }

        if (ClientMap.serverHasMod && ClientMap.sharingAllowed) {
            Component text = Component.translatable("wayfarer_map.visible");
            int w = font.width(text);
            int bx = right() - 10 - w - 14, by = bottom() - 13;
            if (mx >= bx - 2 && mx < right() - 8 && my >= by - 2 && my < by + 11) {
                boolean visible = !ClientMap.visibleToOthers;
                ClientMap.visibleToOthers = visible;
                ClientMap.send(Msg.build(Msg.C_SET_VISIBLE, out -> out.writeBoolean(visible)));
                return true;
            }
        }

        if (!inPanel(mx, my)) return super.mouseClicked(event, doubleClick);
        if (nameBox != null) confirmPin();
        if (event.isRightMouse()) {
            Pin hit = pinAt(mx, my);
            if (hit != null && ClientMap.serverHasMod) {
                ClientMap.send(Msg.build(Msg.C_REMOVE_PIN, out -> out.writeInt(hit.id())));
                return true;
            }
        }
        if (event.isLeftMouse() && doubleClick && ClientMap.serverHasMod && ClientMap.mappable) {
            startPin((int) Math.floor(worldX(mx)), (int) Math.floor(worldZ(my)));
            return true;
        }
        return true;
    }

    private Pin pinAt(double mx, double my) {
        Pin best = null;
        double bestD = 8 * 8;
        for (Pin pin : ClientMap.pins) {
            double dx = screenX(pin.x() + 0.5) - mx, dy = screenY(pin.z() + 0.5) - my;
            double d = dx * dx + dy * dy;
            if (d < bestD) {
                bestD = d;
                best = pin;
            }
        }
        return best;
    }

    private void startPin(int x, int z) {
        pendingX = x;
        pendingZ = z;
        int bx = Math.round(screenX(x + 0.5)) - 50, by = Math.round(screenY(z + 0.5)) + 9;
        nameBox = new EditBox(font, bx, by, 100, 14, Component.translatable("wayfarer_map.pin_name"));
        nameBox.setMaxLength(40);
        nameBox.setHint(Component.translatable("wayfarer_map.pin_name"));
        addRenderableWidget(nameBox);
        setFocused(nameBox);
    }

    private void confirmPin() {
        if (nameBox == null) return;
        String label = nameBox.getValue().trim();
        int x = pendingX, z = pendingZ, type = selectedPin;
        ClientMap.send(Msg.build(Msg.C_ADD_PIN, out -> {
            out.writeInt(x);
            out.writeInt(z);
            out.writeByte(type);
            out.writeUTF(label);
        }));
        cancelPin();
    }

    private void cancelPin() {
        if (nameBox != null) removeWidget(nameBox);
        nameBox = null;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (nameBox != null && nameBox.isFocused() && nameBox.isMouseOver(event.x(), event.y())) return super.mouseDragged(event, dx, dy);
        if (event.isLeftMouse() || event.isMiddleMouse()) {
            stopOpening();
            centerX -= dx * zoom;
            centerZ -= dy * zoom;
            dragged = true;
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (scrollY == 0) return false;
        stopOpening();
        double wx = worldX(mx), wz = worldZ(my);
        zoom = Math.clamp(zoom * (float) Math.pow(0.82, scrollY), MIN_ZOOM, MAX_ZOOM);
        view = zoom;
        // keep the spot under the cursor where it is
        centerX = wx - (mx - midX()) * zoom;
        centerZ = wz - (my - midY()) * zoom;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (nameBox != null) {
            if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN || event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER) {
                confirmPin();
                return true;
            }
            if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
                cancelPin();
                return true;
            }
            return super.keyPressed(event);
        }
        if (MapKey.KEY.matches(event)) {
            onClose();
            return true;
        }
        if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_SPACE) {
            centerX = centerOfPlayerX();
            centerZ = centerOfPlayerZ();
            return true;
        }
        return super.keyPressed(event);
    }

    /** For the playtest: looks at a spot at a zoom. */
    public void lookAt(double x, double z, float zoom) {
        this.centerX = x;
        this.centerZ = z;
        this.zoom = Math.clamp(zoom, MIN_ZOOM, MAX_ZOOM);
        stopOpening();
    }

    public static List<String> debugState() {
        return List.of("chunks=" + ClientMap.CHUNKS.size(), "pending=" + RegionCache.pending());
    }
}
