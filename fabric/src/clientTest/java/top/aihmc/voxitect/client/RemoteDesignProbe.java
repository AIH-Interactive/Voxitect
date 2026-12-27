// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.core.Direction;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.PathPoints;
import java.util.List;
import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Construction;
import top.aihmc.voxitect.protocol.Construction.Cap;
import top.aihmc.voxitect.protocol.Construction.Plane;

/** A single connection without WorldEdit on the client. */
final class RemoteDesignProbe extends RemoteProbe {
    private static final Cell A = new Cell(-5, -61, -4);
    private static final Cell CHANGE = new Cell(0, -61, 0);
    private static final Cell.Bounds BOX = A.to(A.offset(9, 4, 7));

    private static Construction shape(boolean wall) {
        var p = wall ? A.offset(0, 1, 0) : A;
        return new Construction(wall, Plane.Y, List.of(p, p.offset(9, 0, 0), p.offset(9, 0, 7), p.offset(0, 0, 7)),
                wall ? 4 : 1, 1, true, 0, Cap.FLAT, false);
    }

    private final boolean owner, paired;
    private final Path sync;

    RemoteDesignProbe(boolean owner, boolean paired) {
        this.owner = owner;
        this.paired = paired;
        sync = paired ? Path.of(System.getenv("VOXITECT_PAIR_SYNC")) : null;
    }

    private void signal(String event) {
        try {
            Files.createFile(sync.resolve(event));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private boolean seen(String event) {
        return Files.exists(sync.resolve(event));
    }

    private boolean guest(Minecraft client, RemoteEditor editor) {
        switch (step) {
            case 0 -> {
                require(!editor.allowed("region.walls") && !editor.allowed("region.set"), "Guest can build");
                var request = shape(true);
                editor.send(Message.Op.PREVIEW, request.fields("minecraft:bricks"), PathPoints.encode(request.points()));
                next(4);
            }
            case 1 -> {
                require(!editor.hasDraft() && editor.status.contains("权限"), "Unauthorized preview " + editor.status);
                if (!seen("drawn")) return false;
                key(client, InputConstants.KEY_V, 'v', 0);
                editor.camera.projection(true, BOX);
                editor.camera.orient(180, 90, BOX, true);
                editor.camera.design.locked = true;
                editor.camera.design.layer = -61;
                editor.camera.slice(new FloorSlice(-61, -61));
                require(client.gameMode.startDestroyBlock(pos(CHANGE), Direction.UP), "Cannot change test cell");
                next(12);
            }
            case 2 -> {
                require(block(client, CHANGE).equals("minecraft:air"), "Guest block did not update");
                capture(client, "together");
                signal("changed");
                next(4);
            }
            case 3 -> {
                if (!seen("wall")) return false;
                require(block(client, A.offset(0, 3, 0)).equals("minecraft:bricks"), "Guest wall mismatch");
                require(block(client, CHANGE).equals("minecraft:air"), "Unexpected overwrite");
                signal("observed");
                next(3);
            }
            case 4 -> {
                if (!seen("undone")) return false;
                require(block(client, A.offset(0, 3, 0)).equals("minecraft:air"), "Undo not received");
                return true;
            }
            default -> throw new AssertionError(step);
        }
        return false;
    }

    @Override
    protected boolean advance(Minecraft client, RemoteEditor editor) {
        var camera = editor.camera;
        if (step == 0 && paired) {
            if (client.player.connection.getOnlinePlayers().size() != 2) return false;
            System.out.println("PAIR_JOIN " + client.player.getGameProfile().name()
                    + " id=" + client.player.getUUID() + " peers=2");
        }
        if (!owner) return guest(client, editor);
        switch (step) {
            case 0 -> {
                require(editor.construction && editor.allowed("region.walls") && editor.allowed("region.set"),
                        "Missing construction capabilities");
                client.player.connection.sendCommand("tp @s -2.5 -60 0.5");
                if (paired) client.player.connection.sendCommand("tp VoxitectGuest 2.5 -60 0.5");
                key(client, InputConstants.KEY_V, 'v', 0);
                next(15);
            }
            case 1 -> {
                require(camera.design.open, "Design shortcut");
                camera.design.locked = true;
                camera.design.layer = -61;
                camera.projection(true, BOX);
                camera.orient(180, 90, BOX, true);
                editor.select(A, BOX.max(), "box");
                next(6);
            }
            case 2 -> {
                require(BOX.equals(editor.box), "Selection");
                var edge = new Construction(true, Plane.Z, List.of(new Cell(-1, -63, 0), new Cell(1, -63, 0)),
                        1, 5, false, 0, Cap.SQUARE, false);
                editor.construct(edge, "minecraft:bricks");
                next(5);
            }
            case 3 -> {
                require(!editor.hasDraft() && editor.status.contains("范围"), "Out-of-world cap " + editor.status);
                require(block(client, CHANGE).equals("minecraft:stone"), "Rejected operation wrote blocks");
                editor.construct(shape(false), "minecraft:smooth_stone");
                next(7);
            }
            case 4 -> {
                require(editor.changes == 80 && editor.canConfirm(), "Floor " + editor.status);
                camera.slice(new FloorSlice(-61, -61));
                capture(client, "design-preview");
                if (paired) signal("drawn");
                else client.player.connection.sendCommand("setblock 0 -61 0 air");
                next(12);
            }
            case 5 -> {
                if (paired && !seen("changed")) return false;
                require(block(client, CHANGE).equals("minecraft:air"), "External block update");
                if (editor.conflicts.total() == 0) return false;
                require(editor.conflicts.points().equals(List.of(CHANGE)), "Wrong conflict marker");
                camera.orient(135, 35.26439f, BOX, true);
                next(6);
            }
            case 6 -> {
                require(editor.hasDraft() && BOX.equals(editor.box), "Draft lost when switching views");
                capture(client, "design-conflict");
                editor.confirm();
                next(6);
            }
            case 7 -> {
                require(!editor.hasDraft() && block(client, CHANGE).equals("minecraft:air")
                        && block(client, A).equals("minecraft:stone"), "Conflict was not atomic");
                camera.slice(new FloorSlice(-61, -57));
                editor.construct(shape(true), "minecraft:bricks");
                next(8);
            }
            case 8 -> {
                require(editor.changes == 128 && editor.canConfirm(), "Wall " + editor.status);
                editor.confirm();
                next(15);
            }
            case 9 -> {
                require(!editor.hasDraft() && block(client, A.offset(0, 4, 0)).equals("minecraft:bricks"), "Wall write");
                capture(client, "together");
                if (paired) signal("wall");
                next(5);
            }
            case 10 -> {
                if (paired && !seen("observed")) return false;
                editor.history(false);
                next(14);
            }
            case 11 -> {
                require(block(client, A.offset(0, 4, 0)).equals("minecraft:air")
                        && block(client, CHANGE).equals("minecraft:air"), "Independent undo failed");
                if (paired) signal("undone");
                System.out.println("DESIGN_REMOTE PASS prism=80 wall=128 conflict=1 cap=denied undo=128");
                return true;
            }
            default -> throw new AssertionError(step);
        }
        return false;
    }
}
