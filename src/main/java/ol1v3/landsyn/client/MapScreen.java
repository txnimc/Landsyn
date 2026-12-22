package ol1v3.landsyn.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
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
import ol1v3.landsyn.Landsyn;
import ol1v3.landsyn.client.palette.Palettes;
import ol1v3.landsyn.client.render.GpuImage;
import ol1v3.landsyn.client.render.MapMesh;
import ol1v3.landsyn.client.render.MapPipelines;
import ol1v3.landsyn.client.render.MapView;
import ol1v3.landsyn.client.render.Mood;
import ol1v3.landsyn.client.render.Noise;
import ol1v3.landsyn.client.render.ProceduralTextures;
import ol1v3.landsyn.client.render.RegionCache;
import ol1v3.landsyn.client.render.RegionPainter;
import ol1v3.landsyn.data.ChunkSummary;
import ol1v3.landsyn.data.Landmark;
import ol1v3.landsyn.data.Pin;
import ol1v3.landsyn.data.PinType;
import ol1v3.landsyn.data.Stroke;
import ol1v3.landsyn.Landsyn;
import ol1v3.landsyn.api.MapRegion;
import ol1v3.landsyn.api.client.MapOverlay;
import ol1v3.landsyn.api.client.LandsynClientApi;
import ol1v3.landsyn.client.render.Ribbon;
import ol1v3.landsyn.net.Msg;
import ol1v3.landsyn.server.Layers;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

/**
 * The map: a sheet of parchment, painted where you have been. Far out it lies flat; coming closer the land rises from
 * it, and closer still the view goes down through a cloud into the world again (see {@link Dive}).
 */
public class MapScreen extends Screen {
    private static final float MIN_ZOOM = 0.2f, MAX_ZOOM = 16f;
    /** Indoors there is no dive: a short fade, and a zoom out to the remembered zoom around where you stand. */
    private static final float FADE_MS = 50f, OPEN_MS = 420f, OPEN_START = 0.6f;
    private static final int TEXT = 0xFFF2EBDD, TEXT_DIM = 0xCCE8DFCC;
    private static final int INK = 0xFF34241A, HALO = 0x66E6D5B2;

    /** Remembered between openings, like a map you left folded at the same place. */
    private static float lastZoom = 1.5f;
    private static int selectedPin;

    private double centerX, centerZ;
    /** Blocks per pixel: where the zoom is going, and where it is on the way there. */
    private float zoom = lastZoom, view = lastZoom;
    private double anchorX, anchorY;
    private float ground;
    private MapView eye;
    private Mood mood = Mood.CLEAR;

    private long openedAt = System.nanoTime(), lastFrame = openedAt;
    private boolean opening;
    private boolean closing;
    /** Overall, and of the buttons and texts. */
    private float alpha = 1, ui = 1;

    /** How many waypoints another map mod left that are no pins yet. */
    private int left;
    /** Whether the pen is out, and while it is on the paper the pen itself. */
    private boolean drawing;
    private @Nullable InkPen pen;
    private double penX, penY;

    /** The layer drawn last, and when it changed. */
    private int sheet = -1;
    private long sheetAt;

    private double dragLength;
    private EditBox nameBox;
    private int pendingX, pendingZ;
    /** The pin being renamed in the name box; null while it names a new one. */
    private @Nullable Pin renaming;
    /** The pin under the pressed button, and where it has been dragged to. */
    private @Nullable Pin held;
    private boolean carrying;
    private double carriedX, carriedZ;
    /** The small menu at a pin. */
    private @Nullable Pin menuPin;
    private int menuX, menuY;
    private static final String[] MENU = {"rename", "track", "remove"}, SPOT_MENU = {"teleport"};
    /** Where a right-click on the land opened the menu, x and z; null for none. */
    private double @Nullable [] menuSpot;

    private String[] menu() {
        return menuSpot != null ? SPOT_MENU : MENU;
    }
    private static final int ROW = 14, LIST_WIDTH = 168;
    /** The list of places, open while its search box is there. */
    private @Nullable EditBox findBox;
    private int listScroll;
    /** Opened on the next tick, so the key's own letter does not land in the box. */
    private boolean findNext;
    private double flyX, flyZ, flyFromX, flyFromZ;
    private float flyZoom;
    private long flyAt;
    private boolean flying;

    public MapScreen() {
        super(Component.translatable("landsyn.title"));
        centerX = playerX();
        centerZ = playerZ();
        ClientMap.look(ClientMap.ownLayer());
        if (Palettes.reload()) RegionCache.repaintAll();
        Sketches.reload();
        warmTextures();
        if (ClientMap.mappable && Dive.possible()) {
            Dive.up(zoom);
        } else {
            opening = true;
            alpha = 0;
            view = zoom * OPEN_START;
        }
        MapSounds.open();
    }

    /**
     * Whether the open map hides the whole world, so the game need not draw it: settled, not coming or going, its paper
     * opaque. Asked before the frame's world would be gathered; closing starts on input, before that.
     */
    public static boolean coversWorld() {
        return Minecraft.getInstance().gui.screen() instanceof MapScreen map && map.alpha >= 1 && !map.opening && !map.closing && !Dive.running()
            && !NO_SKIP;
    }

    /** -Dlandsyn.drawWorld=true keeps drawing the world behind the map (to compare). */
    private static final boolean NO_SKIP = Boolean.getBoolean("landsyn.drawWorld");

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Back into the world the way you came, also from halfway up. */
    @Override
    public void onClose() {
        if (Dive.running()) {
            if (!closing) turnBack();
            return;
        }
        if (!ClientMap.mappable || !Dive.possible()) {
            if (!closing) MapSounds.close();
            leave();
            return;
        }
        goDown();
    }

    private void turnBack() {
        closing = !closing;
        Dive.turnBack();
        if (closing) MapSounds.close();
        else MapSounds.open();
    }

    private void goDown() {
        cancelPin();
        closeList();
        menuPin = null;
        menuSpot = null;
        flying = false;
        closing = true;
        opening = false;
        Dive.down(view, centerX, centerZ);
        MapSounds.close();
    }

    private void leave() {
        Dive.stop();
        Minecraft.getInstance().gui.setScreen(null);
    }

    @Override
    public void removed() {
        // having zoomed in to go down, start from further out the next time
        lastZoom = Math.max(zoom, 0.7f);
        ClientMap.look(ClientMap.ownLayer());
        Dive.stop();
    }

    @Override
    public void tick() {
        super.tick();
        if (findNext) {
            findNext = false;
            toggleList();
        }
        var player = Minecraft.getInstance().player;
        if (player == null || player.hurtTime <= 0 || !Dive.running()) return;
        // something bites: no time for scenery
        if (closing) leave();
        else arrive();
    }

    private void arrive() {
        Dive.stop();
        opening = false;
        alpha = 1;
        view = zoom;
    }

    // ---- geometry ----

    private static double playerX() {
        var p = Minecraft.getInstance().player;
        return p == null ? 0 : p.getX();
    }

    private static double playerZ() {
        var p = Minecraft.getInstance().player;
        return p == null ? 0 : p.getZ();
    }

    private MapView look() {
        return MapView.of(width, height, centerX, centerZ, ground, view);
    }

    private MapView eye() {
        if (eye == null) eye = look();
        return eye;
    }

    /** The height to draw something standing at a spot. */
    private float rise(double wx, double wz) {
        return eye().rise(eye().relief() > 0 ? RegionCache.ground(wx, wz) : 0);
    }

    private float screenX(double wx, double wz) {
        return eye().x(wx, wz, rise(wx, wz));
    }

    private float screenY(double wx, double wz) {
        return eye().y(wx, wz, rise(wx, wz));
    }

    /** The spot in the world under a point of the screen, on the ground there. */
    private double[] world(double sx, double sy) {
        MapView v = eye();
        float h = v.rise(0);
        double[] at = v.world(sx, sy, h);
        for (int i = 0; i < 5 && v.relief() > 0; i++) {
            h = (h + rise(at[0], at[1])) / 2;
            at = v.world(sx, sy, h);
        }
        return at;
    }

    private boolean onScreen(double x, double y, double margin) {
        return x >= -margin && x < width + margin && y >= -margin && y < height + margin;
    }

    // ---- moving ----

    private void animate() {
        long now = System.nanoTime();
        float seconds = Math.min(0.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        boolean arrived = Dive.advance();
        if (arrived && closing) {
            leave();
            return;
        }
        if (arrived) arrive();
        if (Dive.running()) {
            // the same eye as the game's camera
            alpha = Dive.map();
            ui = Math.clamp((Dive.at() - 0.78f) / 0.2f, 0f, 1f);
            eye = Dive.view(width, height);
            centerX = eye.centerX();
            centerZ = eye.centerZ();
            view = eye.zoom();
            ground = RegionCache.ground(centerX, centerZ);
            return;
        } else if (opening) {
            float ms = (now - openedAt) / 1_000_000f;
            alpha = Math.clamp(ms / FADE_MS, 0f, 1f);
            float t = Math.clamp(ms / OPEN_MS, 0f, 1f);
            view = zoom * (OPEN_START + (1 - OPEN_START) * (1 - (1 - t) * (1 - t) * (1 - t)));
            if (t >= 1) opening = false;
            ui = 1;
        } else {
            ui = 1;
            alpha = 1;
            if (flying) fly(now);
            else if (view != zoom) {
                // towards the wanted zoom, keeping the spot under the cursor where it is
                eye = look();
                float h = eye.rise(0);
                double[] before = eye.world(anchorX, anchorY, h);
                view *= (float) Math.pow(zoom / view, 1 - Math.exp(-seconds * 13));
                if (Math.abs(view / zoom - 1) < 0.002f) view = zoom;
                eye = look();
                double[] after = eye.world(anchorX, anchorY, eye.rise(0));
                centerX += before[0] - after[0];
                centerZ += before[1] - after[1];
            }
        }
        float here = RegionCache.ground(centerX, centerZ);
        ground += (here - ground) * (1 - (float) Math.exp(-seconds * 6));
        eye = look();
    }

    /** Over to a spot: off slowly, there slowly, and a little higher up on a long way. */
    private void flyTo(double x, double z) {
        flying = true;
        flyAt = System.nanoTime();
        flyFromX = centerX;
        flyFromZ = centerZ;
        flyX = x;
        flyZ = z;
        zoom = flyZoom = Math.clamp(zoom, MIN_ZOOM, 3f);
    }

    private void fly(long now) {
        double way = Math.hypot(flyX - flyFromX, flyZ - flyFromZ);
        float ms = (float) Math.clamp(450 + way * 0.25, 450, 1100);
        float t = Math.clamp((now - flyAt) / 1_000_000f / ms, 0f, 1f), s = t * t * t * (t * (t * 6 - 15) + 10);
        centerX = flyFromX + (flyX - flyFromX) * s;
        centerZ = flyFromZ + (flyZ - flyFromZ) * s;
        float higher = (float) Math.clamp(way / (width * flyZoom) * 0.5, 0, 1.5);
        view = Math.min(MAX_ZOOM, flyZoom * (1 + higher * Mth.square(Mth.sin(t * Mth.PI))));
        if (t >= 1) {
            flying = false;
            view = zoom;
        }
    }

    private static int faded(int argb, float by) {
        return Math.round((argb >>> 24) * by) << 24 | argb & 0xFFFFFF;
    }

    private int fade(int argb) {
        return faded(argb, alpha);
    }

    private int fadeUi(int argb) {
        return faded(argb, alpha * ui);
    }

    // ---- drawing ----

    //? if >=26.4 {
    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
    //?} else if >=1.21.6 {
    /*private int lastMouseX, lastMouseY;
    private float lastPartial;

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        lastPartial = partial;
    *///?} else {
    /*private int lastMouseX, lastMouseY;
    private float lastPartial;

    @Override
    public void renderBackground(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partial) {
    }

    @Override
    public void render(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        extractRenderState(new GuiGraphicsExtractor(graphics, mouseX, mouseY), mouseX, mouseY, partial);
    }

    private void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        lastPartial = partial;
    *///?}
        animate();
        mood = Mood.now();
        ol1v3.landsyn.client.render.Relief.beginFrame();
        RegionCache.beginFrame();
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        ScreenRectangle screen = new ScreenRectangle(0, 0, width, height);
        GpuImage noise = ProceduralTextures.noise();
        TextureSetup noises = new TextureSetup(noise.view, noise.view, noise.view,
            ProceduralTextures.repeat(), ProceduralTextures.repeat(), ProceduralTextures.repeat());
        int opaque = Math.round(255 * alpha);

        if (Dive.map() > 0) {
            submit(g, new MapMesh(MapPipelines.PAPER, noises, screen, screen, MapMesh.paper(pose, eye, mood, width, height, opaque)));
            if (ClientMap.mappable) {
                drawMonsters(g);
                // another layer comes through the bare paper
                if (sheet != ClientMap.layer()) {
                    if (sheet >= 0) sheetAt = System.nanoTime();
                    sheet = ClientMap.layer();
                }
                float there = Math.clamp((System.nanoTime() - sheetAt) / 4e8f, 0f, 1f);
                drawRegions(g, pose, screen, noise, Math.round(opaque * there * there * (3 - 2 * there)));
                drawLife(g, noises, pose);
                if (mood.scorched()) mark(g, noises, pose, width / 2f, height / 2f, width / 2f, height / 2f, 5, 0, fade(0xFFFFFFFF));
            }
            drawRegions(g, noises, pose);
            drawInk(g, noises, pose);
            drawMarkers(g, noises, pose);
            if (ui > 0) drawInterface(g);
            super.extractRenderState(g/*? if <26.4 {*//*, lastMouseX, lastMouseY, lastPartial*//*?}*/);
        } else {
            // paint the land while the map is not there yet
            RegionCache.prepare(playerX(), playerZ());
        }
        float veil = Dive.veil();
        if (veil > 0) {
            submit(g, new MapMesh(MapPipelines.VEIL, noises, screen, screen,
                MapMesh.veil(pose, eye, mood, width, height, Math.round(veil * 255))));
        }
    }

    private static void submit(GuiGraphicsExtractor g, MapMesh mesh) {
        //? if >=1.21.6 {
        ((ol1v3.landsyn.mixin.client.GuiGraphicsExtractorAccessor) g).landsyn$renderState().addGuiElement(mesh);
        //?} else
        /*g.draw(mesh.pipeline(), mesh.textureSetup(), mesh::buildVertices);*/
    }

    private void mark(GuiGraphicsExtractor g, TextureSetup noises, Matrix3x2f pose, float x, float y, float halfW, float halfH, int kind, int extra, int argb) {
        ScreenRectangle screen = new ScreenRectangle(0, 0, width, height);
        ScreenRectangle bounds = screen.intersection(new ScreenRectangle((int) (x - halfW) - 1, (int) (y - halfH) - 1, (int) (2 * halfW) + 3, (int) (2 * halfH) + 3));
        if (bounds == null) return;
        submit(g, new MapMesh(MapPipelines.MARKS, noises, screen, bounds, MapMesh.mark(pose, x, y, halfW, halfH, kind, extra, argb, mood)));
    }

    private void drawRegions(GuiGraphicsExtractor g, Matrix3x2f pose, ScreenRectangle screen, GpuImage noise, int opaque) {
        int size = RegionPainter.REGION_BLOCKS;
        float low = eye.rise(0);
        double x0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
        for (int k = 0; k < 4; k++) {
            double[] at = eye.world((k & 1) * width, (k >> 1) * height, low);
            // mountains just below the screen's edge can still reach into it
            if (k > 1) {
                at[0] -= eye.rightZ() * eye.relief() * 90;
                at[1] += eye.rightX() * eye.relief() * 90;
            }
            x0 = Math.min(x0, at[0]);
            x1 = Math.max(x1, at[0]);
            z0 = Math.min(z0, at[1]);
            z1 = Math.max(z1, at[1]);
        }
        boolean alongZ = eye.stripsAlongZ(), up = eye.nearerUp();
        // strips of regions from far to near, each from the sides to where the camera stands: what is nearer leans over
        int over0 = (int) Math.floor((alongZ ? x0 : z0) / size), over1 = (int) Math.floor((alongZ ? x1 : z1) / size);
        int along0 = (int) Math.floor((alongZ ? z0 : x0) / size), along1 = (int) Math.floor((alongZ ? z1 : x1) / size);
        int middle = Math.clamp((int) Math.floor(eye.standing() / size), along0, along1);
        for (int n = over0; n <= over1; n++) {
            int over = up ? n : over1 + over0 - n;
            List<RegionCache.Region> row = new ArrayList<>();
            for (int d = Math.max(middle - along0, along1 - middle); d >= 0; d--) {
                for (int side = d == 0 ? 1 : -1; side <= 1; side += 2) {
                    int along = middle + d * side;
                    if (along < along0 || along > along1) continue;
                    RegionCache.Region region = alongZ ? RegionCache.get(over, along) : RegionCache.get(along, over);
                    if (region != null && region.ready()) row.add(region);
                }
            }
            for (int band = 0; band < (eye.relief() > 0 ? MapMesh.BANDS : 1); band++) {
                for (int trees = 0; trees < 2; trees++) {
                    for (RegionCache.Region region : row) {
                        if (trees == 1 && !MapMesh.hasTrees(eye, region, band)) continue;
                        ScreenRectangle bounds = screen.intersection(MapMesh.landBounds(eye, region, band));
                        if (bounds == null) continue;
                        TextureSetup textures = new TextureSetup(region.paintView(), region.maskView(), noise.view,
                            RegionCache.paintSampler(), RegionCache.maskSampler(), ProceduralTextures.repeat());
                        if (eye.relief() > 0 && MapMesh.ON_GPU && ol1v3.landsyn.client.render.Relief.working())
                            submit(g, new MapMesh(MapPipelines.RELIEF_STAND_IN, textures, screen, bounds, trees == 0
                                ? MapMesh.relief(pose, eye, mood, region, band, textures, opaque)
                                : MapMesh.treesOnGpu(pose, eye, mood, region, band, textures, opaque)));
                        else submit(g, new MapMesh(MapPipelines.TERRAIN, textures, screen, bounds, trees == 0
                            ? MapMesh.land(pose, eye, mood, region, band, width, height, opaque)
                            : MapMesh.trees(pose, eye, mood, region, band, width, height, opaque)));
                    }
                }
            }
        }
    }

    private void drawMonsters(GuiGraphicsExtractor g) {
        if (view > 9) return;
        for (Monsters.Monster monster : Monsters.near(centerX, centerZ)) {
            int size = (int) Math.clamp(120 / view, 26, 84);
            float bob = Mth.sin(seconds() * 0.8f + monster.seed()) * size * 0.02f;
            drawing(g, Sketches.sketch(monster.sketch()), screenX(monster.x(), monster.z()), screenY(monster.x(), monster.z()) + bob, size, 0xD8FFFFFF, 0);
        }
    }

    private static float seconds() {
        return (System.nanoTime() / 1_000_000L % 3_600_000L) / 1000f;
    }

    /** Smoke over home, firelight at night, birds over the land. */
    private void drawLife(GuiGraphicsExtractor g, TextureSetup noises, Matrix3x2f pose) {
        if (ClientMap.homeX != null && view < 5) {
            float x = screenX(ClientMap.homeX + 0.5, ClientMap.homeZ + 0.5), y = screenY(ClientMap.homeX + 0.5, ClientMap.homeZ + 0.5);
            float tall = Math.clamp(26 / view, 9, 46);
            mark(g, noises, pose, x + 1, y - 5 - tall * 0.5f, tall * 0.32f, tall * 0.5f, 3, 17, fade(0xD0EDE8DC));
        }
        if (mood.night() > 0) {
            float glow = Math.clamp(34 / view, 16, 60);
            int color = faded(fade(0xB0FFB050), mood.night());
            if (ClientMap.homeX != null)
                mark(g, noises, pose, screenX(ClientMap.homeX + 0.5, ClientMap.homeZ + 0.5), screenY(ClientMap.homeX + 0.5, ClientMap.homeZ + 0.5), glow, glow, 2, 3, color);
            for (Pin pin : ClientMap.pins)
                if (PinType.of(pin.type()) == PinType.FIRE && !pin.crossed())
                    mark(g, noises, pose, screenX(pin.x() + 0.5, pin.z() + 0.5), screenY(pin.x() + 0.5, pin.z() + 0.5), glow * 0.7f, glow * 0.7f, 2, pin.id() & 1023, color);
        }
        if (mood.scorched() || mood.skyless() || view > 3 || mood.night() > 0.5f || mood.rain() > 0.5f) return;
        // a few birds, each flock circling its own patch of land
        int cell = 360;
        float time = seconds();
        double wide = width * view / 2, high = height * view / 2;
        if (eye.yaw() != 180) wide = high = Math.hypot(wide, high);
        int gx0 = Math.floorDiv((int) (centerX - wide), cell), gx1 = Math.floorDiv((int) (centerX + wide), cell);
        int gz0 = Math.floorDiv((int) (centerZ - high), cell), gz1 = Math.floorDiv((int) (centerZ + high), cell);
        for (int gz = gz0; gz <= gz1; gz++) {
            for (int gx = gx0; gx <= gx1; gx++) {
                if (Noise.rand(gx, gz, 811) > 0.7f) continue;
                double turn = time * (0.10 + 0.05 * Noise.rand(gx, gz, 812)) * (Noise.rand(gx, gz, 813) > 0.5f ? 1 : -1) + gx * 2.1 + gz;
                double around = 50 + 60 * Noise.rand(gx, gz, 814);
                double fx = (gx + 0.5) * cell + Math.cos(turn) * around, fz = (gz + 0.5) * cell + Math.sin(turn) * around * 0.7;
                if (ClientMap.chunk((int) Math.floor(fx) >> 4, (int) Math.floor(fz) >> 4) == null) continue;
                int count = 3 + (int) (Noise.rand(gx, gz, 815) * 4);
                for (int b = 0; b < count; b++) {
                    double bx = fx + (Noise.rand(b, gx, 816) - 0.5) * 34, bz = fz + (Noise.rand(b, gz, 817) - 0.5) * 26;
                    float h = eye.rise(RegionCache.ground(fx, fz) + 34);
                    float s = Math.clamp(3.4f / view, 2.2f, 6.5f) * (0.8f + 0.4f * Noise.rand(b, gx + gz, 818));
                    // some beats, then a glide
                    float beat = (time * 1.9f + b * 0.37f) % 1, rest = Math.floorMod((int) (time * 1.9f + b * 0.37f), 5) > 2 ? 0 : beat;
                    mark(g, noises, pose, eye.x(bx, bz, h), eye.y(bx, bz, h), s, s, 4, Math.round(rest * 1000), fade(0xE0281E18));
                }
            }
        }
    }

    private void drawRegions(GuiGraphicsExtractor g, TextureSetup noises, Matrix3x2f pose) {
        for (MapRegion region : ClientMap.REGIONS) region(g, noises, pose, region);
        if (LandsynClientApi.overlays().isEmpty()) return;
        MapOverlay.Canvas canvas = new MapOverlay.Canvas() {
            @Override
            public GuiGraphicsExtractor graphics() {
                return g;
            }

            @Override
            public String dimension() {
                return ClientMap.dimension;
            }

            @Override
            public float x(double worldX, double worldZ) {
                return screenX(worldX, worldZ);
            }

            @Override
            public float y(double worldX, double worldZ) {
                return screenY(worldX, worldZ);
            }

            @Override
            public float blocksPerPixel() {
                return view;
            }

            @Override
            public int fade(int argb) {
                return MapScreen.this.fade(argb);
            }

            @Override
            public void region(MapRegion region) {
                MapScreen.this.region(g, noises, pose, region);
            }

            @Override
            public void line(int rgb, float width, float... points) {
                ribbon(g, noises, pose, Ribbon.through(points.length / 2, false, (i, into) -> along(points, i, width / 2, into)), 0xF0000000 | rgb, 0, 0);
            }
        };
        for (MapOverlay overlay : LandsynClientApi.overlays()) {
            try {
                overlay.draw(canvas);
            } catch (Exception e) {
                Landsyn.LOG.error("{} could not draw on the map", overlay.getClass().getName(), e);
            }
        }
    }

    private void along(float[] line, int i, float half, float[] into) {
        float x = line[i * 2], z = line[i * 2 + 1];
        into[0] = screenX(x, z);
        into[1] = screenY(x, z);
        into[2] = half;
        into[3] = x;
        into[4] = z;
    }

    /** An area: its border in ink of its colour, a wash along the inside, and its name across the widest part. */
    private void region(GuiGraphicsExtractor g, TextureSetup noises, Matrix3x2f pose, MapRegion region) {
        ScreenRectangle screen = new ScreenRectangle(0, 0, width, height);
        float midX = 0, midY = 0, wide = 0;
        int dark = 0xE0000000 | (region.color() >> 16 & 255) * 2 / 5 << 16 | (region.color() >> 8 & 255) * 2 / 5 << 8 | (region.color() & 255) * 2 / 5;
        for (float[] line : region.outlines()) {
            int points = line.length / 2, every = Math.max(1, (int) (view / 4));
            if (points / every < 3) every = 1;
            int step = every, kept = points / step;
            if (kept < 3) continue;
            // the hand that drew it shook a little
            Ribbon border = Ribbon.through(kept, true, (i, into) -> {
                along(line, i * step, 0.85f + 0.3f * Noise.rand(i, kept, 821), into);
                into[0] += (Noise.rand(i, 1, 822) - 0.5f) * 1.6f;
                into[1] += (Noise.rand(i, 2, 823) - 0.5f) * 1.6f;
            });
            if (border == null) continue;
            ScreenRectangle size = border.bounds(0), bounds = screen.intersection(border.bounds(14));
            if (size.width() > wide) {
                wide = size.width();
                midX = size.left() + size.width() / 2f;
                midY = size.top() + size.height() / 2f;
            }
            if (bounds == null) continue;
            float deep = Math.clamp(Math.min(size.width(), size.height()) * 0.3f, 2, 13);
            submit(g, new MapMesh(MapPipelines.MARKS, noises, screen, bounds, border.wash(pose, mood, fade(0xB0000000 | region.color() & 0xFFFFFF), deep)));
            ribbon(g, noises, pose, border, 0x60EAD9B6, 0.9f, 0);
            ribbon(g, noises, pose, border, dark, 0, 0);
        }
        if (region.name().isEmpty() || wide < 30) return;
        float scale = Math.clamp(wide * 0.6f / Math.max(Handwriting.width(region.name()), 1), 0.15f, 0.5f);
        if (Handwriting.knows(region.name())) {
            if (Handwriting.width(region.name()) * scale < wide * 1.2f) ink(g, region.name(), midX, midY, scale, dark);
        } else {
            label(g, region.name(), midX, midY - 3);
        }
    }

    private void drawInk(GuiGraphicsExtractor g, TextureSetup noises, Matrix3x2f pose) {
        long now = System.nanoTime();
        ClientMap.WET.values().removeIf(at -> now - at > 3_000_000_000L);
        for (Stroke line : ClientMap.INK) {
            Long at = ClientMap.WET.get(line.points());
            line(g, noises, pose, line, at == null ? 0 : 1 - Math.clamp((now - at) / 3e9f, 0f, 1f));
        }
        if (pen == null) return;
        boolean done = pen.move(penX, penY, this::world);
        Stroke line = done ? pen.finish(this::world) : pen.line();
        if (line != null) line(g, noises, pose, line, 1);
        if (!done) return;
        pen = null;
        if (line != null) ClientMap.draw(line);
    }

    private void line(GuiGraphicsExtractor g, TextureSetup noises, Matrix3x2f pose, Stroke line, float wet) {
        // off the screen altogether
        double reach = Math.hypot(width, height) * view;
        boolean near = false;
        for (int i = 0; i < line.size() && !near; i += 4) near = Math.abs(line.x(i) - centerX) < reach && Math.abs(line.z(i) - centerZ) < reach;
        if (!near) return;
        // it lies over the land without following every bump
        int count = line.size();
        float[] sums = new float[count + 1];
        float widest = 0.01f;
        for (int i = 0; i < count; i++) widest = Math.max(widest, line.width(i));
        float most = widest;
        for (int i = 0; i < count; i++) sums[i + 1] = sums[i] + rise(line.x(i), line.z(i));
        Ribbon ribbon = Ribbon.through(count, false, (i, into) -> {
            float x = line.x(i), z = line.z(i);
            int from = Math.max(i - 14, 0), to = Math.min(i + 15, count);
            float h = (sums[to] - sums[from]) / (to - from), half = line.width(i) * eye.scale(x, z, h) / 2;
            into[0] = eye.x(x, z, h);
            into[1] = eye.y(x, z, h);
            // up close it stays a line, and from far off one still sees it
            float least = 0.7f * line.width(i) / most;
            into[2] = (float) Math.sqrt(half * half / (1 + half * half / 18) + least * least);
            into[3] = x;
            into[4] = z;
        });
        // the paper shows a little around it, or it would be lost on dark woods
        ribbon(g, noises, pose, ribbon, mood.scorched() ? 0x70B08A62 : 0x60EAD9B6, 1.1f, 0);
        ribbon(g, noises, pose, ribbon, 0xF0241812, 0, wet);
    }

    private void ribbon(GuiGraphicsExtractor g, TextureSetup noises, Matrix3x2f pose, @Nullable Ribbon ribbon, int argb, float extra, float wet) {
        if (ribbon == null) return;
        ScreenRectangle screen = new ScreenRectangle(0, 0, width, height), bounds = screen.intersection(ribbon.bounds(extra));
        if (bounds == null) return;
        submit(g, new MapMesh(MapPipelines.MARKS, noises, screen, bounds, ribbon.content(pose, mood, fade(argb), extra, wet)));
    }

    /** Rubs out the line under a point of the screen. */
    private boolean rub(double mx, double my) {
        Stroke hit = null;
        double nearest = 6 * 6;
        for (Stroke line : ClientMap.INK) {
            float ax = screenX(line.x(0), line.z(0)), ay = screenY(line.x(0), line.z(0));
            for (int i = 1; i < line.size(); i++) {
                float bx = screenX(line.x(i), line.z(i)), by = screenY(line.x(i), line.z(i));
                double dx = bx - ax, dy = by - ay, t = Math.clamp(((mx - ax) * dx + (my - ay) * dy) / Math.max(dx * dx + dy * dy, 1e-6), 0.0, 1.0);
                double d = Mth.square(ax + dx * t - mx) + Mth.square(ay + dy * t - my);
                if (d < nearest) {
                    nearest = d;
                    hit = line;
                }
                ax = bx;
                ay = by;
            }
        }
        if (hit == null) return false;
        ClientMap.erase(hit);
        return true;
    }

    private int penButtonY() {
        return listButtonY() + 20;
    }

    private boolean overPenButton(double mx, double my) {
        return ClientMap.rules().drawing() && mx >= width - 27 && mx < width - 5 && my >= penButtonY() - 3 && my < penButtonY() + 17;
    }

    private void takePen(boolean out) {
        drawing = out;
        pen = null;
        if (!out) return;
        cancelPin();
        closeList();
        menuPin = null;
        menuSpot = null;
        MapSounds.quill();
    }

    private void drawMarkers(GuiGraphicsExtractor g, TextureSetup noises, Matrix3x2f pose) {
        for (Landmark rumour : ClientMap.rumours) {
            Identifier texture = landmarkTexture(rumour.icon(), true);
            if (texture == null) continue;
            float x = screenX(rumour.x(), rumour.z()), y = screenY(rumour.x(), rumour.z());
            int size = sketchSize() + 2;
            boolean drawn = sketched(rumour);
            drawing(g, texture, x, y, size, drawn ? 0xF0FFFFFF : 0xB04A4038, 0);
            if (!rumour.icon().equals("sketch/treasure"))
                ink(g, rumour.label().isEmpty() ? "?" : rumour.label() + "?", x, y + size * 0.5f + 5, 0.22f, 0xD04A4038);
        }
        if (ClientMap.homeX != null) icon(g, "bed", ClientMap.homeX + 0.5, ClientMap.homeZ + 0.5, 12, 0xFFFFFFFF, 0);
        for (Landmark landmark : ClientMap.landmarks) {
            Identifier texture = landmarkTexture(landmark.icon(), false);
            if (texture == null) continue;
            float x = screenX(landmark.x() + 0.5, landmark.z() + 0.5), y = screenY(landmark.x() + 0.5, landmark.z() + 0.5);
            if (sketched(landmark)) {
                int size = sketchSize();
                drawing(g, texture, x, y - size * 0.35f * eye.relief(), size, 0xFFFFFFFF, 0);
                if (!landmark.label().isEmpty()) label(g, landmark.label(), x, y + size / 2f);
            } else {
                iconAt(g, texture, x, y, 14, 0xFFFFFFFF, 0);
                if (!landmark.label().isEmpty()) label(g, landmark.label(), x, y + 9);
            }
        }
        for (Pin pin : ClientMap.pins) {
            if (renaming != null && renaming.id() == pin.id() && PinType.of(pin.type()) == PinType.NOTE) continue;
            boolean carried = carrying && held != null && held.id() == pin.id();
            double wx = carried ? carriedX : pin.x() + 0.5, wz = carried ? carriedZ : pin.z() + 0.5;
            float x = screenX(wx, wz), y = screenY(wx, wz) - (carried ? 2 : 0);
            if (!onScreen(x, y, 150)) continue;
            if (pin.id() == ClientMap.tracked) mark(g, noises, pose, x, y, 17, 17, 2, 7, fade(0xC0FFD27A));
            if (PinType.of(pin.type()) == PinType.NOTE) {
                float w = ink(g, pin.label(), x, y, noteScale(), pin.crossed() ? faded(INK, 0.6f) : INK);
                if (pin.crossed()) {
                    g.pose().pushMatrix();
                    g.pose().translate(x, y);
                    g.pose().rotate(-0.03f);
                    g.fill((int) (-w / 2) - 3, 0, (int) (w / 2) + 3, 1, fade(0xE05A2418));
                    g.pose().popMatrix();
                }
                continue;
            }
            iconAt(g, pinTexture(PinType.of(pin.type())), x, y, 11, pin.crossed() ? 0xB0D8CDB8 : 0xFFFFFFFF, 0);
            if (pin.crossed()) drawing(g, icon("strike"), x, y, 16, 0xFF4A1A12, 0);
            if (!pin.label().isEmpty()) label(g, pin.label(), x, y + 7);
        }
        if (ClientMap.mooring != null) {
            double wx = ClientMap.mooring.getX() + 0.5, wz = ClientMap.mooring.getZ() + 0.5;
            boolean boat = ClientMap.mooringKind.equals("boat");
            float sway = boat ? Mth.sin(seconds() * 1.3f) : 0;
            iconAt(g, icon(boat ? "boat" : "mount"), screenX(wx, wz), screenY(wx, wz) + sway * 0.5f, 12, 0xFFFFFFFF, sway * 5);
        }
        if (ClientMap.grave != null) {
            float x = screenX(ClientMap.grave.getX() + 0.5, ClientMap.grave.getZ() + 0.5), y = screenY(ClientMap.grave.getX() + 0.5, ClientMap.grave.getZ() + 0.5);
            iconAt(g, icon("grave"), x, y, 14, 0xFFFFFFFF, 0);
            label(g, net.minecraft.client.resources.language.I18n.get("landsyn.grave"), x, y + 9);
        }
        for (ClientMap.OtherPlayer other : ClientMap.players) {
            float x = screenX(other.x(), other.z()), y = screenY(other.x(), other.z());
            iconAt(g, icon("other_player"), x, y, 10, 0xFFE9E2D0, other.yaw() - eye.yaw());
            label(g, other.name(), x, y + 7);
        }
        var player = Minecraft.getInstance().player;
        if (player != null) icon(g, "player", player.getX(), player.getZ(), 12, 0xFFFFFFFF, player.getYRot() - eye.yaw());

        long now = System.nanoTime() / 1_000_000;
        ClientMap.PINGS.removeIf(ping -> now - ping.at() > ClientMap.Ping.LIFE);
        for (ClientMap.Ping ping : ClientMap.PINGS) {
            float age = (now - ping.at()) / (float) ClientMap.Ping.LIFE;
            // off the map's edge: shown at the edge
            float x = Math.clamp(screenX(ping.x(), ping.z()), 14, width - 14), y = Math.clamp(screenY(ping.x(), ping.z()), 14, height - 22);
            mark(g, noises, pose, x, y, 24, 24, 1, Math.round(age * 1000), fade(0xFFF4E3BC));
            mark(g, noises, pose, x, y, 22.6f, 22.6f, 1, Math.round(age * 1000), fade(0xFF9A2E1C));
            if (player != null && !ping.name().equals(player.getGameProfile().name()))
                label(g, ping.name(), x, y + 7);
        }
    }

    private static boolean sketched(Landmark landmark) {
        return landmark.icon().startsWith("structure/") || landmark.icon().startsWith("sketch/");
    }

    private int sketchSize() {
        return (int) Math.clamp(30 / Math.sqrt(view), 14, 58);
    }

    private float noteScale() {
        return (float) Math.clamp(0.34 / Math.pow(view, 0.35), 0.17, 0.5);
    }

    private void icon(GuiGraphicsExtractor g, String name, double wx, double wz, int size, int color, float rotation) {
        iconAt(g, icon(name), screenX(wx, wz), screenY(wx, wz), size, color, rotation);
    }

    /** A white silhouette with a soft dark shadow, centred on x, y. */
    private void iconAt(GuiGraphicsExtractor g, Identifier texture, float x, float y, int size, int color, float rotation) {
        drawing(g, texture, x + 1, y + 1, size, 0x70000000, rotation);
        drawing(g, texture, x, y, size, color, rotation);
    }

    private void drawing(GuiGraphicsExtractor g, Identifier texture, float x, float y, int size, int color, float rotation) {
        if (!onScreen(x, y, size)) return;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        if (rotation != 0) g.pose().rotate(rotation * Mth.DEG_TO_RAD);
        g.blit(GuiPipeline.TEXTURED, texture, -size / 2, -size / 2, 0, 0, size, size, 64, 64, 64, 64, fade(color));
        g.pose().popMatrix();
    }

    /** A name under a mark, in the game's font (a plain string: a Component is taken apart again for every frame). */
    /** Pin and place names on the map: EB Garamond ({@code assets/landsyn/font/labels.json}), the game's font for the rest. */
    private static final Identifier LABEL_FONT = Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "labels");
    //? if >=1.21.9 {
    private static final net.minecraft.network.chat.Style LABELS = net.minecraft.network.chat.Style.EMPTY.withFont(new net.minecraft.network.chat.FontDescription.Resource(LABEL_FONT));
    //?} else
    /*private static final net.minecraft.network.chat.Style LABELS = net.minecraft.network.chat.Style.EMPTY.withFont(LABEL_FONT);*/

    private static boolean warmed;

    /// Loads the map's pictures before the first frame that makes letters of the label font: in 26.4 a picture first
    /// loaded in that frame could come out mixed with a page of letters.
    private static void warmTextures() {
        if (warmed) return;
        warmed = true;
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.getResourceManager().listResources("textures/gui", id -> id.getPath().endsWith(".png")).keySet().stream()
            .filter(id -> !id.getPath().contains("/sprites/") && (id.getNamespace().equals(Landsyn.MOD_ID) || id.getPath().startsWith("textures/gui/sketches/"))).forEach(id -> minecraft.getTextureManager().getTexture(id));
    }

    private void label(GuiGraphicsExtractor g, String text, float x, float y) {
        if (x < -200 || x > width + 200 || y < -20 || y > height + 20) return;
        Component name = Component.literal(text).withStyle(LABELS);
        int w = font.width(name);
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(0.9f, 0.9f);
        g.text(font, name, -w / 2, 0, fade(TEXT), true);
        g.pose().popMatrix();
    }

    /** Handwriting on a faint wash of bare paper, so it reads over dark woods; returns its width. */
    private float ink(GuiGraphicsExtractor g, String text, float x, float y, float scale, int color) {
        return Handwriting.draw(g, text, x, y, scale, fade(color), fade(HALO), 1.1f);
    }

    private void drawInterface(GuiGraphicsExtractor g) {
        int mx = g.mouseX(), my = g.mouseY();

        // biome under the cursor, top right
        double[] at = world(mx, my);
        Component biome = biomeName(at[0], at[1]);
        if (biome != null) g.text(font, biome, width - 10 - font.width(biome), 9, fadeUi(TEXT), true);
        // where that is, and how far off
        if (ClientMap.mappable && ClientMap.rules().coordinates()) {
            Component spot = Component.translatable("landsyn.spot", (int) Math.floor(at[0]), (int) Math.floor(at[1]), Math.round(Math.hypot(at[0] - playerX(), at[1] - playerZ())));
            small(g, spot, width - 10 - font.width(spot) * 0.75f, 20);
        }

        if (!ClientMap.mappable) centered(g, Component.translatable("landsyn.unmappable"), height / 2f);
        else if (!ClientMap.ready()) centered(g, Component.translatable("landsyn.no_server"), height / 2f);

        drawFurniture(g);

        // pin shapes, down the right edge
        PinType[] types = PIN_TYPES;
        for (int i = 0; i < types.length; i++) {
            int px = width - 24, y = 34 + i * 20;
            boolean selected = i == selectedPin;
            if (selected) g.fill(px - 3, y - 3, px + 17, y + 17, fadeUi(0x55000000));
            int color = selected ? 0xFFFFFFFF : overPinType(i, mx, my) ? 0xEEFFFFFF : 0xAAFFFFFF;
            g.blit(GuiPipeline.TEXTURED, pinTexture(types[i]), px + 1, y + 1, 0, 0, 14, 14, 64, 64, 64, 64, fadeUi(0x60000000));
            g.blit(GuiPipeline.TEXTURED, pinTexture(types[i]), px, y, 0, 0, 14, 14, 64, 64, 64, 64, fadeUi(color));
        }

        int ly = listButtonY();
        boolean overList = overListButton(mx, my);
        if (findBox != null) g.fill(width - 27, ly - 3, width - 7, ly + 17, fadeUi(0x55000000));
        g.blit(GuiPipeline.TEXTURED, icon("list"), width - 23, ly + 1, 0, 0, 14, 14, 64, 64, 64, 64, fadeUi(0x60000000));
        g.blit(GuiPipeline.TEXTURED, icon("list"), width - 24, ly, 0, 0, 14, 14, 64, 64, 64, 64, fadeUi(findBox != null ? 0xFFFFFFFF : overList ? 0xEEFFFFFF : 0xAAFFFFFF));
        int penY = penButtonY();
        if (!ClientMap.rules().drawing()) penY = -100;
        if (drawing) g.fill(width - 27, penY - 3, width - 7, penY + 17, fadeUi(0x55000000));
        g.blit(GuiPipeline.TEXTURED, icon("pen"), width - 23, penY + 1, 0, 0, 14, 14, 64, 64, 64, 64, fadeUi(0x60000000));
        g.blit(GuiPipeline.TEXTURED, icon("pen"), width - 24, penY, 0, 0, 14, 14, 64, 64, 64, 64, fadeUi(drawing ? 0xFFFFFFFF : overPenButton(mx, my) ? 0xEEFFFFFF : 0xAAFFFFFF));
        if (findBox != null) drawList(g, mx, my);

        if (ClientMap.layered()) {
            for (int i = 0; i < Layers.MOST; i++) {
                int y = layerY(i), color = i == ClientMap.layer() ? 0xFFF4E6CC : overLayer(i, mx, my) ? 0xE0E8DFCC : 0x80E8DFCC;
                g.fill(LAYER_X + 1, y + 1, LAYER_X + 17, y + 4, fadeUi(0x70000000));
                g.fill(LAYER_X, y, LAYER_X + 16, y + 3, fadeUi(color));
                // where the player is
                if (i == ClientMap.ownLayer()) g.fill(LAYER_X + 6, y - 4, LAYER_X + 10, y, fadeUi(0xFFE0552C));
                if (overLayer(i, mx, my) || i == ClientMap.layer() && !overAnyLayer(mx, my)) small(g, Component.translatable("landsyn.layer." + i), LAYER_X + 22, y - 2);
            }
        }

        // hints, bottom left
        String[] hints = drawing ? new String[] {"ink_stop", "ink_undo", "ink_move", "ink_rub", "ink"} : creative() ? new String[] {"export", "find", "draw", "ping", "teleport", "menu", "move", "cross", "add"} : new String[] {"export", "find", "draw", "ping", "menu", "move", "cross", "add"};
        int line = 0;
        for (String hint : hints)
            if ((ClientMap.serverHasMod || !hint.equals("ping")) && (ClientMap.rules().drawing() || !hint.equals("draw"))) small(g, Component.translatable("landsyn.hint." + hint), 10, height - 11 - line++ * 9);
        Component saved = MapExport.message();
        if (saved != null) centered(g, saved, 12);

        // visible to other players, bottom right
        if (ClientMap.serverHasMod && ClientMap.sharingAllowed) {
            Component text = Component.translatable("landsyn.visible");
            int bx = width - 24 - font.width(text), by = height - 13;
            g.fill(bx, by, bx + 9, by + 9, fadeUi(0xFFE8DFCC));
            g.fill(bx + 1, by + 1, bx + 8, by + 8, fadeUi(0xFF3a2a1c));
            if (ClientMap.visibleToOthers) g.fill(bx + 2, by + 2, bx + 7, by + 7, fadeUi(0xFFE8DFCC));
            g.text(font, text, bx + 14, by + 1, fadeUi(TEXT), true);
        }

        if (menuPin != null || menuSpot != null) drawMenu(g, mx, my);
        if (nameBox != null && renaming == null && PinType.of(selectedPin) != PinType.NOTE)
            iconAt(g, pinTexture(PinType.of(selectedPin)), screenX(pendingX + 0.5, pendingZ + 0.5), screenY(pendingX + 0.5, pendingZ + 0.5), 11, 0xFFFFFFFF, 0);
    }

    private int menuWidth() {
        int w = 0;
        for (String row : menu()) w = Math.max(w, font.width(menuText(row)));
        return w + 12;
    }

    private Component menuText(String row) {
        boolean stop = row.equals("track") && menuPin != null && menuPin.id() == ClientMap.tracked;
        return Component.translatable("landsyn.menu." + (stop ? "untrack" : row));
    }

    private void openMenu(Pin pin, double mx, double my) {
        menuPin = pin;
        menuSpot = null;
        placeMenu(mx, my);
    }

    private void openSpotMenu(double[] at, double mx, double my) {
        menuPin = null;
        menuSpot = at;
        placeMenu(mx, my);
    }

    private void placeMenu(double mx, double my) {
        menuX = Math.clamp((int) mx + 2, 4, Math.max(4, width - menuWidth() - 4));
        menuY = Math.clamp((int) my + 2, 4, Math.max(4, height - menu().length * ROW - 4));
    }

    private void drawMenu(GuiGraphicsExtractor g, int mx, int my) {
        int w = menuWidth();
        String[] rows = menu();
        g.fill(menuX, menuY, menuX + w, menuY + rows.length * ROW, fadeUi(0xC0281C12));
        for (int i = 0; i < rows.length; i++) {
            int y = menuY + i * ROW;
            boolean over = mx >= menuX && mx < menuX + w && my >= y && my < y + ROW;
            if (over) g.fill(menuX, y, menuX + w, y + ROW, fadeUi(0x40F2EBDD));
            g.text(font, menuText(rows[i]), menuX + 6, y + 3, fadeUi(over ? 0xFFFFFFFF : TEXT), true);
        }
    }

    /** True when the click was on the menu. */
    private boolean clickMenu(double mx, double my) {
        Pin pin = menuPin;
        double[] spot = menuSpot;
        String[] rows = menu();
        menuPin = null;
        menuSpot = null;
        if (pin == null && spot == null || mx < menuX || mx >= menuX + menuWidth() || my < menuY || my >= menuY + rows.length * ROW) return false;
        if (spot != null) {
            teleport(spot[0], spot[1]);
            return true;
        }
        switch (rows[(int) (my - menuY) / ROW]) {
            case "rename" -> rename(pin);
            case "track" -> {
                int id = pin.id() == ClientMap.tracked ? 0 : pin.id();
                ClientMap.send(Msg.build(Msg.C_TRACK_PIN, out -> out.writeInt(id)));
                MapSounds.quill();
            }
            default -> {
                ClientMap.send(Msg.build(Msg.C_REMOVE_PIN, out -> out.writeInt(pin.id())));
                MapSounds.strike();
            }
        }
        return true;
    }

    // ---- the list of places ----

    private int listButtonY() {
        return 34 + PIN_TYPES.length * 20 + 8;
    }

    private boolean overListButton(double mx, double my) {
        int y = listButtonY();
        return mx >= width - 27 && mx < width - 7 && my >= y - 3 && my < y + 17;
    }

    private int listX() {
        return width - 34 - LIST_WIDTH;
    }

    private int listRows(int places) {
        return Math.min(places, Math.max(1, (height - 34 - 18 - 24 - (left > 0 ? 20 : 0)) / ROW));
    }

    private void toggleList() {
        if (findBox != null) {
            closeList();
            return;
        }
        Component hint = Component.translatable("landsyn.find");
        findBox = new EditBox(font, listX() + 6, 38, LIST_WIDTH - 12, 12, hint);
        findBox.setBordered(false);
        findBox.setMaxLength(40);
        findBox.setHint(hint);
        findBox.setResponder(text -> listScroll = 0);
        listScroll = 0;
        left = ClientMap.rules().importing() && ClientMap.ready() && ClientMap.mappable ? OtherMaps.find().size() : 0;
        addRenderableWidget(findBox);
        setFocused(findBox);
        MapSounds.quill();
    }

    private void closeList() {
        if (findBox != null) removeWidget(findBox);
        findBox = null;
    }

    private List<Places.Place> places() {
        return findBox == null ? List.of() : Places.find(findBox.getValue(), playerX(), playerZ());
    }

    /** Below the list, when another map mod left waypoints here. */
    private int leftY() {
        return 56 + Math.max(1, listRows(places().size())) * ROW;
    }

    private boolean overLeft(double mx, double my) {
        return left > 0 && findBox != null && mx >= listX() && mx < listX() + LIST_WIDTH && my >= leftY() && my < leftY() + 16;
    }

    private int listRow(double mx, double my, int rows) {
        if (mx < listX() || mx >= listX() + LIST_WIDTH || my < 51 || my >= 51 + rows * ROW) return -1;
        return (int) (my - 51) / ROW + listScroll;
    }

    private void drawList(GuiGraphicsExtractor g, int mx, int my) {
        List<Places.Place> places = places();
        int rows = listRows(places.size()), x = listX(), over = listRow(mx, my, rows);
        listScroll = Math.clamp(listScroll, 0, places.size() - rows);
        g.fill(x, 34, x + LIST_WIDTH, 52 + Math.max(1, rows) * ROW, fadeUi(0xC0281C12));
        g.fill(x + 5, 48, x + LIST_WIDTH - 5, 49, fadeUi(0x70F2EBDD));
        if (places.isEmpty()) g.text(font, Component.translatable("landsyn.find.nothing"), x + 6, 54, fadeUi(TEXT_DIM), true);
        for (int i = 0; i < rows; i++) {
            Places.Place place = places.get(i + listScroll);
            int y = 51 + i * ROW;
            if (over == i + listScroll) g.fill(x, y, x + LIST_WIDTH, y + ROW, fadeUi(0x40F2EBDD));
            int tint = place.crossed() ? 0x90FFFFFF : 0xFFFFFFFF;
            if (place.ink()) g.fill(x + 3, y + 1, x + 15, y + 13, fadeUi(0xFFE0CDA8));
            g.blit(GuiPipeline.TEXTURED, place.icon(), x + 4, y + 2, 0, 0, 10, 10, 64, 64, 64, 64, fadeUi(tint));
            String far = Long.toString(Math.round(place.distance(playerX(), playerZ())));
            int farX = x + LIST_WIDTH - 5 - font.width(far);
            g.text(font, far, farX, y + 3, fadeUi(TEXT_DIM), true);
            String name = place.name();
            if (font.width(name) > farX - x - 24) name = font.plainSubstrByWidth(name, farX - x - 30) + "...";
            int color = place.pin() != 0 && place.pin() == ClientMap.tracked ? 0xFFFFD27A : place.crossed() ? TEXT_DIM : TEXT;
            g.text(font, name, x + 19, y + 3, fadeUi(color), true);
        }
        if (left > 0) {
            int y = leftY();
            g.fill(x, y, x + LIST_WIDTH, y + 16, fadeUi(overLeft(mx, my) ? 0xE04A3622 : 0xC0281C12));
            small(g, Component.translatable("landsyn.import", left), x + 6, y + 5);
        }
    }

    /** A compass rose and a scale, in ink, top left. The scale only means something while the map lies flat. */
    private static final int LAYER_X = 14;

    private static int layerY(int layer) {
        return 92 + (Layers.MOST - 1 - layer) * 11;
    }

    private static boolean overLayer(int layer, double mx, double my) {
        return mx >= LAYER_X - 4 && mx < LAYER_X + 20 && my >= layerY(layer) - 5 && my < layerY(layer) + 6;
    }

    private static boolean overAnyLayer(double mx, double my) {
        for (int i = 0; i < Layers.MOST; i++) if (overLayer(i, mx, my)) return true;
        return false;
    }

    private void drawFurniture(GuiGraphicsExtractor g) {
        g.pose().pushMatrix();
        g.pose().translate(35, 31);
        g.pose().rotate((180 - eye.yaw()) * Mth.DEG_TO_RAD);
        g.blit(GuiPipeline.TEXTURED, Sketches.sketch("compass"), -25, -25, 0, 0, 50, 50, 64, 64, 64, 64, fadeUi(0xFFFFFFFF));
        g.pose().popMatrix();
        float flat = ui * (1 - Math.clamp(eye.relief() * 4, 0f, 1f));
        if (flat <= 0.02f) return;
        int blocks = 10;
        for (int n : new int[] {25, 50, 100, 250, 500, 1000}) if (n / view <= 84) blocks = n;
        int length = Math.round(blocks / view), x = 12, y = 64;
        g.fill(x - 2, y - 2, x + length + 2, y + 5, fade(faded(0x90E0CDA8, flat)));
        g.fill(x, y, x + length, y + 3, fade(faded(INK, flat)));
        for (int i = 0; i < 4; i += 2) g.fill(x + length * i / 4 + 1, y + 1, x + length * (i + 1) / 4, y + 2, fade(faded(0xFFE0CDA8, flat)));
        String text = Component.translatable("landsyn.scale", blocks).getString();
        float before = alpha;
        alpha *= flat;
        ink(g, text, x + (Handwriting.knows(text) ? Handwriting.width(text) * 0.22f : font.width(text)) / 2, y + 12, 0.22f, INK);
        alpha = before;
    }

    private void small(GuiGraphicsExtractor g, Component text, float x, float y) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(0.75f, 0.75f);
        g.text(font, text, 0, 0, fadeUi(TEXT_DIM), true);
        g.pose().popMatrix();
    }

    private void centered(GuiGraphicsExtractor g, Component text, float y) {
        g.text(font, text, (int) (width / 2f - font.width(text) / 2f), (int) y, fadeUi(TEXT), true);
    }

    private static @Nullable Component biomeName(double x, double z) {
        ChunkSummary chunk = ClientMap.chunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
        if (chunk == null) return null;
        Identifier id = Identifier.tryParse(chunk.biome);
        if (id == null) return null;
        return Component.translatable("biome." + id.getNamespace() + "." + id.getPath());
    }

    public static Identifier icon(String name) {
        return ICONS.computeIfAbsent(name, n -> Identifier.fromNamespaceAndPath(Landsyn.MOD_ID, "textures/gui/icons/" + n + ".png"));
    }

    /** Icons are looked up every frame: each made once. */
    private static final java.util.Map<String, Identifier> ICONS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final PinType[] PIN_TYPES = PinType.values();

    private static Identifier pinTexture(PinType type) {
        return icon("pin_" + type.id);
    }

    /** The picture for a landmark's icon; null for a structure that is not to be drawn. */
    static @Nullable Identifier landmarkTexture(String icon, boolean rough) {
        if (icon.startsWith("sketch/")) return Sketches.named(icon.substring("sketch/".length()), rough);
        if (icon.startsWith("structure/")) return Sketches.of(icon.substring("structure/".length()), rough);
        Identifier id = Identifier.tryParse(icon);
        if (id == null) return icon("boss");
        if (id.getNamespace().equals(Landsyn.MOD_ID)) return icon(id.getPath());
        return Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/gui/landsyn/" + id.getPath() + ".png");
    }

    // ---- input ----

    private boolean overPinType(int i, double mx, double my) {
        int px = width - 24, y = 34 + i * 20;
        return mx >= px - 3 && mx < px + 17 && my >= y - 3 && my < y + 17;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (Dive.running()) return true;
        if (nameBox != null && nameBox.isMouseOver(event.x(), event.y())) return super.mouseClicked(event, doubleClick);
        if (findBox != null && findBox.isMouseOver(event.x(), event.y())) return super.mouseClicked(event, doubleClick);
        double mx = event.x(), my = event.y();
        dragLength = 0;
        held = null;
        carrying = false;
        flying = false;
        if (menuPin != null || menuSpot != null) {
            clickMenu(mx, my);
            dragLength = 100;
            return true;
        }
        if (overPenButton(mx, my)) {
            takePen(!drawing);
            dragLength = 100;
            return true;
        }
        if (overListButton(mx, my)) {
            drawing = false;
            toggleList();
            dragLength = 100;
            return true;
        }
        if (overLeft(mx, my)) {
            OtherMaps.take();
            left = 0;
            MapSounds.quill();
            dragLength = 100;
            return true;
        }
        if (findBox != null) {
            List<Places.Place> places = places();
            int row = listRow(mx, my, listRows(places.size()));
            if (row >= 0) {
                if (row < places.size()) flyTo(places.get(row).x(), places.get(row).z());
                dragLength = 100;
                return true;
            }
            setFocused(null);
        }

        for (int i = 0; ClientMap.layered() && i < Layers.MOST; i++) {
            if (!overLayer(i, mx, my)) continue;
            ClientMap.look(i);
            dragLength = 100;
            return true;
        }
        for (int i = 0; i < PIN_TYPES.length; i++) {
            if (!overPinType(i, mx, my)) continue;
            selectedPin = i;
            drawing = false;
            dragLength = 100; // not a click on the map
            return true;
        }
        if (ClientMap.serverHasMod && ClientMap.sharingAllowed && mx >= width - 26 - font.width(Component.translatable("landsyn.visible")) && my >= height - 15) {
            boolean visible = !ClientMap.visibleToOthers;
            ClientMap.visibleToOthers = visible;
            ClientMap.send(Msg.build(Msg.C_SET_VISIBLE, out -> out.writeBoolean(visible)));
            dragLength = 100;
            return true;
        }

        if (nameBox != null) {
            confirmPin();
            dragLength = 100;
            return true;
        }
        if (!ClientMap.ready() || !ClientMap.mappable) return true;
        if (drawing) {
            if (event.isLeftMouse() && pen == null) {
                arrive();
                zoom = view;
                penX = mx;
                penY = my;
                pen = new InkPen(mx, my, view, this::world);
            } else if (event.isRightMouse() && rub(mx, my)) {
                MapSounds.strike();
            }
            return true;
        }
        Pin hit = pinAt(mx, my);
        if (event.isRightMouse() && hit != null) {
            openMenu(hit, mx, my);
            dragLength = 100;
        } else if (event.isRightMouse() && creative()) {
            openSpotMenu(world(mx, my), mx, my);
            dragLength = 100;
        } else if (event.isLeftMouse() && hit != null) {
            held = hit;
        } else if (event.isLeftMouse() && doubleClick && hit == null) {
            double[] at = world(mx, my);
            startPin((int) Math.floor(at[0]), (int) Math.floor(at[1]));
        }
        return true;
    }

    /** A click that was no drag: cross a pin off, or ping. */
    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (Dive.running()) return true;
        if (pen != null && event.isLeftMouse()) {
            pen.lift();
            return true;
        }
        if (drawing) return super.mouseReleased(event);
        Pin moved = carrying ? held : null;
        held = null;
        carrying = false;
        if (moved != null) {
            edit(moved, (int) Math.floor(carriedX), (int) Math.floor(carriedZ), moved.label());
            return true;
        }
        if (dragLength < 3 && nameBox == null && ClientMap.ready() && ClientMap.mappable) {
            if (event.isMiddleMouse() && ClientMap.serverHasMod) {
                double[] at = world(event.x(), event.y());
                ping(at[0], at[1]);
                return true;
            }
            Pin hit = event.isLeftMouse() ? pinAt(event.x(), event.y()) : null;
            if (hit != null) {
                ClientMap.send(Msg.build(Msg.C_CROSS_PIN, out -> out.writeInt(hit.id())));
                MapSounds.strike();
                return true;
            }
        }
        return super.mouseReleased(event);
    }

    public static void ping(double x, double z) {
        ClientMap.send(Msg.build(Msg.C_PING, out -> {
            out.writeFloat((float) x);
            out.writeFloat((float) z);
        }));
    }

    private @Nullable Pin pinAt(double mx, double my) {
        Pin best = null;
        double nearest = 8 * 8;
        for (Pin pin : ClientMap.pins) {
            double dx = Math.abs(screenX(pin.x() + 0.5, pin.z() + 0.5) - mx), dy = Math.abs(screenY(pin.x() + 0.5, pin.z() + 0.5) - my);
            if (PinType.of(pin.type()) == PinType.NOTE)
                dx = Math.max(0, dx - (Handwriting.knows(pin.label()) ? Handwriting.width(pin.label()) * noteScale() : font.width(pin.label())) / 2);
            double d = dx * dx + dy * dy;
            if (d < nearest) {
                nearest = d;
                best = pin;
            }
        }
        return best;
    }

    /** Moves or renames a pin, here at once and then wherever the map is kept. */
    private static void edit(Pin pin, int x, int z, String label) {
        List<Pin> pins = new ArrayList<>(ClientMap.pins);
        pins.replaceAll(p -> p.id() == pin.id() ? new Pin(p.id(), x, z, p.type(), label, p.crossed()) : p);
        ClientMap.pins = pins;
        ClientMap.send(Msg.build(Msg.C_EDIT_PIN, out -> {
            out.writeInt(pin.id());
            out.writeInt(x);
            out.writeInt(z);
            out.writeUTF(label);
        }));
        MapSounds.quill();
    }

    private static boolean creative() {
        var player = Minecraft.getInstance().player;
        return player != null && (player.isCreative() || player.isSpectator());
    }

    /**
     * Puts the player on the ground at that spot, in the layer looked at under a roof, and closes the map. A server
     * with the mod does it itself; any other only takes the game's own command, for those allowed to use it.
     */
    private void teleport(double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z), layer = ClientMap.layer();
        if (ClientMap.serverHasMod) {
            ClientMap.send(Msg.build(Msg.C_TELEPORT, out -> {
                out.writeInt(bx);
                out.writeInt(bz);
                out.writeByte(layer);
            }));
        } else {
            var minecraft = Minecraft.getInstance();
            var level = minecraft.level;
            if (level == null || minecraft.getConnection() == null) return;
            String under = ClientMap.layered() ? " under " + (Layers.bottom(level, layer + 1) - 1) : "";
            // the game's own command puts no one on water: onto its surface, as the map knows it
            ChunkSummary chunk = ClientMap.layered() ? null : ClientMap.chunk(bx >> 4, bz >> 4);
            if (chunk != null && chunk.water((bx & 15) >> 1, (bz & 15) >> 1) > 0) {
                int y = ClientMap.minY + chunk.height((bx & 15) >> 2, (bz & 15) >> 2) * 2 + 1;
                minecraft.getConnection().sendCommand("tp @s " + bx + ".5 " + y + " " + bz + ".5");
            } else minecraft.getConnection().sendCommand("spreadplayers " + bx + " " + bz + " 0 " + (chunk == null && !ClientMap.layered() ? 8 : 1) + under + " false @s");
        }
        MapSounds.close();
        leave();
    }

    private void rename(Pin pin) {
        renaming = pin;
        openNameBox(pin.x(), pin.z(), PinType.of(pin.type()) == PinType.NOTE);
        nameBox.setValue(pin.label());
    }

    private void startPin(int x, int z) {
        renaming = null;
        openNameBox(x, z, PinType.of(selectedPin) == PinType.NOTE);
    }

    private void openNameBox(int x, int z, boolean note) {
        pendingX = x;
        pendingZ = z;
        Component hint = Component.translatable(note ? "landsyn.note" : "landsyn.pin_name");
        int bx = Math.round(screenX(x + 0.5, z + 0.5)) - 50, by = Math.round(screenY(x + 0.5, z + 0.5)) + (note ? -7 : 9);
        nameBox = new EditBox(font, Math.clamp(bx, 4, width - 104), Math.clamp(by, 4, height - 18), 100, 14, hint);
        nameBox.setMaxLength(40);
        nameBox.setHint(hint);
        addRenderableWidget(nameBox);
        setFocused(nameBox);
    }

    private void confirmPin() {
        if (nameBox == null) return;
        String label = nameBox.getValue().trim();
        int x = pendingX, z = pendingZ, type = selectedPin;
        Pin old = renaming;
        cancelPin();
        if (old != null) {
            if (!label.equals(old.label()) && !(label.isEmpty() && PinType.of(old.type()) == PinType.NOTE)) edit(old, old.x(), old.z(), label);
            return;
        }
        if (label.isEmpty() && PinType.of(type) == PinType.NOTE) return;
        ClientMap.send(Msg.build(Msg.C_ADD_PIN, out -> {
            out.writeInt(x);
            out.writeInt(z);
            out.writeByte(type);
            out.writeUTF(label);
        }));
        MapSounds.quill();
    }

    private void cancelPin() {
        if (nameBox != null) removeWidget(nameBox);
        nameBox = null;
        renaming = null;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (Dive.running()) return true;
        if (nameBox != null && nameBox.isFocused() && nameBox.isMouseOver(event.x(), event.y())) return super.mouseDragged(event, dx, dy);
        if (drawing && event.isRightMouse()) {
            if (rub(event.x(), event.y())) MapSounds.strike();
            return true;
        }
        if (drawing && event.isLeftMouse()) {
            penX = event.x();
            penY = event.y();
            return true;
        }
        if (pen != null) return true;
        if (!event.isLeftMouse() && !event.isMiddleMouse()) return super.mouseDragged(event, dx, dy);
        dragLength += Math.abs(dx) + Math.abs(dy);
        if (dragLength < 3) return true;
        if (held != null && event.isLeftMouse()) {
            carrying = true;
            double[] to = world(event.x(), event.y());
            carriedX = to[0];
            carriedZ = to[1];
            return true;
        }
        if (dragLength >= 100 && findBox != null && event.x() >= listX() && event.y() >= 34) return true;
        arrive();
        zoom = view;
        // the ground follows the hand, also where it lies tilted
        MapView v = eye();
        float h = v.rise(0);
        double[] from = v.world(event.x() - dx, event.y() - dy, h), to = v.world(event.x(), event.y(), h);
        centerX -= to[0] - from[0];
        centerZ -= to[1] - from[1];
        eye = look();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (scrollY == 0 || Dive.running() || pen != null) return false;
        if (findBox != null) {
            int count = places().size(), rows = listRows(count);
            if (mx >= listX() && mx < listX() + LIST_WIDTH && my >= 34 && my < 52 + rows * ROW) {
                listScroll = Math.clamp(listScroll - (int) Math.signum(scrollY) * 2, 0, count - rows);
                return true;
            }
        }
        opening = false;
        flying = false;
        menuPin = null;
        menuSpot = null;
        if (scrollY > 0 && zoom <= MIN_ZOOM) {
            // as close as paper gets: on into the world, if that is where you are looking
            if (view <= MIN_ZOOM * 1.15f && Dive.possible() && onScreen(screenX(playerX(), playerZ()), screenY(playerX(), playerZ()), width * 0.25)) goDown();
            return true;
        }
        cancelPin();
        zoom = Math.clamp(zoom * (float) Math.pow(0.82, scrollY), MIN_ZOOM, MAX_ZOOM);
        anchorX = mx;
        anchorY = my;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (nameBox != null) {
            if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
                confirmPin();
                return true;
            }
            if (event.key() == InputConstants.KEY_ESCAPE) {
                cancelPin();
                return true;
            }
            return super.keyPressed(event);
        }
        if (findBox != null) {
            if (event.key() == InputConstants.KEY_ESCAPE) {
                closeList();
                return true;
            }
            if (findBox.isFocused()) {
                if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
                    List<Places.Place> places = places();
                    if (!places.isEmpty()) flyTo(places.get(0).x(), places.get(0).z());
                    return true;
                }
                return super.keyPressed(event);
            }
        }
        if ((menuPin != null || menuSpot != null) && event.key() == InputConstants.KEY_ESCAPE) {
            menuPin = null;
            menuSpot = null;
            return true;
        }
        if (drawing && event.key() == InputConstants.KEY_ESCAPE) {
            takePen(false);
            return true;
        }
        if (nameBox == null && event.key() == InputConstants.KEY_D && !Dive.running() && ClientMap.rules().drawing()) {
            takePen(!drawing);
            return true;
        }
        if (drawing && event.key() == InputConstants.KEY_Z && event.hasControlDown()) {
            for (int i = ClientMap.INK.size() - 1; i >= 0; i--) {
                if (ClientMap.INK.get(i).id() == 0) continue;
                ClientMap.erase(ClientMap.INK.get(i));
                break;
            }
            return true;
        }
        if (MapKey.KEY.matches(event)) {
            if (Dive.running()) turnBack();
            else onClose();
            return true;
        }
        if (Dive.running()) return super.keyPressed(event);
        if (event.key() == InputConstants.KEY_SPACE) {
            flyTo(playerX(), playerZ());
            return true;
        }
        if (event.key() == InputConstants.KEY_F) {
            if (ClientMap.mappable) findNext = true;
            return true;
        }
        if (event.key() == InputConstants.KEY_P) {
            MapExport.start();
            return true;
        }
        return super.keyPressed(event);
    }

    //? if <1.21.9 {
    /*private long lastClick;
    private int lastClickButton = -1;

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        long now = net.minecraft.Util.getMillis();
        boolean twice = button == lastClickButton && now - lastClick < 250;
        lastClick = now;
        lastClickButton = button;
        return mouseClicked(new MouseButtonEvent(x, y, new ol1v3.landsyn.client.legacy.MouseButtonInfo(button, 0)), twice);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        return mouseReleased(new MouseButtonEvent(x, y, new ol1v3.landsyn.client.legacy.MouseButtonInfo(button, 0)));
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return mouseDragged(new MouseButtonEvent(x, y, new ol1v3.landsyn.client.legacy.MouseButtonInfo(button, 0)), dx, dy);
    }

    @Override
    public boolean keyPressed(int key, int scancode, int modifiers) {
        return keyPressed(new KeyEvent(key, scancode, modifiers));
    }
    *///?}

    /** For the playtest: looks at a spot at a zoom. */
    public void lookAt(double x, double z, float zoom) {
        arrive();
        this.centerX = x;
        this.centerZ = z;
        this.zoom = view = Math.clamp(zoom, MIN_ZOOM, MAX_ZOOM);
    }

    /** For the playtest: draws with the pen along points of the screen, so many pixels a second. */
    public void debugDraw(double[] path, float speed) {
        eye();
        InkPen hand = new InkPen(path[0], path[1], view, this::world);
        float step = 1 / 60f;
        for (int i = 2; i + 1 < path.length; i += 2) {
            double dx = path[i] - path[i - 2], dy = path[i + 1] - path[i - 1], way = Math.hypot(dx, dy);
            int n = Math.max(1, (int) Math.round(way / speed / step));
            for (int k = 1; k <= n; k++) hand.advance(path[i - 2] + dx * k / n, path[i - 1] + dy * k / n, step, this::world);
        }
        for (int k = 0; k < 12; k++) hand.advance(path[path.length - 2], path[path.length - 1], step, this::world);
        ClientMap.draw(hand.finish(this::world));
    }

    /** For the playtest: the list of places with words typed in, or the menu of the first pin. */
    public int debugOpen(@Nullable String words) {
        if (words == null) {
            Pin pin = ClientMap.pins.get(0);
            openMenu(pin, screenX(pin.x(), pin.z()), screenY(pin.x(), pin.z()));
            return 1;
        }
        if (findBox == null) toggleList();
        findBox.setValue(words);
        return places().size();
    }

    public List<String> debugState() {
        return List.of("chunks=" + ClientMap.chunks().size(), "pending=" + RegionCache.pending(),
            "monsters=" + Monsters.near(centerX, centerZ), "fps=" + Minecraft.getInstance().getFps());
    }
}
