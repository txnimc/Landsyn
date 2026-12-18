package ol1v3.wayfarermap.data;

/** The pin shapes a player can choose from, in the order the map screen shows them. */
public enum PinType {
    DOT("dot"),
    FIRE("fire"),
    HOUSE("house"),
    CAVE("cave"),
    CROSS("cross"),
    STAR("star"),
    /** Words written straight onto the map, without an icon. */
    NOTE("note");

    public final String id;

    PinType(String id) {
        this.id = id;
    }

    public static PinType of(int index) {
        PinType[] all = values();
        return index >= 0 && index < all.length ? all[index] : DOT;
    }
}
