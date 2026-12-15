package ol1v3.wayfarermap.client.palette;

/** The colours one biome is painted with (RGB, no alpha). */
public record BiomePalette(Style style, int ground, int groundDark, int canopy, int canopyLight, int sand, int rock,
                           int snow, int water, int waterDeep, int flowers) {
    public static BiomePalette of(Style s) {
        return new BiomePalette(s, s.ground, s.groundDark, s.canopy, s.canopyLight, s.sand, s.rock, s.snow, s.water, s.waterDeep, s.flowers);
    }

    public static final BiomePalette DEFAULT = of(Style.MEADOW);
}
