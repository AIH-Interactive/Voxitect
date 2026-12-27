// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.protocol.Cell;

/** Verify the two permission transitions using a non-operator and real WorldEdit. */
public final class PermissionProbe extends RemoteProbe {
    private RemoteEditor previous;
    private Cell start;

    public boolean reopen() {
        return previous != null && !previous.active() && (step == 4 || step == 9);
    }

    @Override
    protected boolean advance(Minecraft client, RemoteEditor editor) {
        if (editor == previous && (step == 4 || step == 9)) return false;
        var library = editor.library;
        switch (step) {
            case 0, 4 -> {
                require(editor.allowed("region.set") && editor.allowed("clipboard.copy")
                        && editor.allowed("schematic.save") && library.maxCells == 60, "Fixture grants");
                require(!library.canPublish() && !editor.allowed("history.reverse")
                        && !editor.allowed("blueprint.upload") && editor.allowed("admin") == (step == 4),
                        "Admin exemption leaked other grants");
                if (step == 4) require(previous.session != editor.session, "Session not refreshed");
                var pos = client.player.blockPosition();
                start = new Cell(pos.getX() - 6, pos.getY() - 1, pos.getZ() - 3);
                editor.camera.overhead(client.player.position(), 18);
                editor.select(start, start.offset(11, 0, 5), "box");
                next(4);
            }
            case 1, 5 -> {
                require(editor.volume == 72, editor.status);
                editor.copy();
                next(4);
            }
            case 2, 6 -> {
                require(editor.status.contains("复制"), editor.status);
                library.save("server", "private", "限额/测试片段", false, false);
                next(6);
            }
            case 3 -> {
                require(library.serverResult.contains("超过 60 格"), library.serverResult + " " + editor.status);
                capture(client, "limit");
                previous = editor;
                next(3);
                System.out.println("PERMISSION_STAGE admin");
            }
            case 7 -> {
                require(library.serverResult.contains("已保存"), library.serverResult + " " + editor.status);
                editor.block = "minecraft:blue_concrete";
                editor.fill(false);
                next(5);
            }
            case 8 -> {
                require(editor.hasDraft() && editor.changes == 72 && block(client, start).equals("minecraft:stone"),
                        editor.status);
                capture(client, "authorized");
                previous = editor;
                next(3);
                System.out.println("PERMISSION_STAGE revoke");
            }
            case 9 -> {
                require(previous.session != editor.session && !previous.active() && !editor.hasDraft()
                        && !editor.allowed("region.set") && editor.allowed("admin"), "Stale grant after revocation");
                previous.confirm();
                next(7);
            }
            case 10 -> {
                for (int x = 0; x < 12; x++) {
                    for (int z = 0; z < 6; z++) {
                        require(block(client, start.offset(x, 0, z)).equals("minecraft:stone"), "Unauthorized write");
                    }
                }
                capture(client, "revoked");
                next(2);
            }
            case 11 -> {
                System.out.println("PERMISSIONS PASS non-op rejected=72 limit=60 admin-only=72 revoked=72 unchanged");
                return true;
            }
            default -> throw new AssertionError(step);
        }
        return false;
    }
}
