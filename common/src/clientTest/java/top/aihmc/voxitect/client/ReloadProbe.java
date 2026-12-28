// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.protocol.Cell;

/** One connected player, one server process. The driver changes only fixture grants and blueprint settings. */
public final class ReloadProbe extends RemoteProbe {
    private RemoteEditor previous;
    private Cell start;
    private long session;

    public static ReloadProbe afterPair(VoxitectScreen screen) {
        var probe = new ReloadProbe();
        probe.previous = screen.session().remote();
        System.out.println("RELOAD_STAGE begin");
        return probe;
    }

    public boolean reopen() {
        return previous != null && !previous.active() && (step == 0 || step == 3 || step == 5 || step == 7 || step == 9);
    }

    private void role(RemoteEditor editor, String name) {
        previous = editor;
        System.out.println("RELOAD_STAGE " + name);
        next(4);
    }

    private void command(Minecraft client, RemoteEditor editor, boolean allowed) {
        if (!editor.server.equals("Paper") && !editor.server.equals("Spigot")) {
            var root = client.player.connection.getCommands().getRoot().getChild("voxitect");
            boolean visible = root != null && root.getChild("reload") != null;
            require(visible == allowed, "Unexpected reload command visibility: " + visible);
        }
        client.player.connection.sendCommand("voxitect reload");
        next(32);
    }

    @Override
    protected boolean advance(Minecraft client, RemoteEditor editor) {
        if (editor == previous) return false;
        var library = editor.library;
        if (step <= 7) require(library.maxCells == 60 && library.maxBytes == 4096, "Unauthorized reload");
        switch (step) {
            case 0 -> {
                require(!editor.allowed("admin") && !editor.allowed("region.set"), "Expected ordinary player");
                System.out.println("RELOAD_STAGE prepare");
                next(15);
            }
            case 1 -> command(client, editor, false);
            case 2 -> role(editor, "admin");
            case 3 -> {
                require(editor.allowed("admin") && !editor.allowed("region.set"), "Expected admin only");
                command(client, editor, false);
            }
            case 4 -> role(editor, "opdeny");
            case 5 -> {
                require(editor.allowed("region.set") && !editor.allowed("admin"), "OP override not applied");
                command(client, editor, false);
            }
            case 6 -> role(editor, "grant");
            case 7 -> {
                require(!editor.allowed("admin") && !editor.allowed("region.set"), "Expected reload only");
                command(client, editor, true);
            }
            case 8 -> {
                require(library.maxCells == 72 && library.maxBytes == 8192, "Reload permission ineffective");
                require(!library.canBrowse("engine"), "Read-only mode bypassed engine permission");
                role(editor, "edit");
            }
            case 9 -> {
                require(!editor.allowed("admin") && editor.allowed("region.set") && library.canBrowse("engine"),
                        "Expected WE permissions and read-only library");
                session = editor.session;
                var p = client.player.blockPosition();
                start = new Cell(p.getX() - 6, p.getY() - 1, p.getZ() + 9);
                editor.camera.overhead(client.player.position().add(0, 0, 12), 18);
                editor.select(start, start.offset(11, 0, 5), "box");
                next(5);
            }
            case 10 -> {
                require(editor.volume == 72, editor.status);
                editor.copy();
                next(3);
            }
            case 11 -> {
                require(editor.status.contains("复制"), editor.status);
                System.out.println("RELOAD_STAGE invalid");
                next(32);
            }
            case 12 -> {
                require(editor.session == session && library.maxCells == 72 && library.maxBytes == 8192
                        && library.canBrowse("engine"), "Malformed settings replaced working policy");
                library.save("server", "private", "限额/已放宽", false, false);
                next(6);
            }
            case 13 -> {
                require(library.serverResult.contains("已保存"), library.serverResult + " " + editor.status);
                editor.block = "minecraft:blue_concrete";
                editor.fill(false);
                next(5);
            }
            case 14 -> {
                require(editor.hasDraft() && editor.changes == 72, editor.status);
                capture(client, "reload-72");
                System.out.println("RELOAD_STAGE limit");
                next(32);
            }
            case 15 -> {
                require(editor.session == session && editor.hasDraft() && editor.changes == 72,
                        "Reload destroyed the active edit");
                require(library.maxCells == 60 && library.maxBytes == 4096 && !library.canBrowse("engine"),
                        "Console reload did not revoke engine folder and reduce limits");
                editor.cancel();
                next(4);
            }
            case 16 -> {
                library.save("server", "private", "限额/应拒绝", false, false);
                next(5);
            }
            case 17 -> {
                require(library.serverResult.contains("超过 60 格"), library.serverResult + " " + editor.status);
                for (int x = 0; x < 12; x++) {
                    for (int z = 0; z < 6; z++) {
                        require(block(client, start.offset(x, 0, z)).equals("minecraft:stone"), "Reload wrote blocks");
                    }
                }
                capture(client, "reload-60");
                next(2);
            }
            case 18 -> {
                System.out.println("RELOAD PASS ordinary/admin-only/explicit-OP-denial, reload-only grant, "
                        + "invalid retained, console, 60->72->60, engine on/off, draft preserved, unchanged=72");
                return true;
            }
            default -> throw new AssertionError(step);
        }
        return false;
    }
}
