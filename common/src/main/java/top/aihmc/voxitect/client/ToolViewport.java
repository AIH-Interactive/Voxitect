// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.ImGuiIO;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import top.aihmc.voxitect.api.tool.SelectionSnapshot.Bounds;
import top.aihmc.voxitect.api.tool.SelectionSnapshot.Point;
import top.aihmc.voxitect.api.tool.ToolPreview;
import top.aihmc.voxitect.api.tool.ToolSpec.Capability;
import top.aihmc.voxitect.protocol.Cell;

import java.util.ArrayList;
import java.util.List;

/** Reuse camera capture and axis projection without ever passing a world or an ImGui object to a tool. */
final class ToolViewport extends EditorViewport implements ToolPreview {
    private final EditorCamera camera;
    private final ToolPalette palette;
    private final List<ToolHandle> handles = new ArrayList<>();
    private final Matrix4f matrix = new Matrix4f();
    private Vec3 eye;
    private float width, height;
    private ViewRay.Hit hit;
    private int selected = -1;
    private Drag drag;

    private record Drag(ToolHandle handle, GizmoProjection.Point start, GizmoProjection.Axis axis) {}

    ToolViewport(EditorCamera camera, ToolPalette palette) {
        super(camera);
        this.camera = camera;
        this.palette = palette;
    }

    @Override void clearHover() { hit = null; }
    @Override void cancelGesture() { drag = null; }
    @Override void release() {}
    @Override boolean hand() { return false; }
    @Override void move(Minecraft client, ViewRay sight) {}
    @Override void guides(Minecraft client, ImGuiIO io) {}

    @Override
    Vec3 pick(Minecraft client, ViewRay sight, ImGuiIO io) {
        hit = sight.pick(client, camera.design, false);
        return hit == null ? sight.origin().add(sight.direction().scale(12)) : hit.position();
    }

    @Override
    boolean press(ViewRay sight, ImGuiIO io) {
        if (hit != null && !palette.pending()) {
            palette.changed();
            palette.draft.pick(EditorSession.point(hit.block()), EditorSession.point(hit.face()));
        }
        return false;
    }

    @Override
    boolean gizmo(Minecraft client, ImGuiIO io, float x, float y, boolean canStart) {
        if (!palette.selected.spec().capabilities().contains(Capability.PREVIEW)) return false;
        handles.clear();
        WorldGuides.projection(matrix);
        eye = ViewRay.eye(client);
        width = io.getDisplaySizeX();
        height = io.getDisplaySizeY();
        palette.hint = "";
        palette.draft.preview(this);
        if (handles.isEmpty() || palette.pending()) {
            drag = null;
            return false;
        }
        var mouse = new GizmoProjection.Point(x, y);
        var current = handles.stream().filter(h -> h.index() == selected).findFirst().orElse(handles.get(0));
        var layout = GizmoProjection.layout(matrix, eye, width, height, center(current.block()), null, false, null);
        var hot = canStart && layout != null ? layout.pick(mouse) : null;
        boolean clicked = canStart && ImGui.isMouseClicked(0);
        if (clicked && drag == null) {
            var picked = ToolHandle.nearest(handles, mouse);
            if (picked != null) {
                selected = picked.index();
                return true;
            }
            if (hot != null) drag = new Drag(current, mouse, layout.axes().get(hot.axis));
        }
        var focus = drag == null ? hot : drag.axis.part();
        GizmoOverlay.draw(layout, focus, drag != null, false, focus == null ? "" : focus.label());
        if (drag == null) return false;
        int steps = Math.max(-256, Math.min(256, drag.axis.motion(mouse.minus(drag.start))));
        var point = drag.handle.offset(focus.axis, steps);
        if (point.y() >= client.level.getMinBuildHeight() && point.y() < client.level.getMaxBuildHeight()
                && Math.abs((long) point.x()) < 30_000_000 && Math.abs((long) point.z()) < 30_000_000
                && !point.equals(current.block())) {
            palette.changed();
            palette.draft.moveHandle(drag.handle.index(), point);
        }
        if (!ImGui.isMouseDown(0)) drag = null;
        return true;
    }

    private static Vec3 center(Point p) {
        return new Vec3(p.x() + 0.5, p.y() + 0.5, p.z() + 0.5);
    }

    private GizmoProjection.Point project(Point p) {
        return RemoteSceneGuides.projectPoint(matrix, eye, width, height, new Cell(p.x(), p.y(), p.z()));
    }

    @Override public boolean confirmed() { return palette.document != null && palette.document.confirmed; }
    @Override public void hint(String text) { palette.hint = text; }

    @Override
    public void line(Point start, Point end, int color) {
        camera.guides.line(center(start), center(end), color, 2);
    }

    @Override
    public void box(Bounds bounds, int outline, int fill) {
        var a = bounds.min();
        var b = bounds.end();
        camera.guides.overlay(new AABB(a.x(), a.y(), a.z(), b.x(), b.y(), b.z()),
                WorldGuides.Style.strokeAndFill(outline, 2, fill));
    }

    @Override
    public void marker(Point p, int color) {
        if (FloorSlice.visible(p.y())) camera.guides.point(center(p), color, 7);
    }

    @Override
    public void label(Point p, String text, int color) {
        var pos = project(p);
        if (pos == null) return;
        var draw = ImGui.getBackgroundDrawList();
        draw.addText(pos.x() + 8, pos.y() - 19, 0xDD000000, text);
        draw.addText(pos.x() + 7, pos.y() - 20, RemoteSceneOverlay.argbToImGui(color), text);
    }

    @Override
    public void handle(int index, Point p) {
        var screen = project(p);
        if (screen == null) return;
        handles.add(new ToolHandle(index, p, screen));
        ImGui.getBackgroundDrawList().addCircleFilled(screen.x(), screen.y(), 5,
                selected == index ? 0xFFFFFFFF : 0xFF46D5FE);
    }
}
