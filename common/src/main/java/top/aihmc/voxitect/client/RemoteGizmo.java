// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import top.aihmc.voxitect.protocol.Cell;

import java.util.List;

/** Drag locally at frame rate. Send just the integral transform on release. */
final class RemoteGizmo extends GizmoProjection {
    Layout layout;
    Part hot;
    Part active;
    private Point start;
    private Axis axis;
    private Cell.Bounds base;
    private Cell pointBase;
    private int pointIndex = -1;

    void cancel() {
        active = hot = null;
        base = null;
        pointBase = null;
        pointIndex = -1;
        layout = null;
    }

    private static Cell.Bounds transform(Cell.Bounds box, Part part, int amount) {
        int size = switch (part.axis) {
            case 0 -> box.width();
            case 1 -> box.height();
            default -> box.length();
        };
        amount = Mth.clamp(amount, -256, 256);
        if (part.side < 0) amount = Math.min(size - 1, amount);
        if (part.side > 0) amount = Math.max(1 - size, amount);
        int dx = part.axis == 0 ? amount : 0;
        int dy = part.axis == 1 ? amount : 0;
        int dz = part.axis == 2 ? amount : 0;
        var a = part.side <= 0 ? box.min().offset(dx, dy, dz) : box.min();
        var b = part.side >= 0 ? box.max().offset(dx, dy, dz) : box.max();
        return a.to(b);
    }

    boolean update(RemoteEditor editor, Camera camera, float width, float height, Point mouse,
                   boolean canStart, boolean pressed, boolean down) {
        int index = editor.tools.activePoint();
        if (index >= 0 && !editor.busy) {
            return updatePoint(editor, camera, width, height, index, mouse, canStart, pressed, down);
        }
        if (pointBase != null) cancel();
        boolean move = editor.allowed("selection.shift");
        boolean resize = editor.allowed("selection.expand") || editor.allowed("selection.contract");
        boolean selection = editor.palette.selected() == EditorTool.SHIFT
                || editor.palette.operationActive() && editor.tools.standardBox();
        if (editor.box == null || !selection || editor.composite || editor.hasDraft() || !move && !resize) {
            cancel();
            return false;
        }
        var display = active == null || editor.dragging == null ? editor.box : editor.dragging;
        var dimensions = new Vec3(display.width(), display.height(), display.length());
        var pivot = new Vec3(display.min().x(), display.min().y(), display.min().z()).add(dimensions.scale(0.5));
        var projected = layout(WorldGuides.projection(new Matrix4f()), camera.getPosition(),
                width, height, pivot, resize ? dimensions : null, false, null);
        layout = projected == null || move ? projected
                : new Layout(projected.center(), List.of(), projected.grips(), List.of());
        hot = layout == null || !canStart || editor.busy ? null : layout.pick(mouse);
        if (active == null && pressed && hot != null) {
            active = hot;
            start = mouse;
            axis = projected.axes().get(active.axis);
            base = editor.box;
        }
        if (active == null) return false;
        int amount = axis.motion(mouse.minus(start));
        String node = active.side * amount > 0 ? "selection.expand" : "selection.contract";
        if (active.side != 0 && !editor.allowed(node)) amount = 0;
        try {
            editor.dragging = transform(base, active, amount);
        } catch (IllegalArgumentException outside) {
            editor.dragging = null;
            editor.status = outside.getMessage();
            cancel();
            return true;
        }
        if (!down) {
            var next = editor.dragging;
            if (!base.equals(next)) editor.select(next.min(), next.max(), active.side == 0 ? "shift" : "resize");
            editor.dragging = null;
            cancel();
        }
        return true;
    }

    private boolean updatePoint(RemoteEditor editor, Camera camera, float width, float height, int index,
                                Point mouse, boolean canStart, boolean pressed, boolean down) {
        var tools = editor.tools;
        if (active != null && pointIndex != index) cancel();
        var point = tools.points.get(index);
        var pivot = new Vec3(point.x() + 0.5, point.y() + 0.5, point.z() + 0.5);
        var projection = WorldGuides.projection(new Matrix4f());
        var origin = camera.getPosition();
        layout = layout(projection, origin, width, height, pivot, null, false, null);
        hot = layout == null || !canStart ? null : layout.pick(mouse);
        if (active == null && canStart && pressed) {
            if (hot == null) {
                int hit = -1;
                float distance = 10f;
                for (int i = 0; i < tools.points.size(); i++) {
                    var screen = RemoteSceneGuides.projectPoint(projection, origin, width, height, tools.points.get(i));
                    if (screen == null) continue;
                    float delta = screen.minus(mouse).length();
                    if (delta < distance) {
                        hit = i;
                        distance = delta;
                    }
                }
                if (hit < 0) return false;
                tools.selectPoint(hit);
                return true;
            }
            active = hot;
            pointBase = point;
            pointIndex = index;
            start = mouse;
            axis = layout.axes().get(active.axis);
        }
        if (active == null) return false;
        int amount = Math.max(-256, Math.min(256, axis.motion(mouse.minus(start))));
        try {
            var next = pointBase.offset(active.axis == 0 ? amount : 0, active.axis == 1 ? amount : 0,
                    active.axis == 2 ? amount : 0);
            tools.points.set(index, next);
        } catch (IllegalArgumentException outside) {
            editor.status = outside.getMessage();
        }
        if (!down) cancel();
        return true;
    }
}
