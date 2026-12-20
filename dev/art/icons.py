"""Draws the map's icons: white silhouettes on transparent, 64 px, drawn at 4x and scaled down for clean edges.

python dev/art/icons.py  (writes src/main/resources/assets/wayfarer_map/textures/gui/icons/*.png)
"""
import math
import os
from PIL import Image, ImageDraw

S = 256
OUT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets", "wayfarer_map", "textures", "gui", "icons")
W = (255, 255, 255, 255)
CLEAR = (0, 0, 0, 0)


def canvas():
    img = Image.new("RGBA", (S, S), CLEAR)
    return img, ImageDraw.Draw(img)


def save(img, name):
    img.resize((64, 64), Image.LANCZOS).save(os.path.join(OUT, name + ".png"))


def star_points(cx, cy, r_out, r_in, n=5, rot=-90):
    pts = []
    for i in range(n * 2):
        r = r_out if i % 2 == 0 else r_in
        a = math.radians(rot + i * 180 / n)
        pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return pts


def dot():
    img, d = canvas()
    d.ellipse((58, 58, 198, 198), fill=W)
    d.ellipse((98, 98, 158, 158), fill=CLEAR)
    d.ellipse((112, 112, 144, 144), fill=W)
    save(img, "pin_dot")


def fire():
    img, d = canvas()
    # flame: a teardrop with a flicker on top
    pts = []
    for i in range(0, 361, 4):
        a = math.radians(i)
        r = 70
        x = 128 + r * math.sin(a) * (0.85 + 0.15 * math.cos(a))
        y = 150 - r * math.cos(a) * (1.0 if math.cos(a) < 0 else 1.55)
        pts.append((x, y))
    d.polygon(pts, fill=W)
    inner = []
    for i in range(0, 361, 4):
        a = math.radians(i)
        r = 30
        x = 128 + r * math.sin(a)
        y = 175 - r * math.cos(a) * (1.0 if math.cos(a) < 0 else 1.6)
        inner.append((x, y))
    d.polygon(inner, fill=CLEAR)
    d.rectangle((70, 222, 186, 236), fill=W)
    save(img, "pin_fire")


def house():
    img, d = canvas()
    d.polygon([(128, 36), (226, 124), (200, 124), (200, 218), (56, 218), (56, 124), (30, 124)], fill=W)
    d.rectangle((108, 150, 148, 218), fill=CLEAR)
    d.rectangle((168, 52, 190, 100), fill=W)
    save(img, "pin_house")


def cave():
    img, d = canvas()
    d.polygon([(20, 216), (92, 70), (128, 112), (160, 54), (236, 216)], fill=W)
    d.pieslice((88, 130, 168, 250), 180, 360, fill=CLEAR)
    d.rectangle((88, 190, 168, 216), fill=CLEAR)
    save(img, "pin_cave")


def cross():
    img, d = canvas()
    w = 26
    for (x0, y0, x1, y1) in ((56, 56, 200, 200), (200, 56, 56, 200)):
        d.line((x0, y0, x1, y1), fill=W, width=w * 2)
    for (x, y) in ((56, 56), (200, 200), (200, 56), (56, 200)):
        d.ellipse((x - w, y - w, x + w, y + w), fill=W)
    save(img, "pin_cross")


def star():
    img, d = canvas()
    d.polygon(star_points(128, 136, 104, 42), fill=W)
    save(img, "pin_star")


def arrow(name, hollow=False):
    img, d = canvas()
    pts = [(128, 22), (210, 226), (128, 180), (46, 226)]
    d.polygon(pts, fill=W)
    if hollow:
        d.polygon([(128, 78), (172, 192), (128, 164), (84, 192)], fill=CLEAR)
    save(img, name)


def bed():
    img, d = canvas()
    d.rounded_rectangle((26, 70, 70, 214), radius=14, fill=W)       # headboard
    d.rounded_rectangle((60, 128, 232, 176), radius=12, fill=W)     # mattress
    d.ellipse((78, 96, 128, 132), fill=W)                            # pillow
    d.rectangle((214, 150, 232, 214), fill=W)                        # foot
    d.rectangle((60, 176, 76, 214), fill=W)
    save(img, "bed")


def boss():
    img, d = canvas()
    # horned skull
    d.ellipse((66, 70, 190, 186), fill=W)
    d.rounded_rectangle((92, 160, 164, 220), radius=12, fill=W)
    d.polygon([(76, 104), (20, 40), (30, 96), (60, 128)], fill=W)
    d.polygon([(180, 104), (236, 40), (226, 96), (196, 128)], fill=W)
    d.ellipse((88, 112, 122, 146), fill=CLEAR)
    d.ellipse((134, 112, 168, 146), fill=CLEAR)
    d.polygon([(128, 150), (118, 170), (138, 170)], fill=CLEAR)
    for x in (106, 124, 142):
        d.rectangle((x, 196, x + 8, 220), fill=CLEAR)
    save(img, "boss")


def ruin():
    img, d = canvas()
    d.rectangle((36, 206, 220, 226), fill=W)
    d.polygon([(52, 206), (52, 92), (66, 80), (84, 96), (84, 206)], fill=W)
    d.rectangle((112, 60, 144, 206), fill=W)
    d.rectangle((104, 46, 152, 62), fill=W)
    d.polygon([(172, 206), (172, 132), (188, 120), (204, 140), (204, 206)], fill=W)
    save(img, "ruin")


def portal():
    img, d = canvas()
    d.rounded_rectangle((56, 34, 200, 226), radius=72, fill=W)
    d.rounded_rectangle((88, 70, 168, 226), radius=40, fill=CLEAR)
    d.ellipse((112, 120, 144, 152), fill=W)
    save(img, "portal")


def grave():
    img, d = canvas()
    d.rounded_rectangle((70, 40, 186, 210), radius=58, fill=W)
    d.rectangle((70, 110, 186, 210), fill=W)
    d.rectangle((44, 204, 212, 224), fill=W)
    d.rectangle((118, 78, 138, 164), fill=CLEAR)
    d.rectangle((94, 102, 162, 120), fill=CLEAR)
    save(img, "grave")


def boat():
    img, d = canvas()
    d.polygon([(18, 152), (238, 152), (204, 212), (62, 212)], fill=W)
    d.rectangle((118, 28, 132, 152), fill=W)
    d.polygon([(140, 36), (222, 138), (140, 138)], fill=W)
    d.polygon([(110, 56), (110, 138), (44, 138)], fill=W)
    save(img, "boat")


def mount():
    img, d = canvas()
    # a horseshoe
    d.ellipse((42, 30, 214, 214), fill=W)
    d.rectangle((42, 122, 92, 222), fill=W)
    d.rectangle((164, 122, 214, 222), fill=W)
    d.ellipse((88, 74, 168, 170), fill=CLEAR)
    d.rectangle((92, 122, 164, 230), fill=CLEAR)
    for x, y in ((62, 100), (62, 150), (84, 58), (172, 58), (194, 100), (194, 150)):
        d.ellipse((x - 8, y - 8, x + 8, y + 8), fill=CLEAR)
    save(img, "mount")


def quill():
    img, d = canvas()
    d.polygon([(214, 26), (226, 70), (196, 130), (140, 170), (92, 188), (84, 168), (100, 110), (150, 54)], fill=W)
    d.line((54, 220, 190, 70), fill=CLEAR, width=10)
    d.line((36, 232, 104, 162), fill=W, width=14)
    d.line((60, 232, 190, 232), fill=W, width=10)
    save(img, "pin_note")


def pen():
    """A dip pen, nib down to the left, with the line it has just drawn."""
    img, d = canvas()
    d.polygon([(226, 18), (238, 30), (150, 142), (126, 130), (114, 106)], fill=W)
    d.polygon([(106, 116), (116, 140), (140, 150), (104, 186), (44, 212), (70, 152)], fill=W)
    d.line((48, 208, 98, 158), fill=CLEAR, width=8)
    d.ellipse((88, 148, 108, 168), fill=CLEAR)
    for i in range(300):
        t = i / 299
        x, y = 52 + 176 * t, 226 - 14 * math.sin(t * 6.6) * (1 - t * 0.5)
        r = 8 * math.sin(math.pi * min(1, t * 0.85 + 0.15)) ** 0.6 + 1
        d.ellipse((x - r, y - r, x + r, y + r), fill=W)
    save(img, "pen")


def strike():
    """Two quick strokes of a pen, thinning out where it lifted."""
    img, d = canvas()
    for (x0, y0, x1, y1, bend) in ((28, 44, 226, 214, 14), (222, 36, 36, 222, -12)):
        for i in range(400):
            t = i / 399
            x = x0 + (x1 - x0) * t + bend * math.sin(t * 3.1)
            y = y0 + (y1 - y0) * t + bend * math.sin(t * 3.1)
            r = 13 * (1 - t) ** 0.35 * min(1, 0.4 + t * 6) + 2
            d.ellipse((x - r, y - r, x + r, y + r), fill=W)
    save(img, "strike")


def place_list():
    img, d = canvas()
    for y in (64, 128, 192):
        d.ellipse((34, y - 17, 68, y + 17), fill=W)
        d.rounded_rectangle((90, y - 12, 224, y + 12), radius=10, fill=W)
    save(img, "list")


# the pins on the game's locator bar, 9 by 9 like its own dots: # white, . dark edge
BAR = {
    "dot": ("", "  .....", " .#####.", " .#...#.", " .#.#.#.", " .#...#.", " .#####.", "  .....", ""),
    "fire": ("    .", "   .#.", "  .##.", " .####.", " .#####.", " .##.##.", " .#...#.", "  .###.", "   ..."),
    "house": ("    .", "   .#.", "  .###.", " .#####.", ".#######.", " .#####.", " .##.##.", " .##.##.", "  .. .."),
    "cave": ("", "  .....", " .#####.", ".#######.", ".##...##.", ".#.....#.", ".#.....#.", ".#.....#.", " .     ."),
    "cross": (" .     .", ".#.   .#.", ".##. .##.", " .##.##.", "  .###.", " .##.##.", ".##. .##.", ".#.   .#.", " .     ."),
    "star": ("    .", "   .#.", "...###...", ".#######.", " .#####.", " .#####.", ".##...##.", ".#.   .#.", " .     ."),
    "note": ("      ..", "     .##.", "    .###.", "   .###.", "  .###.", " .###.", " .##.", ".#..", " ."),
}


def bar_pins():
    assets = os.path.join(OUT, "..", "..", "..")
    for folder in ("textures/gui/sprites/hud/locator_bar_dot", "waypoint_style"):
        os.makedirs(os.path.join(assets, folder), exist_ok=True)
    for name, rows in BAR.items():
        img = Image.new("RGBA", (9, 9), CLEAR)
        for y, row in enumerate(rows):
            for x, c in enumerate(row):
                if c != " ":
                    img.putpixel((x, y), W if c == "#" else (30, 20, 14, 255))
        img.save(os.path.join(assets, "textures/gui/sprites/hud/locator_bar_dot", "pin_" + name + ".png"))
        with open(os.path.join(assets, "waypoint_style", "pin_" + name + ".json"), "w", newline="\n") as f:
            f.write('{\n  "sprites": ["wayfarer_map:pin_' + name + '"]\n}\n')


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    dot(); fire(); house(); cave(); cross(); star()
    arrow("player"); arrow("other_player", hollow=True)
    bed(); boss(); ruin(); portal()
    grave(); boat(); mount(); quill(); pen(); strike()
    place_list(); bar_pins()
    print("icons written to", os.path.normpath(OUT))
