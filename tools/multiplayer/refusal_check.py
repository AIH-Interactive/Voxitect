"""Check that a denied player and a server with conflicting engines cannot open an edit session."""
import shutil
import sys

from bridge_check import CACHE, CHANNEL, packet, response, run, string


def prepare_refusal(directory, engine):
    if engine == "FastAsyncWorldEdit":
        shutil.copy2(CACHE / "DfjpjdP5.jar", directory / "plugins/WorldEdit.jar")
    else:
        (directory / "permissions.yml").write_text(
            "voxitect.fixture.deny:\n  default: true\n  children:\n    voxitect.use: false\n",
            encoding="utf-8")


def verify_refusal(player, port, platform, engine):
    player.poll(lambda kind, _: kind == 0x3c)
    player.send(0x0d, string("minecraft:register") + CHANNEL.encode())
    if engine == "WorldEdit":
        response(player, 1)
    player.send(0x0d, packet(2, 1))
    session, _, fields, _ = response(player, 6)
    expected = "conflict" if engine == "FastAsyncWorldEdit" else "没有 voxitect.use 权限"
    assert session == 0 and expected in fields["status"], fields
    print("REFUSAL PASS", platform, engine, fields["status"], flush=True)


if __name__ == "__main__":
    engines = {"denied": "WorldEdit", "conflict": "FastAsyncWorldEdit"}
    run("Spigot", engines[sys.argv[1]], setup=prepare_refusal, check=verify_refusal)
