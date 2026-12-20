package ol1v3.wayfarermap.api.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import ol1v3.wayfarermap.api.MapRegion;

/** Draws something of your own on the open map, every frame, above the land and below the pins. */
@FunctionalInterface
public interface MapOverlay {
    void draw(Canvas map);

    /** The map as it lies on the screen right now, also where it is tilted. */
    interface Canvas {
        GuiGraphicsExtractor graphics();

        /** The dimension on the map. */
        String dimension();

        /** Where a spot of the world, in blocks, is on the screen. */
        float x(double worldX, double worldZ);

        float y(double worldX, double worldZ);

        /** Blocks to a pixel of the screen, in the middle of the map. */
        float blocksPerPixel();

        /** An ARGB colour with the map's own fading when it opens and closes. */
        int fade(int argb);

        /** A region in the map's own style. */
        void region(MapRegion region);

        /** A line in ink through points x, z, x, z... in blocks, so many pixels wide. */
        void line(int rgb, float width, float... points);
    }
}
