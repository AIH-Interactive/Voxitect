// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import top.aihmc.voxitect.protocol.Cell;

/** A live Velocity transfer between two backends with the same world name. */
public final class ProxyProbe extends RemoteProbe {
    private RemoteEditor first;
    private ClientLevel originalLevel;
    private Cell origin;

    public boolean reopen(Minecraft client) {
        return step == 7 && first != null && !first.active() && client.level != originalLevel;
    }

    @Override
    protected boolean advance(Minecraft client, RemoteEditor editor) {
        var library = editor.library;
        switch (step) {
            case 0 -> {
                require(editor.server.equals("Paper"), editor.server);
                first = editor;
                originalLevel = client.level;
                var pos = client.player.blockPosition();
                origin = new Cell(pos.getX() - 1, pos.getY() - 1, pos.getZ() - 1);
                editor.camera.overhead(client.player.position(), 11);
                editor.select(origin, origin.offset(2, 0, 2), "box");
                next(3);
            }
            case 1 -> {
                require(editor.volume == 9, editor.status);
                editor.copy();
                next(2);
            }
            case 2 -> {
                require(editor.status.contains("复制"), editor.status);
                library.save("server", "private", "切服/起点", false, false);
                next(4);
            }
            case 3 -> {
                require(library.serverResult.contains("已保存"), library.serverResult);
                library.open("private");
                next(3);
            }
            case 4 -> {
                require(library.page.total() == 1, library.status);
                editor.block = "minecraft:blue_concrete";
                editor.fill(false);
                next(4);
            }
            case 5 -> {
                require(editor.hasDraft() && editor.changes == 9 && block(client, origin).equals("minecraft:stone"),
                        editor.status);
                capture(client, "first");
                next(2);
            }
            case 6 -> {
                client.player.connection.sendCommand("server second");
                System.out.println("TRANSFER_REQUEST private=1 draft=9");
                next(10);
            }
            case 7 -> {
                if (first == editor) return false;
                require(!first.active() && editor.server.equals("Spigot") && !editor.dimension.equals(first.dimension),
                        "Stale server identity");
                require(editor.session != first.session && !editor.hasDraft() && editor.volume == 0
                        && library.selected == null && library.page.total() == 0, "State from previous backend");
                library.open("private");
                next(5);
            }
            case 8 -> {
                require(library.page.total() == 0 && library.status.equals("共 0 项"), library.status);
                capture(client, "second");
                next(3);
            }
            case 9 -> {
                System.out.println("TRANSFER PASS Paper -> Spigot fresh-session draft=0 selection=0 private=0");
                return true;
            }
            default -> throw new AssertionError(step);
        }
        return false;
    }
}
