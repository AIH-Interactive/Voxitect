// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import top.aihmc.voxitect.world.ScatterCheck;
import top.aihmc.voxitect.world.ScatterOps;

import java.util.List;

public final class ScatterProbe {
    private static int selected;
    private static int removal;
    private static List<ScatterOps.Stamp> original;
    private static List<ScatterOps.Stamp> adjusted;

    private ScatterProbe() {}

    private static void check(boolean ok, Object message) {
        if (!ok) {
            throw new AssertionError("F11 " + message);
        }
    }

    public static void start(Minecraft client) {
        var editor = EditorProbe.state(client);
        check(editor.tool == EditorState.Tool.SCATTER, editor.tool);
        editor.overhead();
        var draft = editor.scatter;
        for (var model : ScatterCheck.models) {
            draft.add(model);
        }
        draft.weight(0, 3);
        draft.weight(1, 2);
        draft.seed = 42;
        draft.chance = ScatterCheck.draw() ? 100 : 72;
        draft.limit = 10;
        draft.gap = 2;
        draft.percent = 40;
        draft.lift = 2;
        draft.support = 6;
        if (!ScatterCheck.draw()) {
            draft.generate();
        }
    }

    private static Gizmo.Point project(Minecraft client, com.sk89q.worldedit.math.BlockVector3 position) {
        var camera = client.gameRenderer.getMainCamera();
        var p = Gizmo.projectPoint(WorldGuides.projection(new Matrix4f()),
                camera.getPosition(), 1280, 720, position);
        check(p != null && p.x() > 85 && p.x() < 980 && p.y() > 82 && p.y() < 640, "projection " + p);
        return p;
    }

    public static GizmoProbe.Gesture site(Minecraft client, int index) {
        var editor = EditorProbe.state(client);
        var p = project(client, ScatterCheck.sites.get(index));
        System.out.println("SCATTER_INPUT site=" + index + " x=" + p.x() + " y=" + p.y()
                + " focus=" + client.isWindowActive() + " previous=" + editor.hover
                + " stroke=" + editor.scatter.stroke.size() + " busy=" + editor.busy());
        return new GizmoProbe.Gesture("point", p.x(), p.y(), p.x(), p.y());
    }

    public static GizmoProbe.Gesture choose(Minecraft client) {
        var editor = EditorProbe.state(client);
        var draft = editor.scatter;
        original = List.copyOf(draft.stamps);
        check(editor.preview != null && draft.active == 0 && original.size() >= 4
                && original.stream().map(ScatterOps.Stamp::source).distinct().count() == 2, editor.status + original + " focus=" + client.isWindowActive()
                        + " hover=" + editor.hover + " stroke=" + draft.stroke.size());
        check(!ScatterCheck.draw() || original.size() == ScatterCheck.sites.size(), "missing stroke sites");
        for (int i = 1; i < original.size(); i++) {
            var stamp = original.get(i);
            var p = project(client, stamp.placement().target().withY(stamp.bounds().max().getY()));
            if (editor.gizmo.layout.pick(p) == null && p.y() < 495) {
                selected = i;
                return new GizmoProbe.Gesture("select", p.x(), p.y(), p.x(), p.y());
            }
        }
        throw new AssertionError("No visible stamp to select");
    }

    public static GizmoProbe.Gesture raise(Minecraft client) {
        var editor = EditorProbe.state(client);
        check(editor.scatter.active == selected, "wrong selection " + editor.scatter.active + " expected " + selected);
        var layout = editor.gizmo.layout;
        check(!layout.ring().isEmpty(), "missing rotation ring");
        var axis = layout.axes().get(1);
        var p = axis.end().minus(axis.direction().times(5));
        var end = p.plus(axis.offset(1));
        check(layout.pick(p) == Gizmo.Part.Y, "unexpected handle");
        return new GizmoProbe.Gesture("scatter-height", p.x(), p.y(), end.x(), end.y());
    }

    public static void moved(Minecraft client) {
        var editor = EditorProbe.state(client);
        var draft = editor.scatter;
        var previous = original.get(selected).placement();
        check(draft.current().placement().target().equals(previous.target().add(0, 1, 0)), "Y drag");
        check(editor.preview != null, editor.status);
        for (int i = 0; i < original.size(); i++) {
            check(i == selected || draft.stamps.get(i).equals(original.get(i)), "re-rolled " + i);
        }
        var current = draft.current().placement();
        draft.adjust(current.target(), current.turns(), true, false);
    }

    public static void remove(Minecraft client) {
        var draft = EditorProbe.state(client).scatter;
        check(draft.current().placement().mirrorX(), "mirror");
        adjusted = List.copyOf(draft.stamps);
        removal = -1;
        for (int i = 0; i < adjusted.size(); i++) {
            int source = adjusted.get(i).source();
            if (i != selected && adjusted.stream().filter(s -> s.source() == source).count() > 1) {
                removal = i;
                break;
            }
        }
        check(removal >= 0, "removal item");
        draft.active = removal;
        draft.remove();
    }

    public static List<ScatterOps.Stamp> verify(Minecraft client) {
        var draft = EditorProbe.state(client).scatter;
        check(draft.stamps.size() == adjusted.size() - 1, "remove");
        for (int i = 0; i < draft.stamps.size(); i++) {
            check(draft.stamps.get(i).equals(adjusted.get(i < removal ? i : i + 1)), "moved " + i);
        }
        System.out.println("SCATTER_EDIT PASS selected=" + selected + " removed=" + removal
                + " count=" + draft.stamps.size() + " " + EditorProbe.state(client).status);
        return List.copyOf(draft.stamps);
    }

    public static void committed(Minecraft client, boolean undone) {
        var editor = EditorProbe.state(client);
        check(editor.scatter.stamps.isEmpty() && editor.scatter.pool.size() == 2, editor.status);
        var last = editor.recent.getFirst();
        check(!last.partial() && last.name().equals(undone ? "撤销" : "蓝图散布"), last);
        System.out.println("SCATTER_COMMIT PASS " + editor.status);
    }
}
