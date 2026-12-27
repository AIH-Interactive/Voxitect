"""Change only one loopback server's settings and grants while its game client remains connected."""
from pathlib import Path
import subprocess

from bridge_check import PLAYER, ROOT


def stage_change(line, directory, console, plugin=False):
    if "RELOAD_STAGE " not in line:
        return
    stage = line.strip().rsplit("RELOAD_STAGE ", 1)[1]
    folder = "plugins/VoxitectBridge" if plugin else "config/voxitect"
    settings = directory / folder / "blueprints.properties"
    commands = []
    if stage in ("prepare", "invalid", "limit"):
        values = {"prepare": (8192, 72, "true"), "invalid": (1024, 0, "false"), "limit": (4096, 60, "false")}
        size, cells, enabled = values[stage]
        settings.write_text(f"max-file-bytes={size}\nmax-cells={cells}\nengine-read-only={enabled}\n", encoding="utf-8")
        if stage == "prepare" and not plugin:
            commands.append(f"tag {PLAYER} add vx_fixture")
        if stage != "prepare":
            commands.append("voxitect reload")
    elif stage == "begin":
        commands.extend([f"tag {PLAYER} add vx_fixture", f"deop {PLAYER}"])
    elif stage == "edit":
        commands.append(f"op {PLAYER}")
    else:
        tags = {"admin": ["add vx_admin"], "opdeny": ["remove vx_admin", "add vx_deny"],
                "grant": ["remove vx_deny", "add vx_reload"]}
        if plugin:
            commands.append("vxfixture " + stage)
        else:
            commands.extend(f"tag {PLAYER} {change}" for change in tags[stage])
        if stage == "opdeny":
            commands.append(f"op {PLAYER}")
        if stage == "grant":
            commands.append(f"deop {PLAYER}")
    for command in commands:
        console.write(command + "\n")
    console.flush()


def run_client(command, directory, console, env=None):
    passed = False
    with (directory / "client-console.log").open("w", encoding="utf-8") as log:
        with subprocess.Popen(command, cwd=ROOT, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                              text=True, encoding="utf-8", errors="replace") as client:
            for line in client.stdout:
                print(line.rstrip(), flush=True)
                log.write(line)
                stage_change(line, directory, console)
                passed |= "RELOAD PASS " in line
            if client.wait() or not passed:
                raise AssertionError("No confirmed in-game reload result")
    check_console(directory / "logs/latest.log")


def check_console(path: Path):
    log = path.read_text(encoding="utf-8", errors="replace")
    if "max-cells 必须为正整数" not in log or "max-cells=60 engine-read-only=false" not in log:
        raise AssertionError("Missing malformed and valid console reload evidence")


def check_boundaries():
    """Keep a real transfer, clipboard and legacy session across policy changes on a Paper 1.20.1 loopback fixture."""
    import base64
    import struct
    from bridge_check import CHANNEL, packet, response, run, string

    settings = None

    def configure(directory, engine):
        nonlocal settings
        settings = directory / "plugins/VoxitectBridge/blueprints.properties"

    def probe(player, port, platform, engine):
        player.poll(lambda kind, body: kind == 0x3c)
        player.send(0x0d, string("minecraft:register") + CHANNEL.encode())
        response(player, 1)
        player.send(0x0d, packet(2, 1, fields={"review": "1"}))
        session, revision, _, _ = response(player, 3)
        sequence = 1

        def send(op, expect, fields=None, payload=b""):
            nonlocal revision, sequence
            sequence += 1
            player.send(0x0d, packet(op, sequence, session, revision, fields, payload))
            received, revision, attributes, data = response(player, expect)
            assert received == session
            return attributes

        def mask(enabled):
            player.command("gmask stone" if enabled else "gmask")
            player.poll(lambda kind, body: kind == 0x64 and b"mask" in body.lower())

        def history():
            page = send(31, 31)
            return {"action": "reverse", "position": page["cursor"], "version": page["version"]}

        send(4, 7)
        row = send(40, 40, {"scope": "engine"})["row0"].split("\t")
        entry = {"id": row[0], "version": row[1]}
        send(43, 43, entry)
        token = send(50, 52, {"purpose": "load", "size": "100", "hash": "0" * 64})["token"]
        settings.write_text("max-file-bytes=512\nmax-cells=60\nengine-read-only=false\n", encoding="utf-8")
        player.command("voxitect reload")
        updated = response(player, 26)[2]
        assert updated["maxCells"] == "60" and updated["engineLibrary"] == "false"
        assert "过期" in send(51, 6, {"token": token, "index": "0"}, b"x" * 100)["status"]
        assert "失效" in send(41, 6, entry)["status"]
        assert "未授权" in send(20, 6, {"tool": "PASTE"}, struct.pack(">iii", 0, 70, 0))["status"]
        print("RELOAD_CACHE PASS rejected upload token, cached model and engine clipboard", flush=True)

        # 169 changed cells, only 128 markers. Review must add no history and confirmation must refuse every cell.
        send(10, 7, {"a": "-5,70,-5", "b": "7,70,7"})
        baseline = send(31, 31)
        pending = send(20, 7, {"tool": "region.set", "block": "diamond_block", "conflicts": "1"})
        assert pending["changes"] == "169" and "conflicts" not in pending
        player.command("fill -5 70 -5 7 70 7 minecraft:glass")
        live = response(player, 26)[2]
        assert live["conflicts"] == "169" and len(base64.b64decode(live["markers"])) == 128 * 12
        expired = send(21, 6)
        assert expired["conflicts"] == "169" and expired["markers"] == live["markers"]
        assert send(14, 14, {"p": "-5,70,-5"})["block"] == "minecraft:glass"
        current = send(31, 31)
        assert all(baseline[k] == current[k] for k in ("cursor", "total"))
        print("CONFLICT_BUDGET PASS rejected 169, displayed 128, no history, no client authority", flush=True)

        send(10, 7, {"a": "1,71,1", "b": "3,71,1"})
        send(20, 7, {"tool": "region.set", "block": "yellow_concrete"})
        send(21, 27)
        mask(True)
        masked = send(31, 7, history())
        assert masked["changes"] == "0" and masked["masked"] == "3" and "conflicts" not in masked, masked
        send(22, 7)
        mask(False)
        player.command("fill 1 71 1 3 71 1 minecraft:obsidian")
        player.poll(lambda kind, body: kind == 0x64 and b"3" in body)
        previous = history()
        inverse = send(31, 7, previous)
        assert inverse["changes"] == "0" and inverse["conflicts"] == "3" and inverse["masked"] == "0"
        assert "冲突跳过 3 格" in send(21, 27)["status"]
        assert history()["position"] == previous["position"]
        print("CONFLICT_SKIP PASS masked=3 conflicts=0, then masked=0 conflicts=3, no history", flush=True)

        player.send(0x0d, packet(2, 100))
        session, revision, _, _ = response(player, 3)
        sequence = 100
        send(4, 7)
        send(10, 7, {"a": "1,71,1", "b": "3,71,1"})
        send(20, 7, {"tool": "region.set", "block": "gold_block"})
        player.command("setblock 2 71 1 minecraft:glass")
        player.poll(lambda kind, body: kind == 0x64 and b"71" in body)
        old = send(21, 6)
        assert "方块已变化" in old["status"] and "markers" not in old
        assert send(14, 14, {"p": "2,71,1"})["block"] == "minecraft:glass"
        print("LEGACY_REVIEW PASS text rejection on unnegotiated session", flush=True)

    run("Paper", "WorldEdit", setup=configure, check=probe)


if __name__ == "__main__":
    check_boundaries()
