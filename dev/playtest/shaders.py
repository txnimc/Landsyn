"""Runs a client playtest with a shader pack: python dev/playtest/shaders.py <target> <pack.zip | off> [script] [playtest options]

`off` runs with the shader loader (and Sodium or Embeddium) installed but shaders turned off. The shots of a run are kept in
dev/playtest/out/shaders/<target>-<pack>-<script>/. Everything is put back afterwards.
"""
import json
import os
import shutil
import subprocess
import sys
import urllib.parse
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
# Sodium and Iris for each target (Modrinth version numbers). Forge 1.20.1 gets Embeddium and Oculus from mod.gradle.kts.
MODS = {
    "1.20.1-fabric": {"sodium": "mc1.20.1-0.5.13-fabric", "iris": "1.7.6+1.20.1"},
    "1.21.1-fabric": {"sodium": "mc1.21.1-0.8.13-fabric", "iris": "1.8.14-beta.1+1.21.1-fabric"},
    "1.21.1-neoforge": {"sodium": "mc1.21.1-0.8.13-neoforge", "iris": "1.8.14-beta.1+1.21.1-neoforge"},
    "26.1.2-fabric": {"sodium": "mc26.1.2-0.9.2-fabric", "iris": "1.11.4+26.1-fabric"},
    "26.1.2-neoforge": {"sodium": "mc26.1.2-0.9.2-neoforge", "iris": "1.11.4+26.1-neoforge"},
    "26.4.1-fabric": {"sodium": "mc26.4-0.9.4-fabric", "iris": "1.12.5+26.4.1-fabric"},
    "26.4.1-neoforge": {"sodium": "mc26.4-0.9.4-neoforge", "iris": "1.12.5+26.4.1-neoforge"},
}


def jar(slug, version):
    cache = os.path.join(HERE, "out", "jars")
    os.makedirs(cache, exist_ok=True)
    path = os.path.join(cache, f"{slug}-{version}.jar")
    if not os.path.isfile(path):
        url = f"https://api.modrinth.com/v2/project/{slug}/version/{urllib.parse.quote(version)}"
        with urllib.request.urlopen(url) as r:
            files = json.load(r)["files"]
        file = next((f for f in files if f["primary"]), files[0])
        with urllib.request.urlopen(file["url"]) as r, open(path, "wb") as out:
            shutil.copyfileobj(r, out)
    return path


def main():
    target, pack = sys.argv[1], sys.argv[2]
    rest = sys.argv[3:]
    script = rest.pop(0) if rest and rest[0].endswith(".txt") else os.path.join(HERE, "client", "map.txt")
    run = os.path.join(ROOT, "versions", target, "run")
    mods, packs, config = (os.path.join(run, d) for d in ("mods", "shaderpacks", "config"))
    for d in (mods, packs, config):
        os.makedirs(d, exist_ok=True)
    on = pack != "off"
    name = os.path.splitext(os.path.basename(pack))[0]
    if on:
        shutil.copy(pack, packs)
    placed = []
    for slug, version in MODS.get(target, {}).items():
        placed.append(shutil.copy(jar(slug, version), os.path.join(mods, f"shaders-{slug}.jar")))
    for loader in ("iris", "oculus"):
        with open(os.path.join(config, f"{loader}.properties"), "w") as f:
            f.write(f"enableShaders={str(on).lower()}\nshaderPack={os.path.basename(pack) if on else ''}\ndisableUpdateMessage=true\n")
    env = dict(os.environ)
    if target.endswith("-forge"):
        env["PLAYTEST_GRADLE"] = f"{os.path.join(ROOT, 'gradlew.bat' if os.name == 'nt' else 'gradlew')} -Pshader.mods=true"
    try:
        code = subprocess.call([sys.executable, os.path.join(HERE, "playtest.py"), "client", "--target", target, "--script", script, *rest], env=env)
    finally:
        for p in placed:
            os.remove(p)
    test = os.path.splitext(os.path.basename(script))[0]
    out = os.path.join(HERE, "out", f"{target}-client-{test}")
    keep = os.path.join(HERE, "out", "shaders", f"{target}-{name}-{test}")
    shutil.rmtree(keep, ignore_errors=True)
    if os.path.isdir(out):
        shutil.copytree(out, keep)
    print("kept in", keep)
    sys.exit(code)


main()
