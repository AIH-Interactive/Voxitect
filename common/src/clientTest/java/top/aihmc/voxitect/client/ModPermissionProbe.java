// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.protocol.Cell;

/** Check real provider overrides and reauthorization on the original connection. */
public final class ModPermissionProbe extends RemoteProbe {
    private RemoteEditor previous;
    private Cell start;

    public boolean reopen() {
        return previous != null && !previous.active() && (step == 1 || step == 4);
    }

    @Override
    protected boolean advance(Minecraft client, RemoteEditor editor) {
        if (editor == previous && (step == 1 || step == 4)) return false;
        switch (step) {
            case 0 -> {
                require(editor.allowed("admin") && !editor.allowed("region.set")
                        && !editor.allowed("blueprint.upload") && !editor.library.canPublish(), "Non-OP override");
                previous = editor;
                capture(client, "admin-only");
                next(2);
                System.out.println("MOD_PERMISSION_STAGE grant");
            }
            case 1 -> {
                require(!previous.active() && editor.session != previous.session && editor.allowed("region.set")
                        && editor.library.canPublish() && !editor.allowed("blueprint.upload")
                        && !editor.allowed("history.reverse"), "Explicit OP denials");
                var p = client.player.blockPosition();
                start = new Cell(p.getX() - 3, p.getY() - 1, p.getZ() - 2);
                editor.camera.overhead(client.player.position(), 16);
                editor.select(start, start.offset(5, 0, 3), "box");
                next(4);
            }
            case 2 -> {
                editor.block = "minecraft:blue_concrete";
                editor.fill(false);
                next(4);
            }
            case 3 -> {
                require(editor.hasDraft() && editor.changes == 24, editor.status);
                capture(client, "denied-to-op");
                previous = editor;
                next(2);
                System.out.println("MOD_PERMISSION_STAGE revoke");
            }
            case 4 -> {
                require(!previous.active() && editor.session != previous.session && !editor.hasDraft()
                        && !editor.allowed("region.set") && editor.allowed("admin"), "Old draft survived revocation");
                previous.confirm();
                next(7);
            }
            case 5 -> {
                for (int x = 0; x < 6; x++) {
                    for (int z = 0; z < 4; z++) {
                        require(block(client, start.offset(x, 0, z)).equals("minecraft:stone"), "Unauthorized edit");
                    }
                }
                capture(client, "revoked");
                System.out.println("MOD_PERMISSIONS PASS admin-only allowed, OP upload/reverse denied, revoke unchanged=24");
                return true;
            }
            default -> throw new AssertionError(step);
        }
        return false;
    }
}
