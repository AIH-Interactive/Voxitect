"""Exercise Bridge with a real loopback 1.20.1 server and a protocol 763 player."""
import hashlib
import io
import json
import os
from pathlib import Path
import queue
import shutil
import socket
import struct
import subprocess
import sys
import tempfile
import threading
import time
import uuid

ROOT = Path(__file__).resolve().parents[2]
LAB = ROOT / "build/multiplayer"
CACHE = LAB / "cache"
PLAYER = "VoxitectCheck"
PLAYER_ID = uuid.UUID(bytes=hashlib.md5(("OfflinePlayer:" + PLAYER).encode()).digest(), version=3)


def varint(n):
    result = bytearray()
    while n > 127:
        result.append(128 | (n & 127))
        n >>= 7
    result.append(n)
    return bytes(result)


def string(s):
    data = s.encode()
    return varint(len(data)) + data


def read_int(stream):
    n = 0
    for shift in range(0, 35, 7):
        b = stream.read(1)
        if not b:
            raise EOFError("Server closed the connection")
        n |= (b[0] & 127) << shift
        if b[0] < 128:
            return n
    raise ValueError("Invalid packet length")


class Player:
    def __init__(self, port, name=PLAYER):
        self.sock = socket.create_connection(("127.0.0.1", port), timeout=30)
        self.stream = self.sock.makefile("rb")
        self.send(0, varint(763) + string("127.0.0.1") + struct.pack(">H", port) + b"\x02")
        self.send(0, string(name) + b"\0")
        kind, payload = self.packet()
        if kind != 2:
            raise RuntimeError(f"Login failed: {kind} {payload[:180]}")

    def send(self, kind, body):
        data = varint(kind) + body
        self.sock.sendall(varint(len(data)) + data)

    def packet(self):
        size = read_int(self.stream)
        if size > 8 << 20:
            raise ValueError("Oversize packet")
        stream = io.BytesIO(self.stream.read(size))
        return read_int(stream), stream.read()

    def command(self, text):
        self.send(4, string(text) + struct.pack(">qq", int(time.time() * 1000), 0) + bytes(5))

    def poll(self, until, timeout=30):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            kind, body = self.packet()
            if kind == 0x23:
                self.send(0x12, body)
            elif kind == 0x3c:
                self.send(0, body[33:])
            elif kind == 0x1a:
                raise RuntimeError(f"Disconnected: {body[:300]}")
            elif kind == 0x64:
                print("CHAT", body[:450], flush=True)
            if until(kind, body):
                return body
        raise TimeoutError("Expected player response not received")

    def close(self):
        self.stream.close()
        self.sock.close()


def inspect(player, platform, engine):
    player.poll(lambda kind, _: kind == 0x3c)
    for command, expected in [("/pos1 2,64,2", b"2"), ("/pos2 4,65,5", b"24")]:
        player.command(command)
        player.poll(lambda kind, body: kind == 0x64 and expected in body)
    player.command("voxitect")
    message = player.poll(lambda kind, body: kind == 0x64 and b"actor=" in body)
    for part in (platform, engine, str(PLAYER_ID), "selection=24"):
        if part.encode() not in message:
            raise AssertionError((part, message))
    print("ACTOR_CHECK PASS", platform, engine, PLAYER_ID, flush=True)


def prepare(platform, engine, port):
    if os.getenv("VOXITECT_ACCEPT_EULA") != "true":
        raise RuntimeError("Accept the Minecraft EULA for the local test server before using this fixture")
    directory = Path(tempfile.mkdtemp(prefix=f"{platform}-{engine}-", dir=LAB))
    print("Isolated fixture", directory, flush=True)
    plugins = directory / "plugins"
    plugins.mkdir()
    bundle, = (ROOT / "bridge/build/libs").glob("voxitect-bridge-*.jar")
    print("Bridge SHA256", hashlib.sha256(bundle.read_bytes()).hexdigest(), flush=True)
    shutil.copy2(bundle, plugins / "VoxitectBridge.jar")
    shutil.copy2(CACHE / ("DfjpjdP5.jar" if engine == "WorldEdit" else "CyUQUWfI.jar"), plugins / f"{engine}.jar")
    if platform == "Paper":
        server = CACHE / "paper-1.20.1.jar"
        original = LAB / "buildtools-1.20.1/work/minecraft_server.1.20.1.jar"
        if original.exists():
            (directory / "cache").mkdir()
            shutil.copy2(original, directory / "cache/mojang_1.20.1.jar")
    else:
        server = LAB / "buildtools-1.20.1/spigot-1.20.1.jar"
    (directory / "eula.txt").write_text("eula=true\n")
    (directory / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port={port}\nonline-mode=false\nenforce-secure-profile=false\n"
        "network-compression-threshold=-1\nview-distance=3\nsimulation-distance=3\nlevel-type=minecraft:flat\n"
        'generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},'
        '{"block":"minecraft:stone","height":3}]}\n'
        "generate-structures=false\nspawn-protection=0\ngamemode=creative\nallow-flight=true\n"
        "sync-chunk-writes=false\nallow-nether=false\n"
        "spawn-monsters=false\nspawn-animals=false\nenable-rcon=false\nenable-query=false\n"
    )
    (directory / "ops.json").write_text(json.dumps([
        dict(uuid=str(PLAYER_ID), name=PLAYER, level=4, bypassesPlayerLimit=False)
    ]))
    return directory, server


def run(platform, engine):
    if platform not in ("Spigot", "Paper") or engine not in ("WorldEdit", "FastAsyncWorldEdit"):
        raise ValueError("Specify Spigot/Paper and WorldEdit/FastAsyncWorldEdit")
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    directory, server = prepare(platform, engine, port)
    command = ["java", "-Xms320m", "-Xmx1200m", "-XX:ActiveProcessorCount=3",
               "-Dfile.encoding=UTF-8", "-jar", str(server), "nogui"]
    with subprocess.Popen(command, cwd=directory, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace") as process:
        ready = queue.Queue()

        def relay():
            for line in process.stdout:
                print(line.rstrip(), flush=True)
                if "Done (" in line:
                    ready.put(True)
            ready.put(False)

        reader = threading.Thread(target=relay)
        reader.start()
        try:
            if not ready.get(timeout=360):
                raise RuntimeError("Server unavailable")
            player = Player(port)
            try:
                inspect(player, platform, engine)
            finally:
                player.close()
        finally:
            if process.poll() is None:
                process.stdin.write("stop\n")
                process.stdin.flush()
            process.wait(timeout=600)
            reader.join()
        if process.returncode:
            raise RuntimeError(f"Server exited {process.returncode}")


if __name__ == "__main__":
    run(*sys.argv[1:])
