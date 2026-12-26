"""Run a 1.20.1 non-operator builder against the provider's actual limits and protected boundaries."""
import hashlib
import shutil
import struct
import sys
import time
import uuid

from bridge_check import CACHE, Player, handshake, packet, response, run


BUILDER = "VoxitectBuilder"


def configure(directory, engine):
    # Bukkit grants these nodes to non-operators only. Never grant replace, anyblock or a bypass.
    nodes = ("worldedit.selection.pos", "worldedit.region.set", "worldedit.clipboard.copy",
             "worldedit.clipboard.paste", "worldedit.history.undo", "worldedit.history.undo.self",
             "worldedit.global-mask", "worldedit.limit", "fawe.worldguard")
    (directory / "permissions.yml").write_text(
        "voxitect.fixture:\n  default: not op\n  children:\n" +
        "".join(f"    {node}: true\n" for node in nodes), encoding="utf-8")
    if engine == "FastAsyncWorldEdit":
        owner = uuid.UUID(bytes=hashlib.md5(("OfflinePlayer:" + BUILDER).encode()).digest(), version=3)
        shutil.copy2(CACHE / "NpagB1YQ.jar", directory / "plugins/WorldGuard.jar")
        root = directory / "plugins/WorldGuard/worlds/world"
        root.mkdir(parents=True)
        (root / "regions.yml").write_text(
            "regions:\n  builders:\n    type: cuboid\n    priority: 0\n"
            "    min: {x: -16, y: -64, z: -16}\n    max: {x: 15, y: 200, z: 15}\n"
            f"    owners:\n      unique-ids: [{owner}]\n    members: {{}}\n    flags: {{}}\n",
            encoding="utf-8")


def check(operator, port, platform, engine):
    operator.poll(lambda kind, _: kind == 0x3c)
    if engine == "WorldEdit":
        operator.command("worldborder set 32")
        operator.poll(lambda kind, body: kind == 0x64 and b"32" in body)
    operator.command("setblock 16 64 2 minecraft:glass")
    operator.poll(lambda kind, body: kind == 0x64 and b"64" in body)
    builder = Player(port, BUILDER)
    try:
        builder.poll(lambda kind, _: kind == 0x3c)
        session, revision = handshake(builder, platform)
        sequence = 4

        def call(op, expected, fields=None, point=None):
            nonlocal sequence, revision
            time.sleep(0.055)
            data = struct.pack(">iii", *point) if point else b""
            builder.send(0x0d, packet(op, sequence, session, revision, fields, data))
            sequence += 1
            received, revision, result, _ = response(builder, expected)
            assert received == session
            print("BUILDER", op, revision, result.get("status"), flush=True)
            return result

        def command(text, token):
            builder.command(text)
            return builder.poll(lambda kind, body: kind == 0x64 and token in body.lower())

        call(10, 7, {"a": "2,64,2", "b": "4,64,2"})
        fill = {"tool": "region.set", "block": "stone"}
        denied = call(20, 6, {"tool": "region.replace", "from": "air", "block": "stone"})
        assert "权限" in denied["status"], denied
        forbidden = "wheat" if engine == "FastAsyncWorldEdit" else "tnt"
        denied = call(20, 6, {"tool": "region.set", "block": forbidden})
        assert "禁止" in denied["status"], denied
        command("/limit 2", b"2")
        denied = call(20, 6, fill)
        assert "上限" in denied["status"], denied
        command("/limit 10", b"10")
        assert call(20, 7, fill)["changes"] == "3"
        command("/gmask stone", b"mask")
        denied = call(21, 6)
        assert "遮罩" in denied["status"], denied
        assert call(14, 14, {"p": "2,64,2"})["block"] == "minecraft:air"
        command("/gmask", b"mask")
        assert call(20, 7, fill)["changes"] == "3"
        assert "3 / 3" in call(21, 27)["status"]
        assert call(14, 14, {"p": "2,64,2"})["block"] == "minecraft:stone"
        call(30, 7)
        assert call(20, 7, {"tool": "PASTE"}, (6, 64, 2))["changes"] == "3"
        call(22, 7)
        # The clipboard covers x=14,15 (inside) and x=16 (outside).
        denied = call(20, 6, {"tool": "PASTE"}, (14, 64, 2))
        assert "范围" in denied["status"] or "保护" in denied["status"], denied
        call(14, 6, {"p": "16,64,2"})
        assert call(14, 14, {"p": "15,64,2"})["block"] == "minecraft:air"
        call(24, 27)
        assert call(14, 14, {"p": "2,64,2"})["block"] == "minecraft:air"
        operator.command('execute if block 16 64 2 minecraft:glass run tellraw @s {"text":"boundary_intact"}')
        operator.poll(lambda kind, body: kind == 0x64 and b"boundary_intact" in body)
        print("PROTECTION PASS", platform, engine, "non-op set-only forbidden limit mask paste sample undo", flush=True)
    finally:
        builder.close()


if __name__ == "__main__":
    run(*sys.argv[1:], setup=configure, check=check)
