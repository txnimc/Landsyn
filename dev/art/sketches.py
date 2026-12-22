"""Draws the map's ink sketches: structures, sea creatures, the compass rose. Original line art, drawn by this script.

python dev/art/sketches.py [preview.png] [--only name,name]

Writes textures/gui/sketches/<name>.png (dark ink on a soft wash of parchment, so it reads over dark woods) and
<name>_rough.png (shaky pencil, for rumours), 128 px, drawn at 4x on a 100 by 100 grid.
"""
import math
import os
import random
import sys
from PIL import Image, ImageChops, ImageDraw, ImageFilter

S = 512
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "landsyn", "textures", "gui", "sketches")
INK = (52, 36, 24)
PENCIL = (74, 64, 56)
WASH = (224, 205, 168)


def curve(p, closed):
    """Catmull-Rom through the points."""
    if len(p) < 3:
        return list(p)
    q = [p[-2] if closed else p[0]] + list(p) + [p[1] if closed else p[-1]]
    out = []
    for i in range(1, len(q) - 2):
        for s in range(6):
            t = s / 6
            out.append(tuple(0.5 * (2 * q[i][k] + (q[i + 1][k] - q[i - 1][k]) * t
                                    + (2 * q[i - 1][k] - 5 * q[i][k] + 4 * q[i + 1][k] - q[i + 2][k]) * t * t
                                    + (3 * q[i][k] - q[i - 1][k] - 3 * q[i + 1][k] + q[i + 2][k]) * t * t * t) for k in (0, 1)))
    out.append(p[-1])
    return out


class Pen:
    def __init__(self, seed, rough):
        self.r = random.Random(seed)
        self.rough = rough
        self.smooth = False  # living things are drawn in curves, buildings in straight lines
        self.line = Image.new("L", (S, S), 0)
        self.body = Image.new("L", (S, S), 0)

    def path(self, pts, closed=False):
        """The points as pixels, with a hand's wobble along the way."""
        k = S / 100
        amp = 1.5 if self.rough else 0.35
        if closed:
            pts = list(pts) + [pts[0]]
        if self.smooth:
            pts = curve(pts, closed)
        out = []
        for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
            n = max(2, int(math.hypot(x1 - x0, y1 - y0) / 3))
            for i in range(n):
                t = i / n
                out.append((x0 + (x1 - x0) * t, y0 + (y1 - y0) * t))
        out.append(pts[-1])
        ph = [self.r.uniform(0, 6.28) for _ in range(4)]
        res = []
        for i, (x, y) in enumerate(out):
            x += amp * (math.sin(i * 0.55 + ph[0]) + 0.6 * math.sin(i * 1.3 + ph[1])) * 0.6
            y += amp * (math.sin(i * 0.6 + ph[2]) + 0.6 * math.sin(i * 1.1 + ph[3])) * 0.6
            res.append((x * k, y * k))
        return res

    def stroke(self, pts, w=1.6, closed=False, dark=255):
        d = ImageDraw.Draw(self.line)
        for turn in range(2 if self.rough else 1):
            p = self.path(pts, closed)
            n = len(p)
            for i, ((x0, y0), (x1, y1)) in enumerate(zip(p, p[1:])):
                # a nib: thin at the ends, pressed in the middle
                t = i / max(1, n - 1)
                press = 1 if closed else 0.6 + 0.5 * math.sin(math.pi * min(1, max(0, t)))
                width = w * press * S / 100 * (0.7 if self.rough else 1)
                steps = max(1, int(math.hypot(x1 - x0, y1 - y0) / 2))
                for s in range(steps + 1):
                    x, y = x0 + (x1 - x0) * s / steps, y0 + (y1 - y0) * s / steps
                    d.ellipse((x - width / 2, y - width / 2, x + width / 2, y + width / 2), fill=dark)

    def shape(self, pts, w=1.6):
        """A closed outline that hides what is behind it."""
        k = S / 100
        poly = [(x * k, y * k) for x, y in (curve(list(pts) + [pts[0]], True) if self.smooth else pts)]
        ImageDraw.Draw(self.body).polygon(poly, fill=255)
        if not self.rough:
            ImageDraw.Draw(self.line).polygon(poly, fill=0)
        self.stroke(pts, w, True)

    def dark(self, pts):
        if self.rough:
            self.stroke(pts, 1.2, True)
        else:
            k = S / 100
            ImageDraw.Draw(self.line).polygon([(x * k, y * k) for x, y in pts], fill=235)

    def hatch(self, x0, y0, x1, y1, n, lean=4, w=0.8):
        for i in range(n):
            x = x0 + (x1 - x0) * (i + 0.5) / n
            self.stroke([(x, y0), (x - lean, y1)], w, dark=190)

    def arc(self, cx, cy, rx, ry, a0, a1, w=1.6, n=18):
        self.stroke([(cx + rx * math.cos(math.radians(a0 + (a1 - a0) * i / n)), cy + ry * math.sin(math.radians(a0 + (a1 - a0) * i / n))) for i in range(n + 1)], w)

    def image(self):
        line = self.line
        if self.rough:
            noise = Image.effect_noise((S // 3, S // 3), 110).resize((S, S), Image.BILINEAR).point(lambda v: min(255, max(70, v + 60)))
            a = ImageChops.multiply(line, noise).point(lambda v: int(v * 0.72))
            return Image.merge("RGBA", [Image.new("L", (S, S), c) for c in PENCIL] + [a]).resize((128, 128), Image.LANCZOS)
        near = ImageChops.lighter(line, self.body).filter(ImageFilter.MaxFilter(15)).filter(ImageFilter.GaussianBlur(11))
        wash = near.point(lambda v: int(min(255, v * 1.25) * 0.82))
        base = Image.merge("RGBA", [Image.new("L", (S, S), c) for c in WASH] + [wash])
        top = Image.merge("RGBA", [Image.new("L", (S, S), c) for c in INK] + [line.point(lambda v: int(v * 0.94))])
        return Image.alpha_composite(base, top).resize((128, 128), Image.LANCZOS)


def house(p, x, y, w, h):
    p.shape([(x, y), (x + w, y), (x + w, y - h), (x, y - h)])
    p.shape([(x - w * .15, y - h), (x + w * 1.15, y - h), (x + w / 2, y - h - w * .65)])
    p.dark([(x + w * .38, y), (x + w * .62, y), (x + w * .62, y - h * .6), (x + w * .38, y - h * .6)])
    p.hatch(x + w * .55, y - h - w * .45, x + w * 1.0, y - h - 1, 3, -2)


def ground(p, y=80, x0=12, x1=88):
    p.stroke([(x0, y), ((x0 + x1) / 2, y + 1.5), (x1, y)], 1.3)


def village(p):
    house(p, 40, 56, 20, 13)
    house(p, 14, 74, 22, 15)
    house(p, 60, 76, 24, 16)
    p.stroke([(44, 82), (50, 72), (49, 60)], 1)
    ground(p, 84)


def temple(p):
    p.shape([(8, 78), (92, 78), (50, 26)])
    for i, y in enumerate((64, 52, 40)):
        half = (y - 26) / 52 * 42
        p.stroke([(50 - half, y), (50 + half, y)], 1)
    p.dark([(43, 78), (57, 78), (55, 62), (45, 62)])
    p.hatch(62, 48, 84, 74, 5, -4)


def jungle_temple(p):
    for (x, y, w) in ((14, 80, 72), (24, 64, 52), (34, 48, 32)):
        p.shape([(x, y), (x + w, y), (x + w - 3, y - 16), (x + 3, y - 16)])
    p.dark([(44, 80), (56, 80), (56, 66), (44, 66)])
    p.stroke([(18, 30), (26, 48), (22, 66)], 1.2)
    p.stroke([(80, 34), (74, 50), (79, 70)], 1.2)
    for x, y in ((24, 42), (23, 56), (76, 46), (77, 60)):
        p.arc(x, y, 4, 2.5, 0, 360, 1)


def monument(p):
    p.shape([(8, 70), (92, 70), (84, 54), (16, 54)])
    p.shape([(24, 54), (76, 54), (70, 38), (30, 38)])
    p.shape([(40, 38), (60, 38), (56, 22), (44, 22)])
    p.arc(50, 47, 5, 4, 0, 360, 1.3)
    p.dark([(49, 45), (52, 45), (52, 49), (49, 49)])
    for x in (20, 34, 62, 76):
        p.stroke([(x, 70), (x, 60)], 1.2)
    for y in (78, 85):
        p.stroke([(x, y + 2 * math.sin(x / 5)) for x in range(10, 92, 3)], 1.1)


def ruin(p):
    p.shape([(16, 78), (28, 78), (28, 38), (24, 42), (21, 36), (16, 44)])
    p.shape([(70, 78), (83, 78), (83, 56), (78, 52), (74, 58), (70, 54)])
    p.shape([(42, 78), (54, 78), (54, 48), (42, 48)])
    p.shape([(38, 48), (58, 48), (58, 42), (38, 42)])
    p.shape([(58, 78), (68, 78), (66, 71), (60, 71)])
    p.hatch(17, 48, 27, 72, 3, 1)
    p.hatch(43, 52, 53, 74, 3, 1)
    ground(p)


def portal(p):
    p.shape([(28, 80), (72, 80), (72, 70), (66, 70), (66, 50), (72, 46), (68, 30), (58, 24), (28, 24)])
    p.shape([(40, 70), (58, 70), (58, 38), (40, 36)])
    p.stroke([(49, 60), (45, 54), (49, 46), (55, 50), (53, 58), (48, 55)], 1.2)
    p.shape([(78, 80), (90, 80), (87, 72), (80, 73)])
    p.hatch(30, 30, 38, 74, 2, 1)
    ground(p, 82)


def shipwreck(p):
    p.shape([(10, 56), (86, 50), (76, 76), (24, 80)])
    p.stroke([(14, 64), (81, 60)], 1)
    p.stroke([(18, 72), (78, 69)], 1)
    p.stroke([(44, 54), (54, 14)], 2)
    p.stroke([(38, 30), (64, 26)], 1.5)
    p.shape([(42, 33), (62, 30), (58, 40), (54, 37), (50, 46), (44, 43)], 1.1)
    p.dark([(56, 70), (64, 69), (62, 61), (57, 62)])
    p.stroke([(x, 86 + 2 * math.sin(x / 5)) for x in range(6, 94, 3)], 1.1)


def igloo(p):
    p.shape([(14, 78)] + [(50 - 34 * math.cos(math.radians(a)), 78 - 38 * math.sin(math.radians(a))) for a in range(15, 180, 15)] + [(84, 78)])
    p.arc(50, 78, 34, 22, 190, 350, 1)
    p.stroke([(40, 42), (38, 58)], 1)
    p.stroke([(60, 42), (63, 58)], 1)
    p.shape([(38, 80), (40, 66), (50, 60), (60, 66), (62, 80)])
    p.dark([(43, 80), (45, 70), (50, 66), (55, 70), (57, 80)])
    ground(p, 82)


def hut(p):
    for x in (30, 70):
        p.stroke([(x, 60), (x - 1, 84)], 2)
    p.shape([(24, 62), (76, 62), (74, 38), (26, 38)])
    p.shape([(14, 42), (86, 40), (58, 18), (48, 24), (40, 20)])
    p.dark([(44, 62), (56, 62), (56, 46), (44, 46)])
    p.hatch(26, 28, 78, 38, 7, 3)
    p.stroke([(x, 87 + 1.5 * math.sin(x / 4)) for x in range(12, 90, 3)], 1)


def outpost(p):
    p.shape([(36, 82), (64, 82), (61, 40), (39, 40)])
    p.shape([(28, 40), (72, 40), (72, 28), (28, 28)])
    p.shape([(26, 28), (74, 28), (50, 10)])
    for x in (36, 50, 64):
        p.stroke([(x, 28), (x, 40)], 1.2)
    p.dark([(46, 82), (54, 82), (54, 70), (46, 70)])
    p.hatch(40, 46, 60, 66, 4, 0)
    p.shape([(72, 14), (88, 18), (73, 24)], 1.2)
    p.stroke([(72, 12), (72, 30)], 1.3)
    ground(p, 84)


def mansion(p):
    p.shape([(8, 80), (92, 80), (92, 50), (8, 50)])
    p.shape([(4, 50), (96, 50), (84, 32), (16, 32)])
    p.shape([(36, 80), (64, 80), (64, 42), (36, 42)])
    p.shape([(32, 42), (68, 42), (50, 20)])
    p.dark([(45, 80), (55, 80), (55, 66), (45, 66)])
    for x in (15, 26, 70, 81):
        p.dark([(x, 70), (x + 5, 70), (x + 5, 59), (x, 59)])
    p.hatch(18, 35, 34, 48, 4, 3)
    p.hatch(70, 35, 88, 48, 4, -3)
    ground(p, 82, 4, 96)


def mine(p):
    p.shape([(8, 80), (30, 34), (52, 24), (74, 38), (92, 80)])
    p.dark([(36, 80), (36, 54), (64, 54), (64, 80)])
    p.shape([(30, 80), (36, 80), (36, 50), (30, 50)])
    p.shape([(64, 80), (70, 80), (70, 50), (64, 50)])
    p.shape([(27, 52), (73, 52), (73, 46), (27, 46)])
    p.stroke([(42, 92), (47, 80)], 1.3)
    p.stroke([(58, 92), (53, 80)], 1.3)
    p.stroke([(42, 87), (58, 87)], 1.2)
    p.hatch(70, 46, 84, 72, 4, -5)


def stronghold(p):
    p.shape([(18, 80), (82, 80), (82, 36), (74, 36), (74, 42), (64, 42), (64, 36), (54, 36), (54, 42), (46, 42), (46, 36), (36, 36), (36, 42), (26, 42), (26, 36), (18, 36)])
    p.shape([(36, 80), (36, 64), (42, 56), (50, 53), (58, 56), (64, 64), (64, 80)])
    for x in (43, 50, 57):
        p.stroke([(x, 80), (x, 57)], 1.2)
    p.stroke([(37, 68), (63, 68)], 1.1)
    for x, y in ((24, 52), (70, 50), (74, 66), (24, 68)):
        p.stroke([(x - 3, y), (x + 4, y)], 1)
    ground(p, 82)


def city(p):
    p.shape([(20, 80), (30, 80), (30, 30), (20, 30)])
    p.shape([(70, 80), (80, 80), (80, 30), (70, 30)])
    p.shape([(14, 30), (86, 30), (86, 20), (14, 20)])
    p.dark([(38, 80), (38, 44), (62, 44), (62, 80)])
    p.shape([(8, 84), (92, 84), (92, 79), (8, 79)])
    p.hatch(16, 22, 84, 29, 10, 1)


def chambers(p):
    p.shape([(16, 82), (84, 82), (84, 26), (16, 26)])
    p.shape([(26, 82), (74, 82), (74, 38), (26, 38)])
    p.arc(50, 58, 13, 13, 0, 360, 1.6)
    p.arc(50, 58, 5, 5, 0, 360, 1.4)
    for a in range(45, 400, 90):
        c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
        p.stroke([(50 + 13 * c, 58 + 13 * s), (50 + 20 * c, 58 + 20 * s)], 1.3)
    p.hatch(18, 30, 82, 36, 9, 1)


def end_city(p):
    p.shape([(44, 84), (56, 84), (56, 40), (44, 40)])
    p.shape([(36, 40), (64, 40), (70, 26), (30, 26)])
    p.shape([(42, 26), (58, 26), (54, 10), (46, 10)])
    p.shape([(66, 60), (86, 60), (90, 50), (62, 50)])
    p.stroke([(56, 70), (74, 60)], 1.4)
    p.dark([(47, 84), (53, 84), (53, 74), (47, 74)])
    ground(p, 86, 26, 74)


def serpent(p):
    p.smooth = True
    sea = 70
    for cx, r, h in ((28, 12, 26), (54, 11, 20), (76, 8, 13)):
        outer = [(cx - r * math.cos(math.radians(a)), sea - h * math.sin(math.radians(a))) for a in range(0, 181, 15)]
        inner = [(cx + (r - 6) * math.cos(math.radians(a)), sea - (h - 8) * math.sin(math.radians(a))) for a in range(0, 181, 15)]
        p.shape(outer + inner, 1.5)
        for a in range(40, 150, 22):
            c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
            p.stroke([(cx - r * c, sea - h * s), (cx - (r + 2) * c - 2, sea - (h + 5) * s)], 1.1)
    p.shape([(17, 70), (9, 52), (10, 36), (17, 27), (27, 26), (33, 31), (24, 34), (18, 38), (17, 50), (23, 70)], 1.6)
    p.stroke([(20, 27), (16, 19)], 1.2)
    p.dark([(20, 29), (23, 29), (23, 32), (20, 32)])
    p.stroke([(32, 31), (38, 29), (41, 31)], 1)
    p.shape([(88, 70), (90, 58), (86, 48), (94, 52), (99, 47), (96, 59), (93, 70)], 1.3)
    for y, x0, x1 in ((72, 4, 98), (79, 14, 88), (86, 28, 72)):
        p.stroke([(x, y + 1.6 * math.sin(x / 3.6)) for x in range(x0, x1, 2)], 1.1)


def whale(p):
    p.smooth = True
    p.shape([(8, 62), (10, 46), (22, 36), (42, 34), (62, 44), (76, 52), (82, 40), (74, 30), (86, 33), (97, 27), (93, 40), (88, 52), (82, 64), (60, 72), (26, 73)], 1.6)
    p.stroke([(9, 60), (22, 61), (32, 56)], 1.2)
    p.dark([(27, 50), (30, 50), (30, 53), (27, 53)])
    for x in (16, 22, 28, 34):
        p.stroke([(x, 64), (x + 3, 72)], 0.9)
    p.shape([(40, 64), (50, 64), (48, 80), (42, 78)], 1.2)
    p.stroke([(30, 33), (30, 20), (24, 14), (19, 18)], 1.3)
    p.stroke([(30, 20), (36, 13), (41, 18)], 1.3)
    for y, x0, x1 in ((80, 4, 38), (80, 54, 96), (87, 20, 78)):
        p.stroke([(x, y + 1.6 * math.sin(x / 3.6)) for x in range(x0, x1, 2)], 1.1)


def kraken(p):
    p.smooth = True
    p.shape([(34, 66), (30, 44), (36, 28), (50, 20), (64, 28), (70, 44), (66, 66)], 1.6)
    p.arc(42, 50, 4, 4, 0, 360, 1.3)
    p.arc(58, 50, 4, 4, 0, 360, 1.3)
    p.dark([(41, 49), (44, 49), (44, 52), (41, 52)])
    p.dark([(57, 49), (60, 49), (60, 52), (57, 52)])
    for side in (-1, 1):
        p.stroke([(50 + side * 14, 68), (50 + side * 26, 60), (50 + side * 30, 44), (50 + side * 38, 36), (50 + side * 44, 42), (50 + side * 40, 47)], 2.6)
        p.stroke([(50 + side * 12, 70), (50 + side * 32, 70), (50 + side * 42, 62), (50 + side * 46, 66)], 2.4)
        p.stroke([(50 + side * 5, 66), (50 + side * 8, 78), (50 + side * 16, 82)], 2.2)
    for y, x0, x1 in ((76, 4, 34), (76, 66, 96), (87, 18, 80)):
        p.stroke([(x, y + 1.6 * math.sin(x / 3.6)) for x in range(x0, x1, 2)], 1.1)


def nether_portal(p):
    ground(p, 84, 14, 86)
    p.shape([(28, 84), (28, 14), (72, 14), (72, 84)], 2.0)
    p.shape([(38, 75), (38, 24), (62, 24), (62, 75)], 1.5)
    # blocks of the frame
    for y in (26, 38, 50, 62, 74):
        p.stroke([(28, y), (38, y + 0.5)], 0.9)
        p.stroke([(62, y + 0.5), (72, y)], 0.9)
    for x in (39, 50, 61):
        p.stroke([(x, 14), (x, 24)], 0.9)
        p.stroke([(x, 75), (x, 84)], 0.9)
    p.hatch(64, 26, 72, 82, 3, 1)
    # what moves between
    p.smooth = True
    p.stroke([(50, 50), (54, 47), (55, 53), (49, 56), (44, 51), (46, 43), (54, 40), (59, 47)], 1.5)
    p.stroke([(41, 34), (46, 30), (52, 33), (58, 29)], 1.2)
    p.stroke([(41, 66), (47, 63), (52, 68), (59, 64)], 1.2)
    p.smooth = False


def treasure(p):
    p.smooth = True
    p.stroke([(22, 24), (36, 38), (50, 51), (64, 63), (80, 79)], 5.2)
    p.stroke([(79, 22), (65, 36), (51, 50), (37, 64), (21, 80)], 5.2)
    p.smooth = False


def compass(p):
    p.arc(50, 52, 31, 31, 0, 360, 1.2, 60)
    p.arc(50, 52, 27, 27, 0, 360, 0.7, 60)
    for a in range(45, 360, 90):
        point(p, a, 25, 5)
    for a in range(0, 360, 90):
        point(p, a, 38 if a == 270 else 35, 7)
    p.stroke([(45, 11), (45, 2), (55, 11), (55, 2)], 1.5)


def point(p, a, length, half):
    c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
    tip = (50 + length * c, 52 + length * s)
    q = math.radians(45)
    l = (50 + half * math.cos(math.radians(a) - q), 52 + half * math.sin(math.radians(a) - q))
    r = (50 + half * math.cos(math.radians(a) + q), 52 + half * math.sin(math.radians(a) + q))
    p.shape([(50, 52), l, tip, r], 1)
    p.dark([(50, 52), tip, r])


def end_portal(p):
    # the exit portal: a round basin on its rock, the pillar in the middle with its four torches, stars in the pool
    ground(p, 86, 10, 90)
    p.smooth = True
    p.shape([(12, 66), (20, 58), (50, 54), (80, 58), (88, 66), (80, 76), (50, 80), (20, 76)], 1.8)
    p.smooth = True
    p.dark([(22, 66), (30, 61), (50, 59), (70, 61), (78, 66), (70, 71), (50, 73), (30, 71)])
    p.smooth = False
    p.stroke([(12, 66), (12, 72), (20, 81), (50, 85), (80, 81), (88, 72), (88, 66)], 1.6)
    p.hatch(64, 76, 86, 84, 4, 1)
    p.shape([(45, 64), (55, 64), (55, 22), (45, 22)], 1.6)
    p.hatch(51, 24, 55, 62, 2, 0)
    for x, y in ((41, 36), (59, 36)):
        p.stroke([(x, y), (x, y - 7)], 1.3)
        p.stroke([(x - 1.5, y - 9), (x, y - 12), (x + 1.5, y - 9)], 1.0)
    for x, y in ((32, 65), (64, 63), (44, 69)):
        p.stroke([(x - 2, y), (x + 2, y)], 0.8)
        p.stroke([(x, y - 2), (x, y + 2)], 0.8)


def end_gateway(p):
    # a gateway: a block of dark stone hanging in the air, a beam of light up through it
    p.shape([(36, 52), (64, 52), (64, 74), (36, 74)], 1.8)
    p.shape([(36, 52), (46, 44), (74, 44), (64, 52)], 1.6)
    p.shape([(64, 52), (74, 44), (74, 66), (64, 74)], 1.6)
    p.hatch(65, 50, 73, 70, 3, 0)
    p.dark([(45, 58), (55, 58), (55, 68), (45, 68)])
    for x in (47, 50, 53):
        p.stroke([(x, 50), (x + 0.5, 8)], 0.9)
    for a in (-60, -30, 0, 30, 60, 180):
        c, s_ = math.cos(math.radians(a - 90)), math.sin(math.radians(a - 90))
        p.stroke([(50 + 10 * c, 30 + 10 * s_), (50 + 16 * c, 30 + 16 * s_)], 0.8)
    p.stroke([(30, 88), (44, 86)], 1.0)
    p.stroke([(56, 86), (70, 88)], 1.0)


DRAWINGS = dict(village=village, temple=temple, jungle_temple=jungle_temple, monument=monument, ruin=ruin, portal=portal,
                shipwreck=shipwreck, igloo=igloo, hut=hut, outpost=outpost, mansion=mansion, mine=mine, stronghold=stronghold,
                city=city, chambers=chambers, end_city=end_city, serpent=serpent, whale=whale, kraken=kraken, compass=compass,
                nether_portal=nether_portal, treasure=treasure, end_portal=end_portal, end_gateway=end_gateway)
NOT_ROUGH = {"serpent", "whale", "kraken", "compass"}

if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    made = []
    only = None
    if "--only" in sys.argv:
        k = sys.argv.index("--only")
        only = set(sys.argv[k + 1].split(","))
        del sys.argv[k:k + 2]
    for i, (name, draw) in enumerate(DRAWINGS.items()):
        if only and name not in only:
            continue
        for rough in (False, True):
            if rough and name in NOT_ROUGH:
                continue
            pen = Pen(i * 7 + 3, rough)
            draw(pen)
            img = pen.image()
            path = os.path.join(OUT, name + ("_rough" if rough else "") + ".png")
            img.save(path)
            open(path + ".mcmeta", "w", newline="\n").write('{"texture": {"blur": true, "clamp": true}}\n')
            made.append(img)
    if len(sys.argv) > 1:
        cols = 9
        sheet = Image.new("RGBA", (cols * 132, (len(made) + cols - 1) // cols * 132), (176, 150, 112, 255))
        ImageDraw.Draw(sheet).rectangle((0, 0, cols * 66, sheet.height), fill=(44, 60, 44, 255))
        for i, img in enumerate(made):
            sheet.alpha_composite(img, (i % cols * 132, i // cols * 132))
        sheet.save(sys.argv[1])
