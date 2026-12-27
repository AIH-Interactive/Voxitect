// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import top.aihmc.voxitect.world.Box;

public final class GizmoProbe {
    public record Gesture(String name, float x, float y, float endX, float endY) {}

    private static Box original;
    private static BlockVector3 target;

    private GizmoProbe() {}

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }

    public static void start(Minecraft client, boolean oblique) {
        var editor = EditorProbe.state(client);
        original = editor.frame();
        target = original.min().add(8, 1, 8);
        editor.overhead();
        if (oblique) {
            editor.camera.pan(new Vec3(0, -5, 15));
            editor.camera.look(0, -276);
        }
    }

    public static Gesture gesture(Minecraft client, int step) {
        var editor = EditorProbe.state(client);
        var layout = editor.gizmo.layout;
        var part = switch (step) {
            case 0, 5 -> Gizmo.Part.X;
            case 1, 3 -> Gizmo.Part.Y;
            case 2 -> Gizmo.Part.HIGH_Z;
            case 4, 6 -> Gizmo.Part.TURN;
            default -> throw new AssertionError(step);
        };
        check(layout != null, "Missing gizmo " + step + " " + editor.status);
        if (part == Gizmo.Part.TURN) {
            check(!layout.ring().isEmpty(), "Missing ring");
            for (int i = 2; i < 16; i++) {
                var from = layout.ring().get(i);
                var to = layout.ring().get(i + 16);
                if (layout.pick(from) == part) {
                    return new Gesture("turn-" + step, from.x(), from.y(), to.x(), to.y());
                }
            }
            throw new AssertionError("Unpickable ring");
        }
        var axis = layout.axes().get(part.axis);
        var start = part.side == 0 ? axis.end().minus(axis.direction().times(5))
                : layout.grips().stream().filter(g -> g.part() == part).findFirst().orElseThrow().point();
        check(layout.pick(start) == part, "Handle overlap " + step);
        int cells = step == 2 ? -3 : step == 1 ? 3 : 2;
        var end = start.plus(axis.offset(cells));
        return new Gesture("axis-" + step, start.x(), start.y(), end.x(), end.y());
    }

    public static void inspect(Minecraft client, int step) {
        var editor = EditorProbe.state(client);
        System.out.println("GIZMO_INPUT step=" + step + " focus=" + client.isWindowActive()
                + " mouse=" + client.mouseHandler.xpos() + "," + client.mouseHandler.ypos()
                + " hover=" + editor.gizmo.hover + " busy=" + editor.busy());
    }

    public static void held(Minecraft client, int step) {
        var editor = EditorProbe.state(client);
        check(editor.gizmo.dragging() && !editor.canConfirm(), "Pointer capture or confirm failed at " + step
                + " focus=" + client.isWindowActive() + " hover=" + editor.gizmo.hover + " busy=" + editor.busy());
        if (step == 1) {
            check(editor.frame().equals(original.shift(BlockVector3.at(2, 3, 0))), "Height drag " + editor.frame());
        }
    }

    public static void verify(Minecraft client, int step) {
        var editor = EditorProbe.state(client);
        check(!editor.gizmo.dragging(), "Stuck grab");
        var shifted = original.shift(BlockVector3.at(2, 0, 0));
        switch (step) {
            case 0, 1 -> check(editor.frame().equals(shifted) && editor.selection.bounds().equals(original),
                    "Move or cancel " + editor.frame());
            case 2 -> check(editor.frame().equals(Gizmo.resize(shifted, Gizmo.Part.HIGH_Z, -3)), "Resize");
            case 3, 4 -> check(editor.clip.landing.equals(target.add(0, 2, 0)) && editor.clip.turns == step - 3
                    && editor.preview != null, "Clipboard " + editor.status
                            + " landing=" + editor.clip.landing + " turns=" + editor.clip.turns);
            case 5, 6 -> check(editor.file.landing.equals(target) && editor.file.turns == step - 5
                    && editor.preview != null, "File " + editor.status);
            default -> throw new AssertionError(step);
        }
        System.out.println("GIZMO_STEP " + step + " " + editor.status);
    }

    public static void clipboard(Minecraft client) {
        var editor = EditorProbe.state(client);
        check(editor.selection.bounds().size().equals(BlockVector3.at(17, 1, 14)), "Selection not committed");
        check(editor.clip.info != null, "Clipboard not found");
        editor.clip.ignoreAir = true;
        editor.clip.landing = target;
        editor.clip.preview();
    }

    public static void file(Minecraft client) {
        var editor = EditorProbe.state(client);
        editor.library.choose(editor.library.files("").get(0));
        editor.file.start();
        editor.file.landing = target.add(-2, 0, 0);
        editor.file.mirrorX = true;
        editor.file.preview();
    }
}
