// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.ImGuiIO;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import top.aihmc.voxitect.protocol.Construction.Plane;
import top.aihmc.voxitect.protocol.Tool;
import top.aihmc.voxitect.protocol.Cell;

/** Selection and stroke gestures that submit only authorized server operations. */
final class RemoteGestures extends EditorViewport {
    private final RemoteEditor editor;
    private Cell.Bounds shiftBase;
    private Cell pressCell;
    private Cell lastCell;
    private Cell hoverFace;
    private boolean dragged;

    RemoteGestures(RemoteEditor editor) {
        super(editor.camera);
        this.editor = editor;
    }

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

    @Override
    Vec3 pick(Minecraft client, ViewRay sight, ImGuiIO io) {
        boolean sample = io.getKeyAlt();
        var design = editor.camera.design;
        var tool = editor.palette.operationActive() ? editor.tools.tool : null;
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

    @Override boolean blocked() { return editor.library.visible; }
    @Override boolean hand() { return editor.palette.selected() == EditorTool.HAND; }

    @Override
    void clearHover() {
        editor.hover = null;
        hoverFace = null;
    }

    @Override
    void cancelGesture() {
        resetToolDrag(editor);
        editor.gizmo.cancel();
        if (editor.tools.collecting()) editor.tools.reset();
    }

    @Override
    boolean gizmo(Minecraft client, ImGuiIO io, float x, float y, boolean canStart) {
        return editor.gizmo.update(
                editor,
                client.gameRenderer.getMainCamera(),
                io.getDisplaySizeX(),
                io.getDisplaySizeY(),
                new GizmoProjection.Point(x, y),
                canStart && !io.getKeyAlt(),
                ImGui.isMouseClicked(0),
                ImGui.isMouseDown(0));
    }

    @Override
    boolean press(ViewRay sight, ImGuiIO io) {
        if (io.getKeyAlt()) {
            editor.sample(editor.hover, io.getKeyShift());
            return false;
        }
        if (editor.camera.design.drawing()) {
            if (!editor.busy && !editor.hasDraft() && editor.hover != null) editor.camera.design.point(editor.hover);
            return false;
        }
        if (editor.scene.press(editor.hover)) return editor.scene.editing();
        if (editor.palette.selected() == EditorTool.SHIFT) {
            if (editor.busy || editor.hasDraft() || editor.hover == null || editor.box == null
                    || editor.composite || !editor.allowed("selection.shift")) return false;
            pressCell = editor.hover;
            shiftBase = editor.box;
            return true;
        }
        if (!editor.palette.operationActive()) return false;
        return editor.tools.standardBox() ? onToolPress(editor, editor.hover)
                : editor.tools.press(editor.hover, hoverFace);
    }

    @Override
    void move(Minecraft client, ViewRay sight) {
        Cell point = editor.hover;
        if (point == null) return;
        if (editor.scene.editing()) {
            if (editor.scene.mode() == RemoteScene.Kind.DRAW) editor.scene.point(point, false);
            return;
        }
        if (shiftBase != null) {
            int x = point.x() - pressCell.x();
            int y = point.y() - pressCell.y();
            int z = point.z() - pressCell.z();
            try {
                editor.dragging = shiftBase.min().offset(x, y, z).to(shiftBase.max().offset(x, y, z));
            } catch (IllegalArgumentException outside) {
                editor.dragging = null;
                editor.status = outside.getMessage();
            }
        } else if (editor.tools.standardBox()) {
            onToolMove(editor, point);
        } else if (editor.tools.collectStroke() && editor.tools.collecting()) {
            editor.tools.point(point, hoverFace);
        }
    }

    @Override
    void release() {
        if (shiftBase != null) {
            var next = editor.dragging;
            var original = shiftBase;
            resetToolDrag(editor);
            if (next != null && original.equals(editor.box) && !original.equals(next)) {
                editor.select(next.min(), next.max(), "shift");
            }
        } else if (editor.tools.standardBox()) {
            onToolRelease(editor);
        } else {
            editor.tools.release();
        }
    }

    @Override
    void guides(Minecraft client, ImGuiIO io) {
        editor.scene.guides.frame(client.gameRenderer.getMainCamera(), editor, io.getDisplaySizeX(), io.getDisplaySizeY());
        if (editor.showGuides) drawGuides(editor);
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
        shiftBase = null;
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
                if (last != null && editor.tools.tool != Tool.STAMP) {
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
