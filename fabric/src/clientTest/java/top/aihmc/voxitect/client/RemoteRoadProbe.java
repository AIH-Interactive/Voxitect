// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Tool;

import java.util.List;

final class RemoteRoadProbe extends RemoteProbe {
    private Cell center;

    private Cell at(int x, int z) {
        return center.offset(x, 0, z);
    }

    private void point(Minecraft client, int x, int z) {
        var target = at(x, z);
        var camera = client.gameRenderer.getMainCamera();
        var eye = camera.position();
        var clip = camera.getViewRotationProjectionMatrix(new Matrix4f()).transform(new Vector4f(
                (float) (target.x() + 0.5 - eye.x), (float) (target.y() + 1 - eye.y),
                (float) (target.z() + 0.5 - eye.z), 1));
        var window = client.getWindow();
        move(client, new GizmoProjection.Point((1 + clip.x / clip.w) * window.getGuiScaledWidth(),
                (1 - clip.y / clip.w) * window.getGuiScaledHeight()));
    }

    @Override
    protected boolean advance(Minecraft client, RemoteEditor editor) {
        var tools = editor.tools;
        switch (step) {
            case 0 -> {
                var p = client.player.blockPosition();
                center = new Cell(p.getX(), p.getY() - 1, p.getZ());
                editor.camera.overhead(client.player.position(), 36);
                tools.choose(Tool.ROAD);
                tools.bezier = false;
                tools.points.addAll(List.of(at(-15, -8), at(-15, 7)));
                tools.submit();
                next(6);
            }
            case 1 -> {
                require(editor.changes == 144, editor.status);
                editor.confirm();
                next(10);
            }
            case 2 -> {
                for (int z = -8; z < 8; z++) {
                    for (int x = -4; x <= 4; x++) {
                        String expected = x == 0 ? "white_concrete" : "gray_concrete";
                        require(block(client, at(-15 + x, z)).equals("minecraft:" + expected), x + ", " + z);
                    }
                }
                editor.select(at(-19, -8), at(-11, 7), "box");
                next(2);
            }
            case 3 -> {
                editor.copy();
                next(3);
            }
            case 4 -> {
                tools.choose(Tool.SWEEP);
                tools.bezier = true;
                tools.onFace = false;
                tools.points.addAll(List.of(at(-4, -12), at(-4, 2), at(3, 9), at(15, 9)));
                tools.submit();
                next(8);
            }
            case 5 -> {
                require(editor.changes > 180 && editor.preview.equals("SWEEP"), editor.status);
                capture(client, "bezierpreview");
                next(3);
            }
            case 6 -> {
                editor.confirm();
                next(10);
            }
            case 7 -> {
                require(block(client, at(-4, -12)).equals("minecraft:white_concrete"), "Missing road start");
                require(block(client, at(15, 9)).equals("minecraft:white_concrete"), "Missing road end");
                capture(client, "bezier");
                next(3);
            }
            case 8 -> {
                editor.history(false);
                next(10);
            }
            case 9 -> {
                require(block(client, at(-4, -12)).equals("minecraft:stone"), "Bezier undo");
                editor.select(at(-19, -8), at(-11, -6), "box");
                next(4);
            }
            case 10 -> {
                require(editor.volume == 27, editor.status);
                editor.copy();
                next(4);
            }
            case 11 -> {
                tools.freehand = true;
                tools.onFace = false;
                point(client, -5, -10);
                next(3);
            }
            case 12 -> {
                button(client, true);
                next(3);
            }
            case 13 -> {
                require(tools.collecting(), "Freehand press failed");
                point(client, -3, -5);
                next(3);
            }
            case 14 -> {
                point(client, 2, -1);
                next(3);
            }
            case 15 -> {
                point(client, 7, 2);
                next(3);
            }
            case 16 -> {
                point(client, 10, 10);
                next(3);
            }
            case 17 -> {
                button(client, false);
                next(6);
            }
            case 18 -> {
                require(editor.changes > 150, "Freehand sweep: " + editor.status);
                capture(client, "freehandpreview");
                next(3);
            }
            case 19 -> {
                key(client, InputConstants.KEY_RETURN, 13, 0);
                next(10);
            }
            case 20 -> {
                require(block(client, at(-5, -10)).equals("minecraft:white_concrete"), "Missing stroke start");
                require(block(client, at(10, 10)).equals("minecraft:white_concrete"), "Missing stroke end");
                capture(client, "freehand");
                next(3);
            }
            case 21 -> {
                editor.history(false);
                next(8);
            }
            case 22 -> {
                require(block(client, at(10, 10)).equals("minecraft:stone"), "Freehand undo failed");
                tools.choose(Tool.DRAW);
                editor.block = "minecraft:red_concrete";
                tools.points.addAll(List.of(at(-6, 0), at(6, 0)));
                tools.submit();
                next(3);
            }
            case 23 -> {
                require(editor.cursor == 1 && editor.changes == 13, editor.status);
                editor.block = "minecraft:blue_concrete";
                tools.points.addAll(List.of(at(0, -6), at(0, 6)));
                tools.submit();
                next(4);
            }
            case 24 -> {
                require(editor.cursor == 2 && editor.changes == 25, editor.status);
                key(client, InputConstants.KEY_Z, 'z', InputConstants.MOD_CONTROL);
                next(4);
            }
            case 25 -> {
                require(editor.cursor == 1 && "minecraft:red_concrete".equals(editor.samples.get(center)), editor.status);
                key(client, InputConstants.KEY_Y, 'y', InputConstants.MOD_CONTROL);
                next(4);
            }
            case 26 -> {
                require(editor.cursor == 2 && "minecraft:blue_concrete".equals(editor.samples.get(center)), editor.status);
                editor.confirm();
                next(8);
            }
            case 27 -> {
                require(block(client, center).equals("minecraft:blue_concrete"), "Stroke commit failed");
                editor.history(false);
                next(8);
            }
            case 28 -> {
                require(block(client, center).equals("minecraft:stone"), "Underlying stroke not restored");
                tools.choose(Tool.RAISE);
                tools.points.add(center);
                tools.height = 2;
                tools.submit();
                next(3);
            }
            case 29 -> {
                require(editor.changes == 26, "Terrain preview: " + editor.status);
                editor.confirm();
                next(8);
            }
            case 30 -> {
                require(block(client, center.offset(1, 2, 0)).equals("minecraft:stone"), "Terrain change not visible");
                editor.history(false);
                next(8);
            }
            case 31 -> {
                require(block(client, center.offset(1, 2, 0)).equals("minecraft:air"), "Terrain undo not visible");
                System.out.println("REMOTE_ROADS PASS 9x16 Bezier, 9x3 freehand, layered strokes, height brush");
                return true;
            }
            default -> throw new AssertionError(step);
        }
        return false;
    }
}
