// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiHoveredFlags;
import imgui.flag.ImGuiPopupFlags;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import top.aihmc.voxitect.protocol.Construction.Plane;
import top.aihmc.voxitect.protocol.Tool;
import top.aihmc.voxitect.protocol.Cell;

/** Remote viewport picking, camera navigation, gizmo integration, and 3D guides. */
final class RemoteViewport {
    private enum Drag { NONE, LOOK, PAN, TOOL }

    private Drag drag = Drag.NONE;
    private int button;
    private double panDepth;
    private Cell pressCell;
    private Cell lastCell;
    private Cell hoverFace;
    private boolean dragged;

    private static AABB bounds(Cell a, Cell b) {
        return new AABB(
                Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.min(a.z(), b.z()),
                Math.max(a.x(), b.x()) + 1.0, Math.max(a.y(), b.y()) + 1.0, Math.max(a.z(), b.z()) + 1.0);
    }

    private static AABB bounds(Cell.Bounds box) {
        return bounds(box.min(), box.max());
    }

    private static Vec3 center(Cell cell) {
        return new Vec3(cell.x() + 0.5, cell.y() + 0.5, cell.z() + 0.5);
    }

    private Vec3 pick(Minecraft client, RemoteEditor editor, ViewRay sight, boolean sample) {
        var design = editor.camera.design;
        var tool = editor.tools.tool;
        boolean real = sample || !design.drawing() && (tool == Tool.WAND || tool == Tool.FLOOD);
        var hit = sight.pick(client, design, real);
        if (hit == null) return sight.origin().add(sight.direction().scale(12));
        if (!design.drawing() && !sample && hit.planar() && design.plane != Plane.Y
                && (tool == Tool.LASSO || tool == Tool.POLYGON)) {
            design.reject("选区多边形仅支持 XZ 面，立面请用轮廓拉伸");
        } else {
            editor.hover = hit.block();
            hoverFace = hit.planar() ? null : hit.face();
        }
        return hit.position();
    }

    private Vec3 projected(Vec3 ray, Vec3 normal) {
        return ray.scale(panDepth / Math.max(0.01, ray.dot(normal)));
    }

    void frame(Minecraft client, RemoteEditor editor, ImGuiIO io) {
        if (editor.library.visible) {
            drag = Drag.NONE;
            resetToolDrag(editor);
            editor.gizmo.cancel();
            if (editor.tools.collecting()) {
                editor.tools.reset();
            }
            editor.hover = null;
            hoverFace = null;
            return;
        }
        boolean overUi = ImGui.isWindowHovered(ImGuiHoveredFlags.AnyWindow)
                || ImGui.isAnyItemActive()
                || ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopup)
                || io.getWantCaptureMouse();
        boolean active = client.isWindowActive() && client.player != null && client.level != null;
        float x = io.getMousePosX();
        float y = io.getMousePosY();
        boolean inside = x >= 0 && y >= 0 && x < io.getDisplaySizeX() && y < io.getDisplaySizeY();
        editor.hover = null;
        hoverFace = null;

        if (!active || (drag != Drag.NONE && !ImGui.isMouseDown(button))) {
            if (active && drag == Drag.TOOL) {
                if (editor.tools.standardBox()) {
                    onToolRelease(editor);
                } else {
                    editor.tools.release();
                }
            } else if (drag == Drag.TOOL) {
                resetToolDrag(editor);
                if (editor.tools.collecting()) {
                    editor.tools.reset();
                }
            }
            drag = Drag.NONE;
        }
        if (!active) {
            editor.gizmo.cancel();
            if (editor.tools.collecting()) {
                editor.tools.reset();
            }
        }

        boolean captured = active && editor.gizmo.update(
                editor,
                client.gameRenderer.getMainCamera(),
                io.getDisplaySizeX(),
                io.getDisplaySizeY(),
                new GizmoProjection.Point(x, y),
                inside && !overUi && !editor.camera.design.drawing() && drag == Drag.NONE,
                ImGui.isMouseClicked(0),
                ImGui.isMouseDown(0));

        if (active && inside && !overUi && !captured) {
            ViewRay sight = ViewRay.at(client, io, x, y);
            Vec3 ray = sight.direction();
            Vec3 focus = pick(client, editor, sight, io.getKeyAlt());

            if (drag == Drag.NONE && io.getMouseWheel() != 0) {
                editor.camera.zoom(focus, io.getMouseWheel());
            }

            if (drag == Drag.NONE && (ImGui.isMouseClicked(0) || ImGui.isMouseClicked(1) || ImGui.isMouseClicked(2))) {
                button = ImGui.isMouseClicked(2) ? 2 : ImGui.isMouseClicked(1) ? 1 : 0;
                if (button == 2) {
                    drag = Drag.PAN;
                    Vec3 forward = ViewRay.at(client, io, io.getDisplaySizeX() / 2, io.getDisplaySizeY() / 2).direction();
                    panDepth = focus.subtract(client.gameRenderer.getMainCamera().position()).dot(forward);
                } else if (button == 1) {
                    drag = Drag.LOOK;
                } else if (io.getKeyAlt()) {
                    editor.sample(editor.hover, io.getKeyShift());
                } else if (editor.camera.design.drawing()) {
                    if (!editor.busy && !editor.hasDraft()) editor.camera.design.point(editor.hover);
                } else if (editor.tools.standardBox()
                        ? onToolPress(editor, editor.hover)
                        : editor.tools.press(editor.hover, hoverFace)) {
                    drag = Drag.TOOL;
                }
            }

            if (drag == Drag.PAN && !ImGui.isMouseClicked(button)) {
                Vec3 forward = ViewRay.at(client, io, io.getDisplaySizeX() / 2, io.getDisplaySizeY() / 2).direction();
                var last = ViewRay.at(client, io, x - io.getMouseDeltaX(), y - io.getMouseDeltaY());
                editor.camera.pan(editor.camera.orthographic ? last.origin().subtract(sight.origin())
                        : projected(last.direction(), forward).subtract(projected(ray, forward)));
            }
        }

        if (drag == Drag.LOOK && active && !ImGui.isMouseClicked(button)) {
            editor.camera.look(io.getMouseDeltaX(), io.getMouseDeltaY());
        } else if (drag == Drag.TOOL && active && editor.hover != null) {
            if (editor.tools.standardBox()) {
                onToolMove(editor, editor.hover);
            } else if (editor.tools.collectStroke() && editor.tools.collecting()) {
                editor.tools.point(editor.hover, hoverFace);
            }
        }

        drawGuides(editor);
    }

    private boolean onToolPress(RemoteEditor editor, Cell point) {
        if (point == null || editor.busy || editor.hasDraft() || !editor.allowed("selection.pos")) {
            return false;
        }
        pressCell = point;
        lastCell = point;
        dragged = false;
        Cell origin = editor.anchor != null ? editor.anchor : point;
        editor.dragging = origin.to(point);
        return true;
    }

    private void onToolMove(RemoteEditor editor, Cell point) {
        if (pressCell == null || point.equals(lastCell)) {
            return;
        }
        lastCell = point;
        dragged = true;
        Cell origin = editor.anchor != null ? editor.anchor : pressCell;
        editor.dragging = origin.to(point);
    }

    private void onToolRelease(RemoteEditor editor) {
        Cell start = pressCell;
        Cell end = lastCell != null ? lastCell : start;
        boolean wasDragged = dragged;
        resetToolDrag(editor);
        if (start == null || editor.busy || editor.hasDraft() || !editor.allowed("selection.pos")) {
            return;
        }
        if (wasDragged) {
            Cell origin = editor.anchor != null ? editor.anchor : start;
            editor.anchor = null;
            editor.select(origin, end, "box");
        } else if (editor.anchor == null) {
            editor.anchor = start;
            editor.status = "已标记角点 1，点击或拖动确定角点 2";
        } else {
            Cell origin = editor.anchor;
            editor.anchor = null;
            editor.select(origin, start, "box");
        }
    }

    private void resetToolDrag(RemoteEditor editor) {
        pressCell = null;
        lastCell = null;
        dragged = false;
        editor.dragging = null;
    }

    private static void drawGuides(RemoteEditor editor) {
        if (editor.hover != null) {
            Gizmos.cuboid(bounds(editor.hover, editor.hover).inflate(0.003), GizmoStyle.stroke(0xFFFFFFFF, 1.5f));
        }

        if (!editor.members.isEmpty()) {
            int shown = 0;
            for (Cell member : editor.members) {
                if (!FloorSlice.visible(member.y())) continue;
                if (shown++ >= 2048) {
                    break;
                }
                Gizmos.cuboid(bounds(member, member).inflate(0.002),
                        GizmoStyle.strokeAndFill(0xFF38BDF8, 1, 0x2038BDF8)).setAlwaysOnTop();
            }
        }

        if (!editor.tools.points.isEmpty()) {
            Cell last = null;
            for (Cell p : editor.tools.points) {
                if (!FloorSlice.visible(p.y())) {
                    last = null;
                    continue;
                }
                if (last != null) {
                    Gizmos.line(center(last), center(p), 0xFFFFD78A, 2).setAlwaysOnTop();
                }
                Gizmos.point(center(p), 0xFFFFD78A, 6).setAlwaysOnTop();
                last = p;
            }
        }

        Cell.Bounds display = editor.dragging != null ? editor.dragging : editor.box;
        var selection = display == null ? null : FloorSlice.clip(bounds(display));
        if (selection != null) {
            boolean draft = editor.dragging != null;
            int color = draft ? 0xFFF59E0B : 0xFF38BDF8;
            int fill = draft ? 0x18F59E0B : (editor.composite ? 0 : 0x1038BDF8);
            Gizmos.cuboid(selection.inflate(0.006), GizmoStyle.strokeAndFill(color, 2, fill)).setAlwaysOnTop();
            if (draft || !editor.composite) {
                endpoint(display.min(), 0xFF34D399);
                endpoint(display.max(), 0xFFF59E0B);
            }
        } else if (editor.anchor != null) {
            endpoint(editor.anchor, 0xFF34D399);
        }

        if (!editor.samples.isEmpty() && !editor.conflicts.truncated()) {
            var hidden = java.util.Set.copyOf(editor.conflicts.points());
            for (var entry : editor.samples.entrySet()) {
                if (!FloorSlice.visible(entry.getKey().y())) continue;
                if (hidden.contains(entry.getKey())) continue;
                boolean clearing = "minecraft:air".equals(entry.getValue());
                var style = clearing
                        ? GizmoStyle.strokeAndFill(0xFFFB7185, 1, 0x3FFB7185)
                        : GizmoStyle.strokeAndFill(0x8C34D399, 1, 0x2834D399);
                Gizmos.cuboid(bounds(entry.getKey(), entry.getKey()).inflate(0.003), style).setAlwaysOnTop();
            }
        }
        ConflictGuides.draw(editor.conflicts);
    }

    private static void endpoint(Cell point, int color) {
        if (!FloorSlice.visible(point.y())) return;
        Gizmos.cuboid(bounds(point, point).inflate(0.009), GizmoStyle.stroke(color, 2.5f)).setAlwaysOnTop();
    }
}
