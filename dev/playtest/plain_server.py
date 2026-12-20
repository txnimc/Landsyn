"""Runs a client playtest on a vanilla server, which does not have this mod: python dev/playtest/plain_server.py <target> <script> [playtest options]

The server is Minecraft's own jar from Loom's cache, with a copy of the playtest world, in versions/<target>/run/plain-server.
--again joins the last run's world and keeps the map the client saved for it.
"""
import hashlib
import json
import os
import shutil
import subprocess
import sys
import time
import uuid
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
sys.path.insert(0, str(HERE))
import playtest  # noqa: E402


def offline_id(name):
    digest = bytearray(hashlib.md5(("OfflinePlayer:" + name).encode()).digest())
    digest[6] = digest[6] & 0x0F | 0x30
    digest[8] = digest[8] & 0x3F | 0x80
    return str(uuid.UUID(bytes=bytes(digest)))


def main():
    target, script, rest = sys.argv[1], sys.argv[2], sys.argv[3:]
    version = target.split("-")[0]
    run, folder = ROOT / "versions" / target / "run", ROOT / "versions" / target / "run/plain-server"
    jar = Path.home() / ".gradle/caches/fabric-loom" / version / "minecraft-server.jar"
    folder.mkdir(parents=True, exist_ok=True)
    again = "--again" in rest
    if again:
        rest.remove("--again")
    else:
        shutil.rmtree(folder / "world", ignore_errors=True)
        shutil.copytree(run / "saves/playtest", folder / "world", ignore=shutil.ignore_patterns("session.lock", "wayfarer_map"))
        shutil.rmtree(run / "wayfarer_map", ignore_errors=True)
    shutil.copy(run / "eula.txt", folder)
    port = 25599
    (folder / "server.properties").write_text(f"online-mode=false\nserver-port={port}\nserver-ip=127.0.0.1\nlevel-name=world\nview-distance=10\nspawn-protection=0\n")
    (folder / "ops.json").write_text(json.dumps([{"uuid": offline_id("PlaytestBot"), "name": "PlaytestBot", "level": 4, "bypassesPlayerLimit": False}]))
    built = playtest.prepare

    def prepare(wanted):
        built(wanted)
        path = playtest.launch_file(target, "client")
        launch = json.loads(path.read_text(encoding="utf-8"))
        args = launch["args"]
        at = args.index("--quickPlaySingleplayer")
        args[at:at + 2] = ["--quickPlayMultiplayer", f"127.0.0.1:{port}"]
        launch["jvmArgs"].append("-Dcomparator.playtest.remote=1")
        path.write_text(json.dumps(launch), encoding="utf-8")

    playtest.prepare = prepare
    java = next((ROOT / "versions" / target / "build/playtest").glob("client.launch.json"), None)
    if java is None:
        built([(target, "client")])
        java = playtest.launch_file(target, "client")
    java = json.loads(java.read_text(encoding="utf-8"))["java"]
    log = open(folder / "server.log", "w")
    server = subprocess.Popen([java, "-Xmx2G", "-jar", str(jar), "nogui"], cwd=folder, stdin=subprocess.PIPE, stdout=log, stderr=subprocess.STDOUT, text=True)
    try:
        for _ in range(180):
            if "Done (" in (folder / "server.log").read_text(errors="replace"):
                break
            if server.poll() is not None:
                sys.exit("the server did not start: " + str(folder / "server.log"))
            time.sleep(1)
        else:
            sys.exit("the server took too long")
        sys.argv = ["playtest.py", "client", "--target", target, "--script", script, *rest]
        code = playtest.main()
    finally:
        try:
            server.communicate("stop\n", timeout=30)
        except Exception:
            server.kill()
        log.close()
    sys.exit(code)


main()
