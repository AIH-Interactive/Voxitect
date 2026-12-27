"""Run a native game scenario against an isolated Fabric or NeoForge dedicated server on Windows."""
from concurrent.futures import ThreadPoolExecutor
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
import time

from bridge_check import CACHE, LAB, PLAYER, PLAYER_ID, ROOT, offline_id
import reload_check


PROPERTIES = dict(line.split("=", 1) for line in (ROOT / "gradle.properties").read_text(encoding="utf-8").splitlines()
                  if "=" in line and not line.startswith("#"))
CLIENT = PROPERTIES["minecraft_version"]
PLATFORM = os.getenv("VOXITECT_LOADER", "fabric")
if PLATFORM not in ("fabric", "neoforge"):
    raise ValueError("Select the Fabric or NeoForge SDK")
LOADER = PROPERTIES["neoforge_version" if PLATFORM == "neoforge" else "loader_version"]
CLIENT_RUNS = ROOT / "build/ports" / CLIENT / PLATFORM / "client"
MOD = ROOT / PLATFORM / "build/libs" / f"voxitect-{CLIENT}-{PLATFORM}-{PROPERTIES['mod_version']}-universal.jar"
SERVER_CACHE = CACHE / f"{PLATFORM}-{CLIENT}-{LOADER}"


def client_args(story, backend, port=None, guest_cache=None, loader=PLATFORM):
    if loader == "neoforge":
        args = [sys.executable, "-B", "-u", str(ROOT / "tools/multiplayer/neoforge_client.py"), story, backend]
        if port is not None:
            args.append(str(port))
        return args
    args = [str(ROOT / "gradlew.bat"), ":fabric:check" + backend, "-PnativeDir=native/build/platforms",
            "-Pstory=" + story, "--console=plain", "--configure-on-demand", "--max-workers=1"]
    if port is not None:
        args.append(f"-PserverPort={port}")
    if story in ("pairone", "pairtwo", "lanhost", "languest"):
        args.extend(["-x", ":fabric:remapJar", "-x", ":fabric:remapClientTestJar"])
    if guest_cache is not None:
        args.extend(["--project-cache-dir", str(guest_cache)])
    return args


def configure_pair(directory, config):
    # Recent dedicated servers can enable the whitelist even for a loopback fixture.
    roles = [dict(name=name, uuid=str(offline_id(name))) for name in (PLAYER, "VoxitectGuest")]
    (directory / "whitelist.json").write_text(json.dumps(roles), encoding="utf-8")
    config.mkdir(parents=True, exist_ok=True)
    (config / "blueprints.properties").write_text(
        "max-file-bytes=4096\nmax-cells=60\nengine-read-only=false\n", encoding="utf-8")


def paired_clients(directory, port, lan=False, guest_loader=PLATFORM, console=None):
    if guest_loader not in ("fabric", "neoforge") or lan and guest_loader != PLATFORM:
        raise ValueError("Select compatible SDKs for this paired session")
    first, second = ("lanhost", "languest") if lan else ("pairone", "pairtwo")
    second_backend = "OpenGL"
    sync = directory / "pair-sync"
    sync.mkdir()
    env = dict(os.environ, VOXITECT_PAIR_SYNC=str(sync))
    if console is not None:
        env["VOXITECT_REVIEW_PAIR"] = "1"
    env["JAVA_TOOL_OPTIONS"] = "-Dfile.encoding=UTF-8 -Dmax.bg.threads=1 -XX:ActiveProcessorCount=3"
    if lan:
        env["VOXITECT_LAN_PORT"] = str(port)
    owner_connected = threading.Event()
    started = time.time()

    loaders = {first: PLATFORM, second: guest_loader}
    print("PAIR_LOADERS", PLATFORM, guest_loader, flush=True)

    def play(story, backend):
        # Reuse the guest's remapped SDK between scenarios, never the owner's active Gradle workspace.
        guest_cache = ROOT / "build/ports" / CLIENT / "fabric/guest-gradle" if story == second else None
        command = client_args(story, backend, None if story == "lanhost" else port, guest_cache, loaders[story])
        passed = False
        joined = False
        with (directory / (story + ".log")).open("w", encoding="utf-8") as log:
            with subprocess.Popen(command, cwd=ROOT, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                  text=True, encoding="utf-8", errors="replace") as client:
                for line in client.stdout:
                    print("[" + story + "]", line.rstrip(), flush=True)
                    log.write(line)
                    log.flush()
                    if story == first and console is not None:
                        reload_check.stage_change(line, directory, console)
                    if story == first and ("LAN_READY " if lan else "REMOTE_LINK PASS ") in line:
                        owner_connected.set()
                    if lan:
                        joined |= "LAN_JOIN " in line and "peers=2" in line or "LAN_HOST PASS " in line
                        passed |= ("GPU_CHECK PASS " if story == first else "LAN_GUEST PASS ") in line
                    else:
                        expected = "VoxitectCheck" if story == first else "VoxitectGuest"
                        joined |= "PAIR_JOIN " + expected in line and "peers=2" in line
                        passed |= "REMOTE_UI PASS " + story in line
                return client.wait(), joined, passed

    with ThreadPoolExecutor(max_workers=2) as group:
        owner = group.submit(play, first, "OpenGL")
        # Isolate expensive resource preparation but require both players in the world together.
        while not owner_connected.wait(1):
            if owner.done():
                raise RuntimeError(f"First client did not connect: {owner.result()}")
        guest = group.submit(play, second, second_backend)
        results = owner.result(), guest.result()
    if results != ((0, True, True), (0, True, True)):
        raise RuntimeError(f"Paired client acceptance failed: {results}")
    for story, backend in ((first, "OpenGL"), (second, second_backend)):
        shots = directory / story
        shots.mkdir()
        game = ROOT / "build/ports" / CLIENT / loaders[story] / "client" / story / backend
        for image in game.glob("*.png"):
            if image.stat().st_mtime >= started:
                shutil.copy2(image, shots / image.name)
        expected = {"lanhost": "confirmed.png", "languest": "guest.png"}.get(story, "together.png")
        if not (shots / expected).is_file():
            raise AssertionError(f"Missing new screenshot for {story}")
    print("PAIR_CLIENTS PASS simultaneous distinct players OpenGL", second_backend, flush=True)


def prepare_library(story, backend):
    local = CLIENT_RUNS / story / backend / "config/voxitect/blueprints/道路"
    local.mkdir(parents=True, exist_ok=True)
    shutil.copy2(ROOT / "examples/roads/concrete-road-9x16.schem", local / "标准段.schem")
    raw = gzip.decompress((ROOT / "examples/roads/concrete-road-9x3.schem").read_bytes())
    marker = b"\x0a\x00\x08Metadata"
    extra = b"\x07\x00\x07Fixture" + struct.pack(">i", 43000) + random.Random(2026).randbytes(43000)
    (local / "混凝土短路.schem").write_bytes(gzip.compress(raw.replace(marker, marker + extra), mtime=0))


def verify_missing(directory):
    # Minecraft Main may log a fatal startup exception and return normally to the launcher.
    log = (directory / "logs/latest.log").read_text(encoding="utf-8", errors="replace")
    if PLATFORM == "neoforge":
        rejected = "worldedit" in log.lower() and "voxitect" in log.lower() and (
            "[MISSING]" in log or "Missing or unsupported" in log or "Voxitect requires WorldEdit" in log)
    else:
        rejected = ("Voxitect requires WorldEdit on a dedicated server" in log
                    and "Failed to start the minecraft server" in log)
    if (not rejected or "Done (" in log
            or "Voxitect server=dedicated" in log or (directory / "world").exists()):
        raise AssertionError("Missing WorldEdit must prevent dedicated server startup")
    print("MISSING_ENGINE PASS dedicated server initialization rejected", directory.name)


def run(story, backend):
    if os.getenv("VOXITECT_ACCEPT_EULA") != "true":
        raise RuntimeError("Accept the Minecraft EULA before running this test")
    if backend != "OpenGL" or not story.isalpha() or not story.islower():
        raise ValueError("Invalid client test scenario")
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    directory = Path(tempfile.mkdtemp(prefix=f"{PLATFORM}-{CLIENT}-{story}-", dir=LAB))
    print("Isolated fixture", directory, flush=True)
    if story == "lan":
        paired_clients(directory, port, lan=True)
        return
    if story == "remotelibrary":
        prepare_library(story, backend)
    if story in ("pair", "remotereload"):
        configure_pair(directory, directory / "config/voxitect")
    mods = directory / "mods"
    mods.mkdir()
    if story != "absent":
        shutil.copy2(MOD, mods / "voxitect.jar")
    if PLATFORM == "fabric":
        shutil.copy2(SERVER_CACHE / "fabric-api.jar", mods / "fabric-api.jar")
    if story not in ("missing", "absent"):
        shutil.copy2(SERVER_CACHE / "worldedit.jar", mods / "worldedit.jar")
    if story in ("modpermissions", "pair", "remotereload"):
        fixture = ROOT / PLATFORM / "build/clientTest" / f"voxitect-{CLIENT}-{PLATFORM}-{PROPERTIES['mod_version']}-permission-fixture.jar"
        shutil.copy2(fixture, mods / "permissions.jar")
        if PLATFORM == "fabric":
            shutil.copy2(SERVER_CACHE / "fabric-permissions-api.jar", mods / "fabric-permissions-api.jar")
    if PLATFORM == "neoforge":
        config = directory / "config"
        config.mkdir(exist_ok=True)
        settings = "advertiseDedicatedServerToLan = false\n"
        if story in ("modpermissions", "pair", "remotereload"):
            settings += 'permissionHandler = "vxcheck:fixture"\n'
        (config / "neoforge-server.toml").write_text(settings, encoding="utf-8")
    # Reuse only the matching SDK libraries. Mods, saves and permission data stay isolated.
    template = SERVER_CACHE
    if PLATFORM == "neoforge":
        shutil.copytree(template / "libraries", directory / "libraries", copy_function=os.link)
    else:
        game = Path.home() / f".gradle/caches/fabric-loom/{CLIENT}/minecraft-server.jar"
        shutil.copy2(game, directory / "server.jar")
        if (template / f".fabric/server/fabric-loader-server-{LOADER}-minecraft-{CLIENT}.jar").is_file():
            shutil.copytree(template / ".fabric/server", directory / ".fabric/server")
            shutil.copytree(template / "libraries", directory / "libraries")
    (directory / "eula.txt").write_text("eula=true\n")
    (directory / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port={port}\nonline-mode=false\nenforce-secure-profile=false\n"
        "view-distance=4\nsimulation-distance=3\nlevel-type=minecraft:flat\nmax-players=2\n"
        'generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},'
        '{"block":"minecraft:stone","height":3}]}\n'
        "generate-structures=false\nspawn-protection=0\ngamemode=creative\nallow-flight=true\n"
        "sync-chunk-writes=false\nenable-rcon=false\nenable-query=false\n"
    )
    (directory / "ops.json").write_text(json.dumps([] if story in ("modpermissions", "remotereload") else [
        dict(uuid=str(PLAYER_ID), name=PLAYER, level=4, bypassesPlayerLimit=False)
    ]))
    vm_log = directory / "server-vm.log"
    command = ["java", "-Xms256m", "-Xmx1350m", "-XX:ActiveProcessorCount=3",
               "-Xlog:class+load=info,library=info:file=server-vm.log"]
    if story in ("pair", "remotereload"):
        command.append("-Dvoxitect.check.reload=true")
    if PLATFORM == "neoforge":
        command.extend([f"@libraries/net/neoforged/neoforge/{LOADER}/win_args.txt", "nogui"])
    else:
        command.extend(["-jar", str(SERVER_CACHE / "fabric-server.jar"), "nogui"])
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
            running = ready.get(timeout=420)
            if story == "missing":
                if running:
                    raise AssertionError("Server became available without WorldEdit")
                process.wait(timeout=30)
                verify_missing(directory)
                return
            if not running or (story != "absent" and not initialized.wait(10)):
                raise RuntimeError("Voxitect dedicated server unavailable")
            client = client_args(story, backend, port)
            if story == "pair":
                paired_clients(directory, port, console=process.stdin)
                reload_check.check_console(directory / "logs/latest.log")
            elif story == "remotereload":
                reload_check.run_client(client, directory, process.stdin)
            elif story in ("ordinary", "modpermissions"):
                with subprocess.Popen(client, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                      text=True, encoding="utf-8", errors="replace") as guest:
                    joined = False
                    for line in guest.stdout:
                        print(line.rstrip(), flush=True)
                        if story == "ordinary":
                            joined |= "ORDINARY_JOIN PASS" in line and str(PLAYER_ID) in line
                        else:
                            for stage, command_name in (("grant", "op"), ("revoke", "deop")):
                                if line.rstrip().endswith("MOD_PERMISSION_STAGE " + stage):
                                    process.stdin.write(f"{command_name} {PLAYER}\n")
                                    process.stdin.flush()
                            joined |= "MOD_PERMISSIONS PASS" in line
                    if guest.wait() or not joined:
                        raise AssertionError(f"Missing {story} acceptance evidence")
            else:
                subprocess.run(client, cwd=ROOT, check=True)
        finally:
            if process.poll() is None and reader.is_alive():
                process.stdin.write("stop\n")
                process.stdin.flush()
            process.wait(timeout=600)
            reader.join()
        if process.returncode:
            raise RuntimeError(f"Server exited {process.returncode}")
    if failures:
        raise AssertionError(failures[:5])
    for component in ((".fabric/server", "libraries") if PLATFORM == "fabric" else ()):
        if not (template / component).exists():
            shutil.copytree(directory / component, template / component)
    classes = vm_log.read_text(encoding="utf-8", errors="replace")
    if (f"top.aihmc.voxitect.{PLATFORM}.VoxitectMod" in classes) != (story != "absent"):
        raise AssertionError("Unexpected dedicated server class-load evidence")
    for line in classes.splitlines():
        if "top.aihmc.voxitect.client." in line or "imgui." in line or "imgui-java" in line:
            raise AssertionError(f"UI code linked on dedicated server: {line}")
    if (directory / f".{PLATFORM}/voxitect").exists():
        raise AssertionError("Native payload extracted on dedicated server")
    print("SERVER_ISOLATION PASS", story, backend)


if __name__ == "__main__":
    run(*sys.argv[1:])
