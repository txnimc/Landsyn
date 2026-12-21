"""Turns the flat playtest world into a normal-terrain one, for the map's look tests.

The playtest harness always makes a flat world. The map needs coasts, rivers, forests and hills, so this rewrites the
overworld generator in the world's world_gen_settings.dat to the normal one (structures on) and deletes the flat
chunks already saved. A real generator setting, not a datapack dimension: that would make the game stop at its
"experimental settings" warning.

    python dev/playtest/playtest.py server --target 26.4.1-fabric --fresh     # makes the flat world
    python dev/playtest/terrain_world.py 26.4.1-fabric [seed]
"""
import gzip
import io
import shutil
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


# ---- a small NBT reader / writer (named compounds, all tag types) ----

def read_tag(t, f):
    if t == 1: return ("b", struct.unpack(">b", f.read(1))[0])
    if t == 2: return ("s", struct.unpack(">h", f.read(2))[0])
    if t == 3: return ("i", struct.unpack(">i", f.read(4))[0])
    if t == 4: return ("l", struct.unpack(">q", f.read(8))[0])
    if t == 5: return ("f", struct.unpack(">f", f.read(4))[0])
    if t == 6: return ("d", struct.unpack(">d", f.read(8))[0])
    if t == 7:
        n = struct.unpack(">i", f.read(4))[0]
        return ("ba", f.read(n))
    if t == 8:
        n = struct.unpack(">H", f.read(2))[0]
        return ("str", f.read(n).decode("utf-8"))
    if t == 9:
        et = f.read(1)[0]
        n = struct.unpack(">i", f.read(4))[0]
        return ("list", et, [read_tag(et, f) for _ in range(n)])
    if t == 10:
        items = []
        while True:
            ct = f.read(1)[0]
            if ct == 0: break
            n = struct.unpack(">H", f.read(2))[0]
            name = f.read(n).decode("utf-8")
            items.append((name, ct, read_tag(ct, f)))
        return ("c", items)
    if t == 11:
        n = struct.unpack(">i", f.read(4))[0]
        return ("ia", [struct.unpack(">i", f.read(4))[0] for _ in range(n)])
    if t == 12:
        n = struct.unpack(">i", f.read(4))[0]
        return ("la", [struct.unpack(">q", f.read(8))[0] for _ in range(n)])
    raise ValueError(f"tag type {t}")


def write_tag(t, v, f):
    kind = v[0]
    if t == 1: f.write(struct.pack(">b", v[1]))
    elif t == 2: f.write(struct.pack(">h", v[1]))
    elif t == 3: f.write(struct.pack(">i", v[1]))
    elif t == 4: f.write(struct.pack(">q", v[1]))
    elif t == 5: f.write(struct.pack(">f", v[1]))
    elif t == 6: f.write(struct.pack(">d", v[1]))
    elif t == 7: f.write(struct.pack(">i", len(v[1]))); f.write(v[1])
    elif t == 8:
        b = v[1].encode("utf-8"); f.write(struct.pack(">H", len(b))); f.write(b)
    elif t == 9:
        f.write(bytes([v[1]])); f.write(struct.pack(">i", len(v[2])))
        for e in v[2]: write_tag(v[1], e, f)
    elif t == 10:
        for name, ct, cv in v[1]:
            f.write(bytes([ct])); b = name.encode("utf-8"); f.write(struct.pack(">H", len(b))); f.write(b)
            write_tag(ct, cv, f)
        f.write(b"\x00")
    elif t == 11:
        f.write(struct.pack(">i", len(v[1])))
        for x in v[1]: f.write(struct.pack(">i", x))
    elif t == 12:
        f.write(struct.pack(">i", len(v[1])))
        for x in v[1]: f.write(struct.pack(">q", x))


def S(s):
    return (8, ("str", s))


def compound(**kw):
    return (10, ("c", [(k, v[0], v[1]) for k, v in kw.items()]))


def get(c, name):
    for n, t, v in c[1]:
        if n == name: return t, v
    return None


def put(c, name, tv):
    for i, (n, t, v) in enumerate(c[1]):
        if n == name:
            c[1][i] = (name, tv[0], tv[1]); return
    c[1].append((name, tv[0], tv[1]))


def main():
    target = sys.argv[1] if len(sys.argv) > 1 else "26.4.1-fabric"
    world = ROOT / "versions" / target / "run" / "saves" / "playtest"
    file = world / "data" / "minecraft" / "world_gen_settings.dat"
    # before 26.1 the generator settings are in level.dat (Data.WorldGenSettings) and chunks in world/region
    old = not file.exists()
    if old:
        file = world / "level.dat"
    raw = gzip.open(file).read()
    f = io.BytesIO(raw)
    rt = f.read(1)[0]
    rn = f.read(struct.unpack(">H", f.read(2))[0]).decode()
    root = read_tag(rt, f)
    data = get(get(root, "Data")[1], "WorldGenSettings")[1] if old else get(root, "data")[1]
    if len(sys.argv) > 2:
        put(data, "seed", (4, ("l", int(sys.argv[2]))))
    put(data, "generate_features" if old else "generate_structures", (1, ("b", 1)))
    dims = get(data, "dimensions")[1]
    over = get(dims, "minecraft:overworld")[1]
    put(over, "generator", compound(
        type=S("minecraft:noise"),
        settings=S("minecraft:overworld"),
        biome_source=compound(type=S("minecraft:multi_noise"), preset=S("minecraft:overworld"))))
    out = io.BytesIO()
    out.write(bytes([rt])); b = rn.encode(); out.write(struct.pack(">H", len(b))); out.write(b)
    write_tag(rt, root, out)
    with gzip.open(file, "wb") as g:
        g.write(out.getvalue())
    for sub in ("region", "entities", "poi"):
        shutil.rmtree((world if old else world / "dimensions" / "minecraft" / "overworld") / sub, ignore_errors=True)
    shutil.rmtree(world / "datapacks" / "terrain", ignore_errors=True)
    print(f"{world}: overworld now generates normal terrain")


if __name__ == "__main__":
    main()
