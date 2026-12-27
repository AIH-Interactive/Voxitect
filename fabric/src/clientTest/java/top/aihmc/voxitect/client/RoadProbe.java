// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import top.aihmc.voxitect.world.Edits;
import top.aihmc.voxitect.world.PathCurve;
import top.aihmc.voxitect.world.RoadCheck;

import java.util.List;

public final class RoadProbe {
    private static final List<BlockVector3> BEZIER = List.of(
            BlockVector3.ZERO, BlockVector3.at(0, 0, 11), BlockVector3.at(14, 0, 15), BlockVector3.at(14, 0, 26));
    private static final List<BlockVector3> DRAW = List.of(BlockVector3.ZERO, BlockVector3.at(0, 0, 5),
            BlockVector3.at(3, 0, 10), BlockVector3.at(9, 0, 15), BlockVector3.at(14, 0, 20), BlockVector3.at(14, 0, 26));
    private static BlockVector3 before;
    private static BlockVector3 expected;
    private static Gizmo.Layout pressedFrame;
    private static PathDraft.Saved original;

    private RoadProbe() {}

    private static void check(boolean condition, Object message) {
        if (!condition) {
            throw new AssertionError("F10 " + message);
        }
    }

    public static void start(Minecraft client) {
        var editor = EditorProbe.state(client);
        check(editor.tool == EditorState.Tool.PATH, editor.tool);
        editor.overhead();
        editor.library.choose(RoadCheck.model.revision().entry());
        editor.path.hand(RoadCheck.hand());
        editor.path.useSelected();
    }

    public static int count() {
        return RoadCheck.hand() ? DRAW.size() : BEZIER.size();
    }

    public static GizmoProbe.Gesture point(Minecraft client, int i) {
        var editor = EditorProbe.state(client);
        check(editor.path.profile != null, editor.status);
        var camera = client.gameRenderer.getMainCamera();
        var node = RoadCheck.start.add((RoadCheck.hand() ? DRAW : BEZIER).get(i));
        var p = Gizmo.projectPoint(camera.getViewRotationProjectionMatrix(new Matrix4f()),
                camera.position(), 1280, 720, node);
        check(p != null && p.x() > 75 && p.x() < 1000 && p.y() > 80 && p.y() < 640, p);
        return new GizmoProbe.Gesture("path-" + i, p.x(), p.y(), p.x(), p.y());
    }

    public static GizmoProbe.Gesture gesture(Minecraft client, int step) {
        var editor = EditorProbe.state(client);
        var path = editor.path;
        check(editor.preview != null && path.nodes.size() == count(), "nodes " + path.nodes + " " + editor.status);
        check(path.active == count() - 1 && path.local == (step == 0), "wrong active point or basis");
        var layout = editor.gizmo.layout;
        check(layout != null && layout.ring().isEmpty(), "path handles missing");
        var part = step == 0 ? Gizmo.Part.Z : Gizmo.Part.Y;
        var axis = layout.axes().get(part.axis);
        var start = axis.end().minus(axis.direction().times(5));
        check(layout.pick(start) == part, "axis overlap");
        int cells = step == 0 ? 2 : step == 1 ? -2 : 3;
        var delta = step == 0 ? PathCurve.local(path.nodes, path.active, false, path.guide)
                .forward().multiply(cells).round().toBlockPoint() : Gizmo.vector(part.axis, cells);
        before = path.current().position();
        expected = before.add(delta);
        var end = start.plus(axis.offset(cells));
        return new GizmoProbe.Gesture(step == 0 ? "tangent" : "height-" + step, start.x(), start.y(), end.x(), end.y());
    }

    public static void local(Minecraft client, boolean local) {
        EditorProbe.state(client).path.local = local;
    }

    public static boolean captured(Minecraft client) {
        var gizmo = EditorProbe.state(client).gizmo;
        if (!gizmo.dragging()) {
            return false;
        }
        pressedFrame = gizmo.layout;
        return true;
    }

    public static boolean held(Minecraft client) {
        var editor = EditorProbe.state(client);
        // Minecraft drains up to ten client ticks before dispatching mouse movement and drawing.
        // The projected layout is rebuilt by the viewport on each rendered frame.
        if (editor.gizmo.layout == pressedFrame) {
            return false;
        }
        check(editor.gizmo.dragging() && !editor.canConfirm(), "lost capture");
        check(editor.path.current().position().equals(expected), "drag " + editor.path.current() + " expected " + expected
                + " active=" + client.isWindowActive() + " status=" + editor.status);
        return true;
    }

    public static void dropped(Minecraft client, int step) {
        var editor = EditorProbe.state(client);
        var path = editor.path;
        check(!editor.gizmo.dragging() && editor.preview != null, editor.status);
        check(path.current().position().equals(step == 1 ? before : expected), "after drag " + path.current());
        System.out.println("PATH_GIZMO PASS step=" + step + " " + path.current().position() + " " + editor.status);
    }

    public static List<PathCurve.Node> remember(Minecraft client) {
        var editor = EditorProbe.state(client);
        original = editor.path.snapshot();
        check(editor.preview != null && editor.preview.changes() > 0 && editor.canConfirm(), editor.status);
        return original.request().nodes();
    }

    public static void committed(Minecraft client) {
        var editor = EditorProbe.state(client);
        check(editor.path.nodes.isEmpty() && original.equals(editor.path.saved), editor.status);
        check(editor.preview == null && !editor.recent.getFirst().partial(), "commit");
        System.out.println("PATH_COMMIT PASS " + editor.status);
    }

    public static void restore(Minecraft client) {
        var editor = EditorProbe.state(client);
        check(editor.recent.getFirst().name().equals("撤销"), editor.status);
        editor.path.restore();
    }

    public static void verify(Minecraft client, Edits.Preview first) {
        var editor = EditorProbe.state(client);
        check(original.equals(editor.path.snapshot()), "lost nodes or settings");
        check(editor.preview != null && editor.preview.id() != first.id()
                && editor.preview.samples().equals(first.samples()), "different restored road");
        check(editor.gizmo.layout != null && editor.canConfirm(), "restored handles");
        System.out.println("PATH_RESTORE PASS nodes=" + editor.path.nodes.size() + " " + editor.status);
    }
}
