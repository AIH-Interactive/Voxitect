"""Run one real client against an isolated Fabric dedicated server on Windows."""
import gzip
import json
import os
from pathlib import Path
import queue
import random
import struct
import shutil
import socket
import subprocess
import sys
import tempfile
import threading

from bridge_check import CACHE, LAB, PLAYER, PLAYER_ID, ROOT


def run(story, backend):
    if os.getenv("VOXITECT_ACCEPT_EULA") != "true":
        raise RuntimeError("Accept the Minecraft EULA before running this test")
    if backend not in ("OpenGL", "Vulkan") or not story.isalpha() or not story.islower():
        raise ValueError("Invalid client test scenario")
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    directory = Path(tempfile.mkdtemp(prefix=f"fabric-{story}-", dir=LAB))
    print("Isolated fixture", directory, flush=True)
    if story == "remotelibrary":
        local = ROOT / "build/clientTest" / story / backend / "config/voxitect/blueprints/道路"
        local.mkdir(parents=True, exist_ok=True)
        shutil.copy2(ROOT / "examples/roads/concrete-road-9x16.schem", local / "标准段.schem")
        raw = gzip.decompress((ROOT / "examples/roads/concrete-road-9x3.schem").read_bytes())
        marker = b"\x0a\x00\x08Metadata"
        extra = b"\x07\x00\x07Fixture" + struct.pack(">i", 43000) + random.Random(2026).randbytes(43000)
        (local / "混凝土短路.schem").write_bytes(gzip.compress(raw.replace(marker, marker + extra), mtime=0))
    mods = directory / "mods"
    mods.mkdir()
    bundle, = (ROOT / "fabric/build/libs").glob("voxitect-*-universal.jar")
    shutil.copy2(bundle, mods / "voxitect.jar")
    shutil.copy2(CACHE / "fabric-api.jar", mods / "fabric-api.jar")
    if story != "link":
        shutil.copy2(CACHE / "Fgorsc3u.jar", mods / "worldedit.jar")
    game = Path.home() / ".gradle/caches/fabric-loom/26.4.1/minecraft-server.jar"
    shutil.copy2(game, directory / "server.jar")
    # Reuse only the matching installer output, never a previous world's mods, configuration or saves.
    template = CACHE / "fabric-26.4.1-0.20.1"
    if (template / ".fabric/server/fabric-loader-server-0.20.1-minecraft-26.4.1.jar").is_file():
        shutil.copytree(template / ".fabric/server", directory / ".fabric/server")
        shutil.copytree(template / "libraries", directory / "libraries")
    (directory / "eula.txt").write_text("eula=true\n")
    (directory / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port={port}\nonline-mode=false\nenforce-secure-profile=false\n"
        "view-distance=4\nsimulation-distance=3\nlevel-type=minecraft:flat\n"
        'generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},'
        '{"block":"minecraft:stone","height":3}]}\n'
        "generate-structures=false\nspawn-protection=0\ngamemode=creative\nallow-flight=true\n"
        "sync-chunk-writes=false\nenable-rcon=false\nenable-query=false\n"
    )
    (directory / "ops.json").write_text(json.dumps([
        dict(uuid=str(PLAYER_ID), name=PLAYER, level=4, bypassesPlayerLimit=False)
    ]))
    vm_log = directory / "server-vm.log"
    command = ["java", "-Xms256m", "-Xmx1350m", "-XX:ActiveProcessorCount=3",
               "-Xlog:class+load=info,library=info:file=server-vm.log", "-jar",
               str(CACHE / "fabric-server.jar"), "nogui"]
    with subprocess.Popen(command, cwd=directory, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace") as process:
        ready = queue.Queue()
        failures = []
        initialized = threading.Event()

        def relay():
            for line in process.stdout:
                print(line.rstrip(), flush=True)
                if "[Server thread/ERROR]" in line or "at knot//top.aihmc.voxitect." in line:
                    failures.append(line.rstrip())
                if "Voxitect server=dedicated" in line:
                    initialized.set()
                if "Done (" in line:
                    ready.put(True)
            ready.put(False)

        reader = threading.Thread(target=relay)
        reader.start()
        try:
            if not ready.get(timeout=420) or not initialized.wait(10):
                raise RuntimeError("Voxitect dedicated server unavailable")
            client = [str(ROOT / "gradlew.bat"), ":fabric:check" + backend,
                      "-PnativeDir=native/build/platforms", "-Pstory=" + story, f"-PserverPort={port}",
                      "--console=plain", "--max-workers=2"]
            subprocess.run(client, cwd=ROOT, check=True)
        finally:
            if process.poll() is None:
                process.stdin.write("stop\n")
                process.stdin.flush()
            process.wait(timeout=600)
            reader.join()
        if process.returncode:
            raise RuntimeError(f"Server exited {process.returncode}")
    if failures:
        raise AssertionError(failures[:5])
    classes = vm_log.read_text(encoding="utf-8", errors="replace")
    if "top.aihmc.voxitect.fabric.VoxitectMod" not in classes:
        raise AssertionError("Missing dedicated server class-load evidence")
    for line in classes.splitlines():
        if "top.aihmc.voxitect.client." in line or "imgui." in line or "imgui-java" in line:
            raise AssertionError(f"UI code linked on dedicated server: {line}")
    if (directory / ".fabric/voxitect").exists():
        raise AssertionError("Native payload extracted on dedicated server")
    print("SERVER_ISOLATION PASS", story, backend)


if __name__ == "__main__":
    run(*sys.argv[1:])
