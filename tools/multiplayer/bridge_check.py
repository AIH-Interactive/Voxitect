"""Exercise Bridge with a real loopback 1.20.1 server and a protocol 763 player."""
import gzip
import hashlib
import io
import json
import os
from pathlib import Path
import queue
import random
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


def offline_id(name):
    return uuid.UUID(bytes=hashlib.md5(("OfflinePlayer:" + name).encode()).digest(), version=3)


PLAYER_ID = offline_id(PLAYER)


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


CHANNEL = "voxitect:bridge"


def wire_text(s):
    data = s.encode()
    return struct.pack(">H", len(data)) + data


def read_text(stream):
    return stream.read(struct.unpack(">H", stream.read(2))[0]).decode()


def packet(op, request, session=0, revision=0, fields=None, data=b""):
    fields = fields or {}
    header = struct.pack(">4sBBBqqqB", b"VXMP", 1, 0, op, request, session, revision, len(fields))
    attrs = b"".join(wire_text(k) + wire_text(v) for k, v in fields.items())
    return string(CHANNEL) + header + attrs + struct.pack(">H", len(data)) + data


def response(player, expected):
    body = player.poll(lambda kind, body: kind == 0x17 and body.startswith(string(CHANNEL)))
    stream = io.BytesIO(body[len(string(CHANNEL)):])
    magic, major, minor, op, request, session, revision, count = struct.unpack(">4sBBBqqqB", stream.read(32))
    fields = {read_text(stream): read_text(stream) for _ in range(count)}
    data = stream.read(struct.unpack(">H", stream.read(2))[0])
    if op == 28 and expected != 28:
        print("QUEUED", request, fields, flush=True)
        return response(player, expected)
    if (magic, major, op) != (b"VXMP", 1, expected) or stream.read():
        raise AssertionError((major, minor, op, request, fields))
    return session, revision, fields, data


def handshake(player, platform):
    player.send(0x0d, string("minecraft:register") + CHANNEL.encode())
    response(player, 1)
    wrong = bytearray(packet(2, 1))
    wrong[len(string(CHANNEL)) + 4] = 255
    player.send(0x0d, wrong)
    _, _, rejected, _ = response(player, 6)
    assert "协议版本" in rejected["status"]
    player.send(0x0d, packet(2, 1))
    session, revision, fields, _ = response(player, 3)
    assert session and fields["server"] == platform
    assert int(fields["minY"]) < int(fields["maxY"]) and int(fields["frame"]) == 24576
    player.send(0x0d, packet(4, 2, session, revision))
    _, revision, fields, _ = response(player, 7)
    assert "region.set" in fields["grants"].split(","), fields
    assert fields["library"] == "1"
    assert int(fields["maxBytes"]) == (1024 if platform == "Paper" else 16 << 20)
    assert int(fields["maxCells"]) == (150 if platform == "Paper" else 262144)
    player.send(0x0d, packet(4, 3, 0, revision))
    response(player, 6)
    print("BRIDGE_HANDSHAKE PASS", platform, fields["engine"], flush=True)
    return session, revision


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


def inspect(player, platform, engine, directory):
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
    session, revision = handshake(player, platform)
    check_edits(player, platform, engine, session, revision, directory)


def check_edits(player, platform, engine, session, revision, directory):
    sequence = 4
    previous = None
    scheduled = time.monotonic()

    def call(op, expected, fields=None, *, duplicate=False, points=(), payload=b''):
        nonlocal sequence, revision, previous, scheduled
        # Match a game-tick input cadence and respect the channel's per-player request budget.
        if scheduled > time.monotonic():
            time.sleep(max(0, scheduled - time.monotonic()))
        scheduled = time.monotonic() + 0.05
        if not duplicate:
            data = b"".join(struct.pack(">iii", *point) for point in points) if points else payload
            previous = packet(op, sequence, session, revision, fields, data)
            sequence += 1
        player.send(0x0d, previous)
        received, revision, result, data = response(player, expected)
        assert received == session
        print("EDIT", op, revision, result.get("status", ""), flush=True)
        return result, data

    def sample(block, point="2,64,2"):
        started = time.monotonic()
        while True:
            fields, _ = call(14, 14, {"p": point})
            elapsed = time.monotonic() - started
            if fields["block"].split("[")[0] == "minecraft:" + block:
                print("WORLD_VISIBLE", block, round(elapsed * 1000), "ms", flush=True)
                return
            if engine != "FastAsyncWorldEdit" or elapsed > 5:
                raise AssertionError((block, fields))
            # FAWE's chat message can precede its queued chunk writes.
            time.sleep(0.10)

    def set_preview(block):
        fields, data = call(20, 7, {"tool": "region.set", "block": block})
        assert fields["changes"] == "24" and len(data) >= 24 * 14, fields

    fields, _ = call(13, 13)
    assert int(fields["total"]) > 700 and "minecraft:" in fields["items"], fields
    fields, _ = call(12, 12)
    assert "air × 24" in fields["distribution"], fields
    call(11, 7)
    call(10, 6, {"a": "0,0,0", "b": "30000000,64,2"})
    call(10, 7, {"a": "2,63,2", "b": "4,64,5"})
    call(10, 7, {"a": "2,64,2", "b": "4,65,5", "mode": "shift"})
    call(20, 6, {"tool": "region.set", "block": "invalid:not_on_server"})
    set_preview("stone")
    sample("air")
    started = time.monotonic()
    first, _ = call(21, 27)
    confirmed = time.monotonic()
    duplicate, _ = call(21, 27, duplicate=True)
    assert first == duplicate and "24 / 24" in first["status"]
    sample("stone")
    print("EDIT_TIMING", engine, "confirm_ms", round((confirmed - started) * 1000),
          "visible_ms", round((time.monotonic() - started) * 1000), flush=True)
    player.command("/undo")
    player.poll(lambda kind, body: kind == 0x64 and (b"undo" in body.lower() or b"undid" in body.lower()))
    sample("air")
    call(25, 27)
    sample("stone")
    call(24, 27)
    sample("air")
    player.command("/set gold_block")
    player.poll(lambda kind, body: kind == 0x64 and b"24" in body)
    sample("gold_block")
    call(24, 27)
    sample("air")
    fields, _ = call(20, 7, {"tool": "region.replace", "block": "blue_concrete", "from": "air"})
    assert fields["changes"] == "24"
    player.command("setblock 2 64 2 minecraft:glass")
    player.poll(lambda kind, body: kind == 0x64 and b"64" in body)
    fields, _ = call(21, 6)
    assert "方块已变化" in fields["status"], fields
    sample("glass")
    print("BRIDGE_EDITS PASS", platform, engine, flush=True)
    check_tools(call, sample)
    print("BRIDGE_TOOLS PASS", platform, engine, flush=True)
    check_library(call, sample, platform, player, directory / "plugins" / engine / "schematics")
    check_advanced(call, sample, player)
    call(10, 7, {"a": "2,64,2", "b": "2,64,2"})
    if platform == "Spigot" and engine == "WorldEdit":
        before, _ = call(14, 14, {"p": "2,64,2"})
        history, _ = call(31, 31)
        call(20, 7, {"tool": "region.set", "block": "diamond_block"})
        # Keep handling network packets until this one draft exceeds the real 120-second TTL.
        deadline = time.monotonic() + 121
        player.poll(lambda _kind, _body: time.monotonic() >= deadline, timeout=145)
        expired, _ = call(21, 6)
        assert "预览已过期" in expired["status"], expired
        after, _ = call(14, 14, {"p": "2,64,2"})
        current, _ = call(31, 31)
        assert before["block"] == after["block"]
        assert all(history[key] == current[key] for key in ("cursor", "total"))
        print("DRAFT_EXPIRY PASS unchanged world and history", flush=True)
    call(20, 7, {"tool": "region.set", "block": "diamond_block"})
    player.command("deop " + PLAYER)
    _, _, invalidated, _ = response(player, 8)
    assert "权限" in invalidated["status"], invalidated
    _, _ = call(21, 6)
    print("REVOKED_DRAFT PASS", platform, engine, flush=True)


def check_tools(call, sample):
    fields, _ = call(10, 7, {"tool": "TRACE"}, points=[(2, 64, 2), (4, 64, 2)])
    assert fields["volume"] == "3"
    fields, _ = call(10, 7, {"tool": "TRACE", "combine": "subtract"}, points=[(3, 64, 2)])
    assert fields["volume"] == "2" and fields["composite"] == "true", fields
    fields, _ = call(20, 7, {"tool": "region.set", "block": "stone"})
    assert fields["changes"] == "2", fields
    call(21, 27)
    sample("air", "3,64,2")
    sample("stone")
    call(24, 27)
    sample("glass")
    call(11, 7)
    fields, _ = call(20, 7, {"tool": "DRAW", "block": "red_concrete"}, points=[(2, 64, 2), (4, 64, 2)])
    assert fields["cursor"] == "1" and fields["changes"] == "3"
    fields, _ = call(20, 7, {"tool": "PAINT", "block": "blue_concrete"}, points=[(2, 64, 2)])
    assert fields["cursor"] == "2" and fields["changes"] == "3"
    fields, data = call(23, 7)
    assert b"red_concrete" in data and b"blue_concrete" not in data
    fields, _ = call(23, 7)
    assert fields["changes"] == "0"
    call(23, 6)
    call(23, 7, {"redo": "true"})
    call(23, 7, {"redo": "true"})
    call(21, 27)
    sample("blue_concrete")
    sample("red_concrete", "4,64,2")
    call(10, 7, {"a": "2,64,2", "b": "4,64,2"})
    call(30, 7)
    fields, _ = call(20, 7, {"tool": "PASTE"}, points=[(5, 64, 2)])
    assert fields["changes"] == "3"
    call(21, 27)
    sample("blue_concrete", "5,64,2")
    call(24, 27)
    sample("air", "5,64,2")
    call(24, 27)
    sample("glass")
    sample("air", "4,64,2")
    fields, _ = call(20, 7, {"tool": "ROAD", "curve": "line"}, points=[(0, 68, 0), (0, 68, 15)])
    assert fields["changes"] == "144", fields
    call(21, 27)
    sample("white_concrete", "0,68,2")
    sample("gray_concrete", "-4,68,2")
    sample("gray_concrete", "4,68,2")
    call(10, 7, {"a": "-4,68,0", "b": "4,68,15"})
    call(30, 7)
    fields, _ = call(20, 7, {"tool": "SWEEP", "curve": "bezier"},
                     points=[(-5, 69, -5), (-5, 69, 10), (9, 69, 10)])
    assert int(fields["changes"]) > 125
    call(21, 27)
    sample("white_concrete", "-5,69,-5")
    sample("white_concrete", "9,69,10")
    call(24, 27)
    sample("air", "9,69,10")
    call(24, 27)
    sample("air", "0,68,2")
    square = [(0, 64, 0), (3, 64, 0), (3, 64, 3), (0, 64, 3)]
    for shape in ("POLYGON", "LASSO"):
        fields, _ = call(10, 7, {"tool": shape, "above": "1"}, points=square)
        assert fields["volume"] == "32", fields
    for shape in ("CYLINDER", "ELLIPSOID"):
        fields, _ = call(10, 7, {"tool": shape}, points=[(0, 64, 0), (3, 66, 3)])
        assert 20 < int(fields["volume"]) < (147 if shape == "CYLINDER" else 245), fields
    fields, _ = call(10, 7, {"tool": "CONVEX"}, points=square + [(0, 67, 0)])
    assert 16 < int(fields["volume"]) < 64, fields
    fields, _ = call(20, 7, {"tool": "RAISE", "height": "2"}, points=[(2, 64, 2)])
    assert fields["changes"] == "2", fields
    call(22, 7)
    fields, _ = call(20, 7, {"tool": "SCATTER", "block": "blue_concrete", "radius": "2"},
                     points=[(2, 67, 2)])
    assert fields["changes"] == "13", fields
    call(22, 7)


def check_library(call, sample, platform, player, original_root):
    def page(scope, **args):
        fields, _ = call(40, 40, {"scope": scope, **args})
        return [fields[f"row{i}"].split("\t") for i in range(min(16, int(fields["total"]) - int(fields["start"])))]

    def ref(row):
        return {"id": row[0], "version": row[1]}

    def pull(result):
        token = result["token"]
        payload = bytearray()
        for i in range((int(result["size"]) + 19455) // 19456):
            fields, chunk = call(52, 51, {"token": token, "index": str(i)})
            assert fields["index"] == str(i) and 0 < len(chunk) <= 19456
            payload.extend(chunk)
        assert len(payload) == int(result["size"])
        assert hashlib.sha256(payload).hexdigest() == result["hash"]
        call(53, 53, {"token": token})
        return bytes(payload)

    def push(data, *, missing=False, corrupt=False, expected=43, **options):
        fields = {"purpose": "load", "size": str(len(data)),
                  "hash": "0" * 64 if corrupt else hashlib.sha256(data).hexdigest(), **options}
        result, _ = call(50, 52, fields)
        token = result["token"]
        if missing:
            call(51, 6, {"token": token, "index": "1"}, payload=data[19456:38912])
            return
        for i in range(0, len(data), 19456):
            result, _ = call(51, 52, {"token": token, "index": str(i // 19456)}, payload=data[i:i+19456])
            assert int(result["index"]) == i // 19456 + 1
        return call(53, 6 if corrupt else expected, {"token": token})[0]

    if platform == "Paper":
        original, = page("engine")
        assert original[2] == "Existing/road.schem" and original[5] == "false", original
        call(41, 41, ref(original))
        call(44, 6, ref(original))
        call(42, 6, {"scope": "engine", "path": "Existing/road"})
        print("READ_ONLY_ENGINE PASS", flush=True)
    else:
        call(40, 6, {"scope": "engine"})
    assert not page("private")
    call(42, 6, {"path": "../escape"})
    destination = {"path": "道路/混凝土", "to": "both"}
    saved, _ = call(42, 42, destination)
    assert saved["serverOK"] == "true", saved
    snapshot = pull(saved)
    assert len(snapshot) > 60
    duplicate, _ = call(42, 42, destination)
    assert duplicate["serverOK"] == "false" and "同名" in duplicate["server"], duplicate
    assert pull(duplicate) == snapshot
    call(42, 6, {"to": "local", "retryHash": "0" * 64})
    retry, _ = call(42, 42, {"to": "local", "retryHash": saved["hash"]})
    assert pull(retry) == snapshot
    assert page("private", all="false")[0][2] == "道路"
    row, = page("private", all="false", folder="道路")
    assert row[2] == "道路/混凝土.schem" and row[5] == "true"
    model, samples = call(41, 41, ref(row))
    assert model["size"] == "9,1,16" and model["format"] == "2", model
    assert b"gray_concrete" in samples and b"white_concrete" in samples
    published, _ = call(42, 42, {**ref(row), "scope": "public", "path": "市政/公路"})
    assert published["serverOK"] == "true"
    call(43, 43, ref(row))
    fields, _ = call(20, 7, {"tool": "PASTE"}, points=[(-4, 73, 0)])
    assert fields["changes"] == "144"
    call(21, 27)
    sample("white_concrete", "0,73,0")
    call(24, 27)
    sample("air", "0,73,0")
    replace = {"path": row[2], "replace": row[0], "previous": row[1]}
    fresh, _ = call(42, 42, replace)
    assert fresh["serverOK"] == "true" and fresh["version"] != row[1], fresh
    call(43, 6, ref(row))
    call(44, 6, ref(row))
    call(20, 6, {"tool": "PASTE"}, points=[(0, 71, 0)])
    call(44, 44, {"id": fresh["id"], "version": fresh["version"]})
    data = (ROOT / "examples/roads/concrete-road-9x3.schem").read_bytes()
    # Add incompressible, ignored metadata to a valid block-only Sponge file.
    raw = gzip.decompress(data)
    marker = b"\x0a\x00\x08Metadata"
    padding = random.Random(154).randbytes(43000)
    extra = b"\x07\x00\x07Fixture" + struct.pack(">i", len(padding)) + padding
    full = gzip.compress(raw.replace(marker, marker + extra), mtime=0)
    assert len(full) > 2 * 19456
    push(full, missing=True)
    push(full, corrupt=True)
    assert not page("private")
    push(full)
    assert not page("private")
    fields, _ = call(20, 7, {"tool": "PASTE"}, points=[(0, 73, 0)])
    assert fields["changes"] == "27"
    call(21, 27)
    sample("white_concrete", "0,73,0")
    sample("gray_concrete", "-4,73,0")
    call(24, 27)
    sample("air", "0,73,0")
    unknown = gzip.compress(raw.replace(b"minecraft:gray_concrete", b"minecraft:xxxx_concrete"))
    rejected = push(unknown, expected=6)
    assert "不支持" in rejected["status"] or "不匹配" in rejected["status"], rejected
    uploaded = push(full, purpose="save", path="道路/短路", expected=42)
    assert uploaded["serverOK"] == "true"
    downloaded, _ = call(42, 42, {**ref(page("private")[0]), "to": "local"})
    assert pull(downloaded) == full
    # Import Voxitect's serialized bytes with the installed engine's own command and reader.
    original_root.mkdir(exist_ok=True, parents=True)
    (original_root / "voxitect-export.schem").write_bytes(snapshot)
    player.command("/schem load voxitect-export.schem")
    reply = player.poll(lambda kind, body: kind == 0x64 and b"voxitect-export" in body)
    print("SCHEM_COMMAND", reply[:300], flush=True)
    fields, _ = call(20, 7, {"tool": "PASTE"}, points=[(-4, 73, 0)])
    assert fields["changes"] == "144", fields
    call(22, 7)
    print("ENGINE_IMPORT PASS Sponge v2", flush=True)
    print("BRIDGE_LIBRARY PASS", len(full), "bytes, three chunks", flush=True)


def check_advanced(call, sample, player):
    def row(page, position):
        entries = (page[f"row{i}"].split("|") for i in range(int(page["rows"])))
        return next(r for r in entries if int(r[0]) == position)

    def action(page, position, name="seek", expected=31):
        return call(31, expected, {"action": name, "position": str(position), "version": page["version"]})[0]

    def change(x, block):
        player.command(f"setblock {x} 90 4 minecraft:{block}")
        player.poll(lambda kind, body: kind == 0x64 and b"90" in body)
        sample(block, f"{x},90,4")

    call(10, 7, {"a": "4,90,4", "b": "6,90,4"})
    brush = {"tool": "EXPRESSION", "radius": "1", "block": "yellow_concrete", "from": "blue_concrete"}
    call(20, 6, {**brush, "formula": "java.lang.Runtime()"})
    call(20, 6, {**brush, "formula": "1 / 0"})
    call(20, 6, {**brush, "formula": "1", "scale": "0"})
    first, _ = call(20, 7, {**brush, "formula": "dx == 0 ? -1 : 1"})
    assert first["changes"] == "3" and first["steps"] == "1", first
    stroke, _ = call(20, 7, {**brush, "formula": "d == 0 ? -1 : 0"}, points=[(6, 90, 4), (7, 90, 4)])
    assert stroke["changes"] == "3" and stroke["steps"] == "2", stroke
    call(23, 7)
    call(23, 7, {"redo": "true"})
    sample("air", "5,90,4")
    call(21, 27)
    sample("yellow_concrete", "4,90,4")
    sample("blue_concrete", "5,90,4")
    sample("blue_concrete", "6,90,4")
    sample("air", "7,90,4")
    page, _ = call(31, 31)
    pos = int(page["cursor"])
    latest = row(page, pos)
    assert latest[1:] == ["表达式笔刷", "3", "false", "true"], page
    action(page, pos + 1, "reverse", 6)
    change(4, "glass")
    inverse = action(page, pos, "reverse", 7)
    assert inverse["changes"] == "2" and "冲突跳过 1 格" in inverse["status"], inverse
    change(5, "obsidian")
    done, _ = call(21, 27)
    assert "1 / 1" in done["status"] and "冲突跳过 2 格" in done["status"], done
    sample("glass", "4,90,4")
    sample("obsidian", "5,90,4")
    sample("air", "6,90,4")
    page, _ = call(31, 31)
    end = int(page["cursor"])
    assert row(page, end)[1] == "独立恢复", page
    undo = action(page, end - 1)
    sample("blue_concrete", "6,90,4")
    redo = action(undo, end)
    sample("air", "6,90,4")
    empty = action(redo, end - 1, "reverse", 7)
    assert empty["changes"] == "0" and "冲突跳过 3 格" in empty["status"], empty
    call(21, 27)
    same, _ = call(31, 31)
    assert same["cursor"] == same["total"] == str(end)
    player.command("/set iron_block")
    player.poll(lambda kind, body: kind == 0x64 and b"3" in body)
    sample("iron_block", "6,90,4")
    stale = action(same, end - 1, expected=6)
    assert "历史已变化" in stale["status"], stale
    fresh, _ = call(31, 31)
    final = int(fresh["cursor"])
    assert row(fresh, final)[4] == "false"
    back = action(fresh, final - 2)
    assert "撤销 2 步" in back["status"], back
    sample("blue_concrete", "6,90,4")
    forward = action(back, final)
    assert "重做 2 步" in forward["status"], forward
    sample("iron_block", "6,90,4")
    print("HISTORY PASS conflicts=2 allSkipped=3 external=stale undo=2 redo=2", flush=True)

    call(10, 7, {"a": "4,91,4", "b": "6,91,4"})
    fluid = {"tool": "FLUID", "steps": "1", "source": "true", "supported": "true"}
    call(20, 6, {**fluid, "steps": "65"}, points=[(5, 91, 4)])
    call(20, 6, fluid, points=[(7, 91, 4)])
    water, _ = call(20, 7, fluid, points=[(5, 91, 4)])
    assert water["changes"] == "3" and "自然流动" in water["status"], water
    sample("air", "5,91,4")
    call(21, 27)
    sample("water", "5,91,4")
    history, _ = call(31, 31)
    assert row(history, int(history["cursor"]))[1:3] == ["流体模拟", "3"]
    call(24, 27)
    sample("air", "5,91,4")
    print("ADVANCED PASS expression=3 stroke=2 fluid=3 bounded=true", flush=True)


def check_guest_library(observer, session, revision):
    def attempt(op, sequence, expected, body):
        observer.send(0x0d, packet(op, sequence, session, revision, body))
        _, _, result, _ = response(observer, expected)
        return result
    assert attempt(40, 4, 40, {"scope": "private"})["total"] == "0"
    public = attempt(40, 5, 40, {"scope": "public"})
    row = public["row0"].split("\t")
    assert row[2] == "市政/公路.schem" and row[5] == "false", row
    entry = {"id": row[0], "version": row[1]}
    assert attempt(41, 6, 41, entry)["size"] == "9,1,16"
    attempt(43, 7, 6, entry)
    attempt(44, 8, 6, entry)
    attempt(42, 9, 6, {**entry, "to": "local"})
    attempt(42, 10, 6, {**entry, "scope": "public", "path": "侵占"})
    attempt(50, 11, 6, {"purpose": "load", "size": "5", "hash": "0" * 64})
    own = attempt(42, 12, 42, {**entry, "path": "私人副本"})
    assert own["serverOK"] == "true", own
    attempt(44, 13, 44, {"id": own["id"], "version": own["version"]})
    attempt(20, 14, 6, {"tool": "EXPRESSION", "formula": "1"})
    attempt(20, 15, 6, {"tool": "FLUID"})
    attempt(31, 16, 6, {"action": "reverse", "position": "1", "version": "1"})
    print("ADVANCED_GUEST PASS expression fluid reverse denied", flush=True)
    print("GUEST_LIBRARY PASS isolated private, shared read, no exports or world changes", flush=True)


def prepare(platform, engine, port, *, version="1.20.1", provider=None, compression=256):
    if os.getenv("VOXITECT_ACCEPT_EULA") != "true":
        raise RuntimeError("Accept the Minecraft EULA for the local test server before using this fixture")
    directory = Path(tempfile.mkdtemp(prefix=f"{platform}-{version}-{engine}-", dir=LAB))
    print("Isolated fixture", directory, flush=True)
    plugins = directory / "plugins"
    plugins.mkdir()
    bundle, = (ROOT / "bridge/build/libs").glob("voxitect-bridge-*.jar")
    print("Bridge SHA256", hashlib.sha256(bundle.read_bytes()).hexdigest(), flush=True)
    shutil.copy2(bundle, plugins / "VoxitectBridge.jar")
    if engine != "None":
        engine_jar = provider or ("DfjpjdP5.jar" if engine == "WorldEdit" else "CyUQUWfI.jar")
        shutil.copy2(CACHE / engine_jar, plugins / f"{engine}.jar")
    if platform == "Paper" and not provider:
        config = plugins / "VoxitectBridge"
        config.mkdir()
        (config / "blueprints.properties").write_text(
            "engine-read-only=true\nmax-file-bytes=1024\nmax-cells=150\n")
        old = plugins / engine / "schematics/Existing"
        old.mkdir(parents=True)
        shutil.copy2(ROOT / "examples/roads/concrete-road-9x3.schem", old / "road.schem")
    if platform == "Paper":
        server = CACHE / f"paper-{version}.jar"
        original = LAB / f"buildtools-{version}/work/minecraft_server.{version}.jar"
        if original.exists():
            (directory / "cache").mkdir()
            shutil.copy2(original, directory / f"cache/mojang_{version}.jar")
    else:
        server = LAB / f"buildtools-{version}/spigot-{version}.jar"
    (directory / "eula.txt").write_text("eula=true\n")
    (directory / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port={port}\nonline-mode=false\nenforce-secure-profile=false\n"
        f"network-compression-threshold={compression}\nview-distance=3\nsimulation-distance=3\nlevel-type=minecraft:flat\n"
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


def run(platform, engine, *, setup=None, check=None):
    if platform not in ("Spigot", "Paper") or engine not in ("WorldEdit", "FastAsyncWorldEdit", "None"):
        raise ValueError("Specify Spigot/Paper and WorldEdit/FastAsyncWorldEdit")
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    # Only the raw protocol fixture needs uncompressed frames. SDK clients use the server default.
    directory, server = prepare(platform, engine, port, compression=-1)
    if setup:
        setup(directory, engine)
    command = ["java", "-Xms320m", "-Xmx1200m", "-XX:ActiveProcessorCount=3",
               "-Dfile.encoding=UTF-8", "-jar", str(server), "nogui"]
    with subprocess.Popen(command, cwd=directory, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace") as process:
        ready = queue.Queue()
        missing = threading.Event()
        disabled = threading.Event()

        def relay():
            for line in process.stdout:
                print(line.rstrip(), flush=True)
                if "Install WorldEdit or FastAsyncWorldEdit" in line:
                    missing.set()
                if "Disabling VoxitectBridge" in line:
                    disabled.set()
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
                if check:
                    check(player, port, platform, engine)
                elif engine == "None":
                    player.poll(lambda kind, _: kind == 0x3c)
                    if not missing.is_set() or not disabled.is_set():
                        raise AssertionError("Bridge must disable itself when neither engine is installed")
                    print("MISSING_ENGINE PASS Bridge disabled, ordinary player joined", flush=True)
                else:
                    inspect(player, platform, engine, directory)
                    observer = Player(port, "VoxitectGuest")
                    try:
                        observer.poll(lambda kind, _: kind == 0x3c)
                        observer.send(0x0d, string("minecraft:register") + CHANNEL.encode())
                        response(observer, 1)
                        observer.send(0x0d, packet(2, 1))
                        guest_session, _, fields, _ = response(observer, 3)
                        grants = set(fields["grants"].split(","))
                        assert "use" in grants and not grants.intersection(
                            {"region.set", "admin", "blueprint.publish", "brush.expression"}), grants
                        observer.send(0x0d, packet(4, 2, guest_session))
                        _, guest_revision, _, _ = response(observer, 7)
                        observer.send(0x0d, packet(20, 3, guest_session, guest_revision,
                                                   {"tool": "region.set", "block": "diamond_block"}))
                        _, _, result, _ = response(observer, 6)
                        assert "权限" in result["status"], result
                        print("GUEST_PERMISSIONS PASS", sorted(grants), flush=True)
                        check_guest_library(observer, guest_session, guest_revision)
                    finally:
                        observer.close()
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
