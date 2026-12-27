"""Validate one exact Bridge, server, provider and graphical mod client combination on Windows."""
import hashlib
import json
import os
from pathlib import Path
import queue
import re
import shutil
import socket
import subprocess
import sys
import threading
import time
import zipfile

from bridge_check import CACHE, LAB, ROOT, prepare
import reload_check
from fabric_check import CLIENT, CLIENT_RUNS, MOD, PLATFORM, client_args, configure_pair, paired_clients, prepare_library

# Modrinth version IDs. Each column is a distinct build, never a substitute for a missing release.
# Minecraft: (WorldEdit, FAWE Bukkit, FAWE Paper)
PROVIDERS = {
    "1.20.1": ("DfjpjdP5", "CyUQUWfI", "CyUQUWfI"),
    "1.20.2": ("DfjpjdP5", "CyUQUWfI", "CyUQUWfI"),
    "1.20.3": ("DfjpjdP5", "CyUQUWfI", None),
    "1.20.4": ("DfjpjdP5", "YSQCH9EW", "YSQCH9EW"),
    "1.20.5": ("Bu1zaaoc", "xHVd8612", "o8Ytdhc5"),
    "1.20.6": ("Bu1zaaoc", "Dx0x0kQW", "zAlVhTdU"),
    "1.21": ("Bu1zaaoc", "N86xPK8R", "o8Ytdhc5"),
    "1.21.1": ("Bu1zaaoc", "b9Fl6Ct5", "lmHhJ4ZF"),
    "1.21.2": ("Bu1zaaoc", "N86xPK8R", None),
    "1.21.3": ("XlUIRmF8", "GjiMsU0f", "cf5QSDJ7"),
    "1.21.4": ("XlUIRmF8", "b9Fl6Ct5", "lmHhJ4ZF"),
    "1.21.5": ("XlUIRmF8", "b9Fl6Ct5", "lmHhJ4ZF"),
    "1.21.6": ("XlUIRmF8", "b9Fl6Ct5", "lmHhJ4ZF"),
    "1.21.7": ("XlUIRmF8", "b9Fl6Ct5", "lmHhJ4ZF"),
    "1.21.8": ("XlUIRmF8", "b9Fl6Ct5", "lmHhJ4ZF"),
    "1.21.9": ("XlUIRmF8", "b9Fl6Ct5", "lmHhJ4ZF"),
    "1.21.10": ("XlUIRmF8", "b9Fl6Ct5", "lmHhJ4ZF"),
    "1.21.11": ("XlUIRmF8", "b9Fl6Ct5", "lmHhJ4ZF"),
    "26.1": ("YFnqiUlL", "b9Fl6Ct5", None),
    "26.1.1": ("YFnqiUlL", "b9Fl6Ct5", "lmHhJ4ZF"),
    "26.1.2": ("YFnqiUlL", "b9Fl6Ct5", "lmHhJ4ZF"),
    "26.2": ("YFnqiUlL", "b9Fl6Ct5", "lmHhJ4ZF"),
    "26.3": ("YFnqiUlL", "b9Fl6Ct5", "lmHhJ4ZF"),
    "26.4": ("zKJ4fmA9", None, None),
    "26.4.1": ("zKJ4fmA9", None, None),
}
NO_PAPER = {"1.20.3", "1.21.2", "26.1"}
# Each variant must be requested explicitly. Never replace a failed engine automatically.
ADDITIONAL = {
    ("1.20.6", "Spigot", "FastAsyncWorldEdit"): "xHVd8612",
    ("1.20.6", "Paper", "FastAsyncWorldEdit"): "o8Ytdhc5",
    ("1.21.11", "Spigot", "WorldEdit"): "YFnqiUlL",
    ("26.1.2", "Spigot", "FastAsyncWorldEdit"): "Li78VnLD",
    ("26.2", "Spigot", "FastAsyncWorldEdit"): "Li78VnLD",
}
FATAL = ("Could not pass event", "Exception in thread", "NoSuchMethodError", "Error occurred while enabling",
         "Could not load plugin", "Encountered an unexpected exception")


def sha256(path):
    with path.open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def base_game(server, directory):
    with zipfile.ZipFile(server) as jar:
        checksum, _, name = jar.read("META-INF/download-context").decode().strip().split("\t")
    if not re.fullmatch(r"mojang_[.0-9]+\.jar", name):
        raise ValueError("Unexpected Paper base game filename")
    destination = directory / "cache" / name
    if destination.exists():
        if sha256(destination) != checksum:
            raise ValueError("Unexpected vanilla server checksum")
        return
    version = name[7:-4]
    candidates = [
        CACHE / name,
        Path.home() / f".gradle/caches/fabric-loom/{version}/minecraft-server.jar",
        LAB / f"buildtools-26.3/work/minecraft_server.{version}.jar",
    ]
    for candidate in candidates:
        if candidate.is_file() and sha256(candidate) == checksum:
            destination.parent.mkdir(exist_ok=True)
            shutil.copy2(candidate, destination)
            break


def scenario(version, platform, engine, backend, story="bridgematrix", variant=None):
    if story not in ("remotedesign", "bridgematrix", "bridgepair", "crosslibrary", "denied", "permissions", "remotereload"):
        raise ValueError("Unknown Bridge acceptance scenario")
    if platform not in ("Paper", "Spigot") or backend != "OpenGL":
        raise ValueError("Select the exact server and rendering platform")
    if engine not in ("WorldEdit", "FastAsyncWorldEdit"):
        raise ValueError("Choose exactly one engine")
    if version not in PROVIDERS or platform == "Paper" and version in NO_PAPER:
        raise ValueError("No official server build for this target")
    provider = PROVIDERS[version][0 if engine == "WorldEdit" else 1 if platform == "Spigot" else 2]
    if not provider:
        raise ValueError("No provider release for this server")
    if variant is not None:
        if variant != ADDITIONAL.get((version, platform, engine)):
            raise ValueError("Provider variant does not match this platform and engine")
        provider = variant
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    directory, server = prepare(platform, engine, port, version=version, provider=provider + ".jar")
    if platform == "Paper":
        base_game(server, directory)
    plugins = directory / "plugins"
    if story == "bridgepair":
        configure_pair(directory, plugins / "VoxitectBridge")
        properties = directory / "server.properties"
        properties.write_text(properties.read_text().replace("allow-nether=false", "allow-nether=true"))
    if story == "remotereload":
        configure_pair(directory, plugins / "VoxitectBridge")
        (directory / "ops.json").write_text("[]", encoding="utf-8")
        fixture, = (ROOT / "bridge/build/fixture").glob("*-permission-fixture.jar")
        shutil.copy2(fixture, plugins / "PermissionFixture.jar")
    if story == "permissions":
        configure_pair(directory, plugins / "VoxitectBridge")
        (directory / "ops.json").write_text("[]", encoding="utf-8")
        (directory / "permissions.yml").write_text(
            "voxitect.fixture.copy:\n  default: true\n  children:\n"
            "    worldedit.selection.pos: true\n    worldedit.clipboard.copy: true\n"
            "    worldedit.schematic.save: true\n    worldedit.region.set: true\n", encoding="utf-8")
        fixture, = (ROOT / "bridge/build/fixture").glob("*-permission-fixture.jar")
        shutil.copy2(fixture, plugins / "PermissionFixture.jar")
    if story == "denied":
        (directory / "permissions.yml").write_text(
            "voxitect.fixture.deny:\n  default: true\n  children:\n    voxitect.use: false\n", encoding="utf-8")
    if version != CLIENT:
        shutil.copy2(CACHE / "ViaVersion-5.13.2.jar", plugins / "ViaVersion.jar")
    data = {
        "target": version, "loader": PLATFORM, "platform": platform, "engine": engine, "provider": provider,
        "serverSHA256": sha256(server), "engineSHA256": sha256(CACHE / (provider + ".jar")),
        "bridgeSHA256": sha256(plugins / "VoxitectBridge.jar"), "clientSHA256": sha256(MOD),
        "client": CLIENT, "backend": backend, "via": "5.13.2" if version != CLIENT else "direct",
        "evidence": directory.name, "result": "RUNNING", "story": story,
    }
    print("BRIDGE_CASE", json.dumps(data), flush=True)
    data["result"] = "FAIL"
    try:
        verify(directory, port, server, data)
        data["result"] = "PASS"
    finally:
        (directory / "result.json").write_text(json.dumps(data, indent=2), encoding="utf-8")
        label = "BRIDGE_RESULT" if story == "bridgematrix" else "CROSS_LIBRARY_RESULT"
        if story == "remotedesign":
            label = "DESIGN_BRIDGE_RESULT"
        if story == "bridgepair":
            label = "BRIDGE_PAIR_RESULT"
        if story == "remotereload":
            label = "RELOAD_RESULT"
        if story == "permissions":
            label = "PERMISSIONS_RESULT"
        if story == "denied":
            label = "REFUSAL_RESULT"
        if variant is not None:
            label = "PROVIDER_RESULT"
        print(label, json.dumps(data), flush=True)


def verify(directory, port, server, data):
    command = [os.environ["VOXITECT_SERVER_JAVA"], "-Xms256m", "-Xmx1550m", "-XX:ActiveProcessorCount=3",
               "-Dfile.encoding=UTF-8", "-Dvoxitect.traceDispatch=true",
               "-Xlog:class+load=info:file=server-vm.log", "-jar", str(server), "nogui"]
    ready = queue.Queue()
    failures = []
    dispatch = {}

    def relay(process):
        with (directory / "server-console.log").open("w", encoding="utf-8") as log:
            for line in process.stdout:
                log.write(line)
                log.flush()
                print(line.rstrip(), flush=True)
                startup = re.search(r"Voxitect Backend\[platform=(\w+), engine=(\w+), version=(.*?)\] server=(\S+) java=(\S+)", line)
                if startup:
                    data["route"], data["activeEngine"], data["engineVersion"], data["actual"], data["java"] = startup.groups()
                match = re.search(r"Dispatch (\w+) on (.*)", line)
                if match:
                    dispatch[match[1]] = match[2].strip()
                if "Done (" in line:
                    ready.put(True)
                if any(reason in line for reason in FATAL):
                    failures.append(line.strip())
                    data.setdefault("serverError", line.strip())
            ready.put(False)

    with subprocess.Popen(command, cwd=directory, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace") as process:
        reader = threading.Thread(target=relay, args=(process,))
        reader.start()
        try:
            if not ready.get(timeout=420):
                process.wait(timeout=30)
                raise RuntimeError("Server did not accept players")
            actual = data.get("actual", "").partition(".build.")[0].partition("-")[0]
            if actual != data["target"]:
                raise RuntimeError(f"Expected {data['target']}, server reports {actual or 'no active Bridge'}")
            if data["platform"] != data["route"] or data["engine"] != data["activeEngine"]:
                raise AssertionError("Incorrect server or engine dispatch")
            if data["story"] == "bridgepair":
                data["guestLoader"] = os.getenv("VOXITECT_BRIDGE_GUEST", PLATFORM)
                paired_clients(directory, port, guest_loader=data["guestLoader"])
                data["observed"] = "two players, shared library, stale preview, undo, conflict-safe inverse"
            else:
                run_client(directory, port, data, process.stdin)
        finally:
            data["dispatch"] = dispatch
            if process.poll() is None:
                process.stdin.write("stop\n")
                process.stdin.flush()
            process.wait(timeout=420)
            reader.join()
        if process.returncode:
            raise RuntimeError(f"Server exited {process.returncode}")
    if failures:
        raise AssertionError(failures[:4])
    required = {"player", "confirm", "files", "main"}
    if data["story"] == "remotedesign":
        # Construction has no blueprint file I/O. FAWE uses its own worker and a main-thread reply.
        required = {"player", "confirm"}
        if data["engine"] == "FastAsyncWorldEdit":
            required.add("main")
    if data["story"] == "remotereload":
        # Paper stdout uses the console code page on Windows. Its own UTF-8 log preserves the full reply.
        reload_check.check_console(directory / "logs/latest.log")
    if data["story"] in ("permissions", "remotereload"):
        required = {"player", "files", "main"}
    if data["story"] == "denied":
        if "confirm" in dispatch:
            raise AssertionError("Denied player reached confirmation")
        required = {"player"}
    if data["engine"] == "FastAsyncWorldEdit":
        required.add("fawe")
    if not required <= set(dispatch):
        raise AssertionError(f"Missing dispatch evidence {required - set(dispatch)}")
    classes = (directory / "server-vm.log").read_text(encoding="utf-8", errors="replace")
    if ("top.aihmc.voxitect.bridge.PaperDispatch " in classes) != (data["platform"] == "Paper"):
        raise AssertionError("Paper API crossed the platform boundary")
    if ("top.aihmc.voxitect.bridge.FastDispatch " in classes) != (data["engine"] == "FastAsyncWorldEdit"):
        raise AssertionError("FAWE API crossed the provider boundary")
    if "top.aihmc.voxitect.client." in classes or "imgui." in classes:
        raise AssertionError("Client classes present on plugin server")


def run_client(directory, port, data, console):
    backend = data["backend"]
    story = data["story"]
    if story == "remotereload":
        marker = "RELOAD PASS "
        screenshots = ("reload-72", "reload-60")
    elif story == "permissions":
        marker = "PERMISSIONS PASS "
        screenshots = ("limit", "authorized", "revoked")
    elif story == "denied":
        marker = "REFUSAL PASS "
        screenshots = ("denied",)
    elif story == "crosslibrary":
        prepare_library(story, backend)
        marker = "REMOTE_LIBRARY PASS "
        screenshots = ("local", "private", "public", "partial", "sweep")
    elif story == "remotedesign":
        marker = "DESIGN_REMOTE PASS "
        screenshots = ("design-preview", "design-conflict", "together")
    else:
        marker = "BRIDGE_CLIENT PASS "
        screenshots = ("preview", "written", "undone", "redone")
    command = client_args(story, backend, port)
    start = time.time()
    with (directory / "client-console.log").open("w", encoding="utf-8") as log:
        with subprocess.Popen(command, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                              text=True, encoding="utf-8", errors="replace") as client:
            for line in client.stdout:
                print(line.rstrip(), flush=True)
                log.write(line)
                if story == "remotereload":
                    reload_check.stage_change(line, directory, console, plugin=True)
                if story == "permissions":
                    for stage in ("admin", "revoke"):
                        if line.rstrip().endswith("PERMISSION_STAGE " + stage):
                            console.write("vxfixture " + stage + "\n")
                            console.flush()
                if "方块表不可用" in line:
                    data["error"] = "provider registry unavailable"
                if "BRIDGE_CLIENT refused" in line:
                    data["editorClosed"] = True
                if marker in line:
                    data["observed"] = line.split(marker, 1)[1].strip()
            if client.wait() or "observed" not in data:
                raise RuntimeError("No complete in-game acceptance result")
    run = CLIENT_RUNS / story / backend
    for shot in screenshots:
        name = shot + ".png"
        if (run / name).stat().st_mtime < start:
            raise AssertionError("Client screenshot is stale")
        shutil.copy2(run / name, directory / name)


if __name__ == "__main__":
    scenario(*sys.argv[1:])
