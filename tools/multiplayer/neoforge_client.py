"""Launch the installed NeoForge SDK in an isolated Windows test directory."""
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
from urllib.request import urlopen

from bridge_check import CACHE, PLAYER, ROOT, offline_id

PROPERTIES = dict(line.split("=", 1) for line in (ROOT / "gradle.properties").read_text(encoding="utf-8").splitlines()
                  if "=" in line and not line.startswith("#"))
GAME = PROPERTIES["minecraft_version"]
LOADER = "neoforge"
VERSION = PROPERTIES["neoforge_version"]
SDK = CACHE / f"{LOADER}-{GAME}-{VERSION}"
RUNS = ROOT / "build/ports" / GAME / LOADER / "client"
ASSETS = Path.home() / ".gradle/caches/fabric-loom/assets"


def profile(key):
    return json.loads((SDK / "versions" / key / (key + ".json")).read_text(encoding="utf-8"))


def windows_library(library):
    rules = library.get("rules", [])
    allowed = not rules
    for rule in rules:
        os_rule = rule.get("os", {})
        if os_rule.get("name", "windows") == "windows" and os_rule.get("arch", "x86_64") in ("x86_64", "amd64"):
            allowed = rule["action"] == "allow"
    return allowed and not library["name"].endswith(("-arm64", "-x86"))


def dependencies(base, loader):
    seen = set()
    for library in loader["libraries"] + base["libraries"]:
        if not windows_library(library):
            continue
        group, artifact, version, *classifier = library["name"].split(":")
        key = (group, artifact, *classifier)
        if key in seen:
            continue
        seen.add(key)
        item = library["downloads"]["artifact"]
        path = SDK / "libraries" / item["path"]
        if not path.is_file():
            raise FileNotFoundError(path)
        if hashlib.sha1(path.read_bytes()).hexdigest() != item["sha1"]:
            raise ValueError(f"Unexpected content in {path.name}")
        yield path


def prepare():
    """Reuse matching game artifacts. Only fetch missing Windows libraries from their official manifests."""
    base = profile(GAME)
    loader = profile(f"{LOADER}-{VERSION}")
    for library in loader["libraries"] + base["libraries"]:
        if not windows_library(library):
            continue
        item = library["downloads"]["artifact"]
        path = SDK / "libraries" / item["path"]
        if path.exists():
            continue
        group, artifact, version, *_ = library["name"].split(":")
        cached = Path.home() / ".gradle/caches/modules-2/files-2.1" / group / artifact / version
        source = cached / item["sha1"] / path.name
        path.parent.mkdir(parents=True, exist_ok=True)
        if source.is_file():
            data = source.read_bytes()
        else:
            if not item["url"].startswith(("https://libraries.minecraft.net/", "https://maven.neoforged.net/")):
                raise ValueError(f"Unexpected SDK URL for {library['name']}")
            print("Downloading", path.name, flush=True)
            with urlopen(item["url"], timeout=90) as response:
                data = response.read()
        if hashlib.sha1(data).hexdigest() != item["sha1"]:
            raise ValueError(path.name)
        path.write_bytes(data)
    print("Verified", len(list(dependencies(base, loader))), "Windows SDK libraries for", GAME, LOADER, VERSION)


def launch(story, backend="OpenGL", port=None):
    if backend != "OpenGL" or not re.fullmatch("[a-z]+", story):
        raise ValueError("Use a lowercase OpenGL scenario name")
    base = profile(GAME)
    loader = profile(f"{LOADER}-{VERSION}")
    directory = RUNS / story / backend
    mods = directory / "mods"
    mods.mkdir(parents=True, exist_ok=True)
    name = "ordinary-client-test" if story == "ordinary" else "client-test"
    archive = f"voxitect-{GAME}-{LOADER}-{PROPERTIES['mod_version']}-{name}.jar"
    shutil.copy2(ROOT / LOADER / "build/clientTest" / archive, mods / "sdk-check.jar")
    if story != "optional" and port is None:
        shutil.copy2(SDK / "worldedit.jar", mods / "worldedit.jar")
    options = ["onboardAccessibility:false", "pauseOnLostFocus:false", "syncChunkWrites:false",
               "tutorialStep:none", "renderDistance:5", "simulationDistance:5", "guiScale:2"]
    if story == "palette":
        options.append("lang:zh_cn")
    (directory / "options.txt").write_text("\n".join(options) + "\n", encoding="utf-8")
    guest = story in ("pairtwo", "languest")
    player = "VoxitectGuest" if guest else PLAYER
    vanilla = SDK / "versions" / GAME / (GAME + ".jar")
    classpath = os.pathsep.join(str(p) for p in [*dependencies(base, loader), vanilla])
    assets = GAME + "-" + base["assetIndex"]["id"]
    if not (ASSETS / "indexes" / (assets + ".json")).is_file():
        raise FileNotFoundError(f"SDK assets {assets}")
    values = {"library_directory": str(SDK / "libraries"), "classpath_separator": os.pathsep, "version_name": GAME}
    jvm = [re.sub(r"\$\{(\w+)\}", lambda match: values[match[1]], arg) for arg in loader["arguments"]["jvm"]]
    args = ["-Xmx2G" if story in ("pairone", "pairtwo", "lanhost", "languest") else "-Xmx3G",
            "-XX:ActiveProcessorCount=3", "-Xlog:library=info:file=client-libraries.log",
            "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
            "-Dvoxitect.test.backend=OpenGL", "-Dvoxitect.test.story=" + story]
    program = [*loader["arguments"]["game"], "--username", player, "--uuid", offline_id(player).hex,
               "--version", GAME, "--gameDir", str(directory), "--assetsDir", str(ASSETS),
               "--assetIndex", assets, "--accessToken", "0", "--userType", "legacy", "--width", "1280", "--height", "720"]
    if port is not None:
        if not 1 <= int(port) <= 65535:
            raise ValueError("Invalid loopback port")
        args.append("-Dvoxitect.test.remote=true")
        program.extend(["--quickPlayMultiplayer", f"127.0.0.1:{port}"])
    arguments = [*args, *jvm, "-cp", classpath, loader["mainClass"], *program]
    # Java's argument file avoids the Windows command line limit. Use the installed SDK profile as-is.
    file = directory / "sdk.args"
    file.write_text("\n".join(json.dumps(arg, ensure_ascii=False) for arg in arguments), encoding="utf-8")
    result = subprocess.run(["java", "@" + str(file)], cwd=directory)
    if result.returncode:
        raise SystemExit(result.returncode)


if __name__ == "__main__":
    if sys.argv[1:] == ["prepare"]:
        prepare()
    else:
        launch(*sys.argv[1:])
