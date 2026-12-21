"""Draws the map's handwriting: original single-stroke letters, written by this script with a slanted, slightly unsteady pen.

python dev/art/handwriting.py [preview.png]

Writes textures/gui/handwriting.png (white, 16 letters a row in 36 by 48 cells) and landsyn/handwriting.json (the
characters in order and their widths in pixels). Letters are strokes on a grid: baseline y 11, small letters from y 6,
tall ones from y 2, tails to y 14.5. Points are joined by a smooth curve; a doubled point is a corner.
"""
import json
import math
import os
import random
import sys
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "..", "src", "main", "resources", "assets", "landsyn")
CW, CH, K = 36, 48, 8  # cell, and how much larger it is drawn
UNIT = 3.0

GLYPHS = {
    "a": "5.2,6.6 3,6 1,8 1.2,10.6 3,11 5.2,9 5.4,6.2 5.4,10 6.6,11",
    "b": "1.4,2 1.2,7 1.2,10.6 | 1.2,8 3,6.2 5,7.4 5,10 3,11.2 1.2,10.4",
    "c": "5,7 3.6,6 1.6,7 1,9.2 2.4,11 5.2,10.2",
    "d": "5.2,7.4 3.2,6.2 1,8 1.2,10.6 3.2,11 5.2,9 | 5.6,1.8 5.3,7 5.4,10.4 6.6,11",
    "e": "1.2,8.8 4.8,8.2 4.6,6.4 2.8,6 1,8.4 2,10.9 5.2,10",
    "f": "5,2.6 3.6,1.8 2.6,4 2.4,11 2,13.6 | 0.8,6.6 4.4,6.3",
    "g": "5,6.8 3,6 1,7.8 1.6,10 3.4,10.2 5.2,8 5.3,6.2 5.3,12.6 3.4,14.5 1.2,13.4",
    "h": "1.4,2 1.2,11 | 1.2,8.6 3,6.2 4.8,7 4.9,10.4 6,11",
    "i": "1.4,6.2 1.3,10.2 2.6,11 | 1.5,3.6 1.6,3.9",
    "j": "2.8,6.2 2.8,12.6 1.6,14.4 0.2,13.6 | 2.9,3.6 3,3.9",
    "k": "1.4,2 1.2,11 | 4.8,6 1.4,8.8 1.4,8.8 3,9.2 5.2,11",
    "l": "1.6,2 1.3,8 1.5,10.6 2.8,11",
    "m": "1.1,6.2 1.1,11 | 1.1,8.2 2.6,6.2 3.9,7 3.9,11 | 3.9,8.2 5.6,6.2 6.9,7 7,10.4 8,11",
    "n": "1.1,6.2 1.1,11 | 1.1,8.4 3,6.2 4.7,7 4.8,10.4 6,11",
    "o": "3.2,6 1.2,7.4 1.2,10 3,11.1 5,9.8 5.1,7.2 3.2,6 4.6,6.4",
    "p": "1.3,6.2 1.2,10 1,14.5 | 1.2,8 3,6.1 5,7.4 4.9,9.8 3,11 1.2,10",
    "q": "5,6.8 3,6 1,8 1.4,10.4 3.2,10.8 5,8.6 | 5.2,6.2 5.1,14.4 6.4,13.4",
    "r": "1.2,6.2 1.2,11 | 1.2,8.6 2.6,6.4 4.6,6.4",
    "s": "4.6,6.8 3,6 1.4,7 2.6,8.4 4.4,9.4 3.6,10.9 1,10.6",
    "t": "2.4,3 2.2,9.8 3.2,11 4.8,10.4 | 0.8,6 4.4,5.8",
    "u": "1.1,6.2 1.1,9.8 2.6,11 4.6,9 | 4.8,6.2 4.8,10.2 6,11",
    "v": "0.9,6.2 2.8,11 2.8,11 5,6",
    "w": "0.9,6.2 2.2,11 2.2,11 3.8,7 3.8,7 5.4,11 5.4,11 7.2,6",
    "x": "1,6.2 5,11 | 5,6.2 0.8,11",
    "y": "1.1,6.2 1.4,9.4 3,10 4.8,8 | 5,6.2 4.8,12.4 3,14.4 1,13.4",
    "z": "1,6.4 4.8,6.2 4.8,6.2 1,11 1,11 5.2,10.8",
    "A": "0.6,11 3.8,2 3.8,2 6.4,11 | 1.8,8 5.6,7.7",
    "B": "1.4,2.2 1.2,11 | 1.2,2.4 4.4,2 5.2,4.4 1.6,6.2 1.6,6.2 5.4,7 5.6,10 1.2,11",
    "C": "6,3.4 4,2 1.6,4 1,8 2.8,11 6,10",
    "D": "1.6,2.2 1.3,11 | 0.8,2.4 4.4,2.4 6.4,6 4.8,10 1.2,11",
    "E": "5.4,2.2 1.6,2.4 1.6,2.4 1.2,10.9 1.2,10.9 5.4,10.6 | 1.5,6.4 4.6,6.2",
    "F": "5.6,2.1 1.6,2.4 1.6,2.4 1.2,11 | 1.5,6.6 4.6,6.3",
    "G": "6,3.2 4,2 1.6,4 1,8 2.8,11 5.6,10 5.8,7.2 5.8,7.2 3.8,7.2",
    "H": "1.4,2 1.2,11 | 5.8,2 5.6,11 | 1.3,6.6 5.7,6.3",
    "I": "1.6,2 1.4,11",
    "J": "4.4,2 4.4,9 3,11.2 0.8,10",
    "K": "1.4,2 1.2,11 | 5.6,2 1.4,7 1.4,7 5.8,11",
    "L": "1.6,2 1.3,10.8 1.3,10.8 5.2,10.6",
    "M": "0.9,11 1.6,2.2 1.6,2.2 4,8 4,8 6.6,2 6.6,2 7.2,11",
    "N": "1.1,11 1.4,2.2 1.4,2.2 5.6,10.8 5.6,10.8 5.9,2",
    "O": "3.8,2 1.2,4 1,8.6 3.4,11.1 6.2,8.8 6.2,4 3.8,2 5,2.2",
    "P": "1.5,2.2 1.2,11 | 1.2,2.6 4.8,2.2 5.4,5 1.4,7",
    "Q": "3.8,2 1.2,4 1,8.6 3.4,11 6.2,8.8 6.2,4 3.8,2 | 4.2,8.6 6.8,12",
    "R": "1.5,2.2 1.2,11 | 1.2,2.6 4.8,2.2 5.2,4.8 1.5,6.6 1.5,6.6 5.8,11",
    "S": "5.4,3 3.4,1.9 1.4,3.6 3,6 5.2,7.8 4.4,10.6 1,10.4",
    "T": "0.6,2.4 6.4,2.1 | 3.5,2.3 3.3,11",
    "U": "1.3,2 1.2,8.6 3.4,11 5.6,8.8 5.9,2",
    "V": "0.9,2 3.4,11 3.4,11 6.2,2",
    "W": "0.8,2 2.4,11 2.4,11 4.4,4.6 4.4,4.6 6.2,11 6.2,11 8.4,2",
    "X": "1,2 5.8,11 | 5.8,2 0.8,11",
    "Y": "0.9,2 3.4,6.4 | 6,2 3.4,6.4 3,11",
    "Z": "1,2.4 5.8,2.1 5.8,2.1 0.9,10.9 0.9,10.9 6,10.6",
    "0": "3.2,2.2 1.2,5 1.2,8.6 3,11 5,8.6 5,4.6 3.2,2.2", "1": "1,4.2 2.8,2.2 2.8,2.2 2.6,11",
    "2": "1.2,4 3,2.2 4.8,3.8 3.6,7 1,10.8 1,10.8 5.2,10.6", "3": "1.2,3 3.4,2.2 4.6,4 2.6,6.2 2.6,6.2 4.9,7.6 4.2,10.6 1,10.6",
    "4": "3.8,2.2 1,8 1,8 5.6,7.8 | 4.2,5 4,11", "5": "4.8,2.2 1.8,2.4 1.8,2.4 1.4,6 3.6,5.8 5,8 3.8,10.8 1,10.6",
    "6": "4.4,2.2 1.8,5 1.2,9 3,11 4.9,9.2 3.6,6.8 1.4,8.2", "7": "1,2.4 5,2.2 5,2.2 2.4,11",
    "8": "4.4,3 2.8,2.1 1.5,3.6 4.6,8 4.2,10.6 2.4,11 1.2,9.2 4.6,4.2 4.2,2.8", "9": "4.6,4 3,2.2 1.2,4 2,6.4 4,6 4.8,3.6 4.6,8 3.6,11",
    ".": "1.2,10.7 1.4,10.9", ",": "1.6,10.4 1.5,11.4 0.8,12.6", "!": "1.6,2 1.4,8 | 1.3,10.7 1.5,10.9",
    "?": "1,3.6 2.8,2 4.4,3.6 3.8,5.8 2.6,7 2.6,8.4 | 2.5,10.7 2.7,10.9", "'": "1.4,2 1.1,4", '"': "1.2,2 1,4 | 2.8,2 2.6,4",
    "-": "0.8,7.4 3.6,7.2", ":": "1.2,7 1.4,7.2 | 1.2,10.6 1.4,10.8", ";": "1.4,7 1.6,7.2 | 1.6,10.4 1.5,11.4 0.8,12.6",
    "(": "2.6,1.4 1,5 1.2,9.6 2.6,12.4", ")": "0.8,1.4 2.4,5 2.2,9.6 0.8,12.4", "/": "4,1.8 0.6,12",
    "+": "3,5 2.9,10 | 0.8,7.6 5.2,7.4", "=": "0.8,6.4 4.6,6.2 | 0.8,8.8 4.6,8.6", "&": "5.8,11 1.8,4.4 3,2.2 4.2,3.6 1,8.4 2.4,11 5.6,7.4",
    "*": "2.4,3 2.4,7 | 0.8,4 4,6 | 4,4 0.8,6", "#": "2.4,3 1.6,11 | 4.8,3 4,11 | 0.8,5.8 5.8,5.6 | 0.6,8.6 5.6,8.4", "%": "5.4,2.4 1,11 | 1.6,3 1.5,4.4 2.2,3.8 1.6,3 | 4.4,9 4.4,10.6 5.2,10 4.4,9",
}


# Letters of other languages: the base letter and an accent over (or under) it; a few are drawn whole.
GLYPHS.update({
    "ı": "1.4,6.2 1.3,10.2 2.6,11",
    "ø": GLYPHS["o"] + " | 5.6,5.4 0.6,11.8", "Ø": GLYPHS["O"] + " | 6.8,1.2 0.4,11.8",
    "ł": GLYPHS["l"] + " | 0.2,7.2 2.8,5.2", "Ł": GLYPHS["L"] + " | 0.2,7.4 3,5",
    "đ": GLYPHS["d"] + " | 4.2,3.2 6.8,3", "Đ": GLYPHS["D"] + " | 0,6.6 3,6.4",
    "þ": "1.4,2 1.2,14.5 | 1.2,7.8 3,6.2 5,7.4 5,10 3,11.2 1.2,10.4",
    "Þ": "1.5,2 1.2,11 | 1.3,4.2 4.6,4.2 5.4,6.6 1.4,8.6",
    "ð": "4.6,7 3,6 1.2,7.6 1.2,10 3,11.1 5,9.8 5,6.6 3.4,2.6 | 2.6,4.4 5.4,3",
    "Ð": GLYPHS["D"] + " | 0,6.6 3,6.4",
    "ß": "1.3,11 1.4,4 3,2 4.8,3 4.4,5.4 2.8,6.4 5.2,8 5,10.4 3,11",
    "æ": "5.2,6.6 3,6 1,8 1.2,10.6 3,11 5.2,9 5.4,6.2 5.4,10 | 5.4,8.8 9,8.2 8.8,6.4 7,6 5.4,8 6.4,10.9 9.4,10",
    "Æ": "0.6,11 4.4,2.2 4.4,2.2 9.4,2.2 | 2,8 5.4,7.8 | 4.4,2.2 4.6,10.9 4.6,10.9 9.4,10.6 | 4.6,6.4 8.4,6.2",
    "œ": "3.2,6 1.2,7.4 1.2,10 3,11.1 5,9.8 5.1,7.2 3.2,6 | 5.1,8.8 8.8,8.2 8.6,6.4 6.8,6 5.1,8.4 6.2,10.9 9.2,10",
    "Œ": "6,2.2 3.6,2 1.2,4 1,8.6 3.4,11.1 6,10.8 | 6,2.2 6,10.8 | 6,2.2 9.6,2.2 | 6,10.8 9.8,10.6 | 6.1,6.4 9,6.2",
})


def _accent(kind, cx, top):
    f = lambda pts: " ".join(f"{x:.2f},{y:.2f}" for x, y in pts)
    if kind == "acute": return f([(cx - 0.4, top + 0.4), (cx + 0.9, top - 1.2)])
    if kind == "grave": return f([(cx - 0.9, top - 1.2), (cx + 0.4, top + 0.4)])
    if kind == "circ": return f([(cx - 1.2, top + 0.3), (cx, top - 1.1), (cx, top - 1.1), (cx + 1.2, top + 0.3)])
    if kind == "caron": return f([(cx - 1.2, top - 1.1), (cx, top + 0.3), (cx, top + 0.3), (cx + 1.2, top - 1.1)])
    if kind == "uml": return f([(cx - 0.9, top - 0.4), (cx - 0.8, top - 0.2)]) + " | " + f([(cx + 0.9, top - 0.4), (cx + 1.0, top - 0.2)])
    if kind == "dot": return f([(cx, top - 0.4), (cx + 0.1, top - 0.2)])
    if kind == "tilde": return f([(cx - 1.3, top - 0.1), (cx - 0.5, top - 0.9), (cx + 0.4, top - 0.1), (cx + 1.3, top - 0.9)])
    if kind == "macron": return f([(cx - 1.2, top - 0.4), (cx + 1.2, top - 0.5)])
    if kind == "breve": return f([(cx - 1.1, top - 1.1), (cx, top + 0.1), (cx + 1.1, top - 1.1)])
    if kind == "ring": return f([(cx, top - 1.4), (cx - 0.6, top - 0.6), (cx, top + 0.1), (cx + 0.6, top - 0.6), (cx, top - 1.4), (cx - 0.2, top - 1.3)])
    if kind == "dacute": return f([(cx - 1.0, top + 0.4), (cx - 0.1, top - 1.2)]) + " | " + f([(cx + 0.4, top + 0.4), (cx + 1.3, top - 1.2)])
    if kind == "cedilla": return f([(cx, 11), (cx + 0.7, 12.1), (cx - 0.5, 13.2)])
    if kind == "ogonek": return f([(cx + 1.0, 11), (cx + 0.2, 12.4), (cx + 1.4, 13.2)])
    raise ValueError(kind)


def _width(spec):
    xs = [float(p.split(",")[0]) for st in spec.split("|") for p in st.split()]
    return (min(xs) + max(xs)) / 2


_COMPOSED = {
    "acute": "áéíóúýćńśźŕĺÁÉÍÓÚÝĆŃŚŹŔĹ", "grave": "àèìòùÀÈÌÒÙ", "circ": "âêîôûÂÊÎÔÛ", "uml": "äëïöüÿÄËÏÖÜŸ",
    "tilde": "ãñõÃÑÕ", "ring": "åůÅŮ", "caron": "čďěňřšťžČĎĚŇŘŠŤŽ", "macron": "āēīōūĀĒĪŌŪ", "breve": "ăğĂĞ",
    "dot": "żėŻĖ", "dacute": "őűŐŰ", "cedilla": "çşţÇŞŢ", "ogonek": "ąęįųĄĘĮŲ",
}
import unicodedata as _u
for _kind, _letters in _COMPOSED.items():
    for _c in _letters:
        _base = _u.normalize("NFD", _c)[0]
        _spec = GLYPHS["ı"] if _base == "i" and _kind not in ("cedilla", "ogonek") else GLYPHS[_base]
        _top = 1.2 if _base.isupper() or _base in "bdhklt" else 4.6
        _cx = _width(_spec) + (0.5 if _kind not in ("cedilla", "ogonek") else 0)
        if _base in "dlt" and _kind == "caron":
            _x = max(float(p.split(",")[0]) for st in _spec.split("|") for p in st.split()) + 1.0
            GLYPHS[_c] = _spec + " | " + f"{_x:.2f},2.0 {_x - 0.5:.2f},3.6"
        else:
            GLYPHS[_c] = _spec + " | " + _accent(_kind, _cx, _top)


def curve(points):
    """Catmull-Rom through the points, with corners where a point is doubled."""
    parts, part = [], [points[0]]
    for a, b in zip(points, points[1:]):
        if a == b:
            parts.append(part)
            part = [b]
        else:
            part.append(b)
    parts.append(part)
    out = []
    for p in parts:
        if len(p) < 2:
            continue
        q = [p[0]] + p + [p[-1]]
        for i in range(1, len(q) - 2):
            for s in range(16):
                t = s / 16
                out.append(tuple(0.5 * (2 * q[i][k] + (q[i + 1][k] - q[i - 1][k]) * t
                                        + (2 * q[i - 1][k] - 5 * q[i][k] + 4 * q[i + 1][k] - q[i + 2][k]) * t * t
                                        + (3 * q[i][k] - q[i - 1][k] - 3 * q[i + 1][k] + q[i + 2][k]) * t * t * t) for k in (0, 1)))
        out.append(p[-1])
    return out


def write(char, spec):
    r = random.Random(ord(char) * 31)
    img = Image.new("L", (CW * K, CH * K), 0)
    d = ImageDraw.Draw(img)
    for stroke in spec.split("|"):
        pts = curve([tuple(float(v) for v in p.split(",")) for p in stroke.split()])
        ph = r.uniform(0, 6)
        last = None
        for i, (x, y) in enumerate(pts):
            x += (11 - y) * 0.16 + 0.07 * math.sin(i * 0.2 + ph)  # slant, and a hand that isn't quite steady
            y += 0.07 * math.sin(i * 0.17 + ph * 2)
            t = i / max(1, len(pts) - 1)
            if last:
                # a broad nib: down strokes thicker than up and side strokes
                dx, dy = x - last[0], y - last[1]
                n = math.hypot(dx, dy) or 1
                w = (0.62 + 0.5 * max(0, dy / n)) * (0.75 + 0.35 * math.sin(math.pi * min(0.9, t + 0.1))) * UNIT * K * 0.5
                for s in range(6):
                    cx, cy = (last[0] + dx * s / 6 + 0.4) * UNIT * K, (last[1] + dy * s / 6) * UNIT * K
                    d.ellipse((cx - w, cy - w, cx + w, cy + w), fill=255)
            last = (x, y)
    return img.resize((CW, CH), Image.LANCZOS)


if __name__ == "__main__":
    chars = list(GLYPHS)
    rows = (len(chars) + 15) // 16
    sheet = Image.new("L", (16 * CW, rows * CH), 0)
    widths = []
    for i, c in enumerate(chars):
        g = write(c, GLYPHS[c])
        sheet.paste(g, (i % 16 * CW, i // 16 * CH))
        widths.append(g.getbbox()[2])
    white = Image.new("L", sheet.size, 255)
    out = Image.merge("RGBA", [white, white, white, sheet])
    tex = os.path.join(ASSETS, "textures", "gui", "handwriting.png")
    out.save(tex)
    open(tex + ".mcmeta", "w", newline="\n").write('{"texture": {"blur": true, "clamp": true}}\n')
    data = {"cell": [CW, CH], "size": list(sheet.size), "chars": "".join(chars), "widths": widths}
    open(os.path.join(ASSETS, "landsyn", "handwriting.json"), "w", encoding="utf-8", newline="\n").write(json.dumps(data, ensure_ascii=False) + "\n")
    if len(sys.argv) > 1:
        prev = Image.new("RGBA", (1100, 260), (200, 175, 130, 255))
        for row, line in enumerate(["here be dragons, beware!", "Landsýn: Þingvellir, Ålesund", "Straße, Łódź, Kraków, São Paulo", "Ærø, Œuvre, Ðá, Čeština? Viking"]):
            x = 10
            for c in line:
                if c == " ":
                    x += 13
                    continue
                i = chars.index(c)
                prev.paste((50, 36, 24, 255), (x, 10 + row * 60), sheet.crop((i % 16 * CW, i // 16 * CH, (i % 16 + 1) * CW, (i // 16 + 1) * CH)))
                x += widths[i] + 1
        prev.save(sys.argv[1])
