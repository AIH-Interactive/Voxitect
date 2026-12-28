// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImDrawFlags;
import net.minecraft.util.Mth;
import java.util.List;

/** Pure background-draw-list overlay for the 3D translation, resize, and Y-rotation gizmo. */
final class GizmoOverlay {
    private static final int COL_OUTLINE = EditorWidgets.rgba(0x0D, 0x10, 0x15, 0xE6);
    private static final int COL_WHITE = EditorWidgets.rgba(0xF8, 0xFA, 0xFC, 0xFF);
    private static final int COL_DRAG_GLOW = EditorWidgets.rgba(0xFF, 0xFF, 0xFF, 0xAA);

    private static final int[] AXIS_NORMAL = {
        EditorWidgets.rgba(0xEF, 0x44, 0x44, 0xFF),
        EditorWidgets.rgba(0x22, 0xC5, 0x5E, 0xFF),
        EditorWidgets.rgba(0x3B, 0x82, 0xF6, 0xFF)
    };
    private static final int[] AXIS_HOVER = {
        EditorWidgets.rgba(0xF8, 0x71, 0x71, 0xFF),
        EditorWidgets.rgba(0x4A, 0xDE, 0x80, 0xFF),
        EditorWidgets.rgba(0x60, 0xA5, 0xFA, 0xFF)
    };
    private static final int[] AXIS_DRAG = {
        EditorWidgets.rgba(0xFC, 0xA5, 0xA5, 0xFF),
        EditorWidgets.rgba(0x86, 0xEF, 0xAC, 0xFF),
        EditorWidgets.rgba(0x93, 0xC5, 0xFD, 0xFF)
    };
    private static final int[] AXIS_DIM = {
        EditorWidgets.rgba(0xEF, 0x44, 0x44, 0x88),
        EditorWidgets.rgba(0x22, 0xC5, 0x5E, 0x88),
        EditorWidgets.rgba(0x3B, 0x82, 0xF6, 0x88)
    };

    private static final String[] AXIS_NAMES = {"X", "Y", "Z"};
    private static final String[] LOCAL_AXIS_NAMES = {"侧", "上", "切"};

    private GizmoOverlay() {}

    static void draw(GizmoProjection.Layout layout, GizmoProjection.Part hover,
                     boolean dragging, boolean local, String label) {
        if (layout == null) return;
        ImDrawList draw = ImGui.getBackgroundDrawList();

        if (!layout.ring().isEmpty()) {
            drawRing(draw, layout.center(), layout.ring(), hover == GizmoProjection.Part.TURN, dragging);
        }
        for (GizmoProjection.Axis axis : layout.axes()) {
            drawAxis(draw, layout.center(), axis, hover == axis.part(), dragging, local);
        }
        for (GizmoProjection.Grip grip : layout.grips()) {
            drawGrip(draw, grip, hover == grip.part(), dragging);
        }
        drawCenter(draw, layout.center(), dragging);

        if (hover != null) {
            drawLabel(draw, layout, hover, label, dragging);
        }
    }

    private static int axisColor(int axis, boolean active, boolean dragging) {
        if (active) {
            return dragging ? AXIS_DRAG[axis] : AXIS_HOVER[axis];
        }
        return dragging ? AXIS_DIM[axis] : AXIS_NORMAL[axis];
    }

    private static void drawRing(ImDrawList draw, GizmoProjection.Point center, List<GizmoProjection.Point> ring,
                                 boolean active, boolean dragging) {
        int color = axisColor(1, active, dragging);
        float thickness = active ? (dragging ? 4.0f : 3.2f) : 2.2f;

        if (active && dragging) {
            strokeRingPath(draw, ring, COL_DRAG_GLOW, thickness + 4.5f);
        }
        strokeRingPath(draw, ring, COL_OUTLINE, thickness + 2.4f);
        strokeRingPath(draw, ring, color, thickness);

        // 90-degree snap tick marks (ring has 64 points -> indices 0, 16, 32, 48).
        int step = Math.max(1, ring.size() / 4);
        float tickHalf = active ? 6.0f : 4.5f;
        float tickWidth = active ? 2.6f : 2.0f;
        for (int i = 0; i < ring.size(); i += step) {
            GizmoProjection.Point p = ring.get(i);
            GizmoProjection.Point radial = p.minus(center);
            float len = radial.length();
            if (len < 0.001f) {
                continue;
            }
            float nx = radial.x() / len;
            float ny = radial.y() / len;
            float x1 = p.x() - nx * tickHalf;
            float y1 = p.y() - ny * tickHalf;
            float x2 = p.x() + nx * tickHalf;
            float y2 = p.y() + ny * tickHalf;
            draw.addLine(x1, y1, x2, y2, COL_OUTLINE, tickWidth + 2.2f);
            draw.addLine(x1, y1, x2, y2, active ? COL_WHITE : color, tickWidth);
        }
    }

    private static void strokeRingPath(ImDrawList draw, List<GizmoProjection.Point> ring, int color, float thickness) {
        draw.pathClear();
        for (GizmoProjection.Point p : ring) {
            draw.pathLineTo(p.x(), p.y());
        }
        draw.pathStroke(color, ImDrawFlags.Closed, thickness);
    }

    private static void drawAxis(ImDrawList draw, GizmoProjection.Point center, GizmoProjection.Axis axis,
                                 boolean active, boolean dragging, boolean local) {
        int color = axisColor(axis.part().axis, active, dragging);
        GizmoProjection.Point dir = axis.direction();
        GizmoProjection.Point perp = new GizmoProjection.Point(-dir.y(), dir.x());

        float headLen = active ? 16f : 14f;
        float headHalfW = active ? 6.5f : 5.5f;
        float shaftWidth = active ? (dragging ? 4.4f : 3.6f) : 2.6f;

        GizmoProjection.Point start = axis.start();
        GizmoProjection.Point tip = axis.end();
        GizmoProjection.Point base = tip.minus(dir.times(headLen));

        // Thin connector from center to axis start.
        draw.addLine(center.x(), center.y(), start.x(), start.y(), COL_OUTLINE, 3.0f);
        draw.addLine(center.x(), center.y(), start.x(), start.y(), color, 1.4f);

        // Main shaft.
        if (active && dragging) {
            draw.addLine(start.x(), start.y(), base.x(), base.y(), COL_DRAG_GLOW, shaftWidth + 4.5f);
        }
        draw.addLine(start.x(), start.y(), base.x(), base.y(), COL_OUTLINE, shaftWidth + 2.4f);
        draw.addLine(start.x(), start.y(), base.x(), base.y(), color, shaftWidth);

        // Sharp triangular arrowhead.
        GizmoProjection.Point left = base.plus(perp.times(headHalfW));
        GizmoProjection.Point right = base.minus(perp.times(headHalfW));
        draw.addTriangleFilled(tip.x(), tip.y(), left.x(), left.y(), right.x(), right.y(), color);
        draw.addTriangle(tip.x(), tip.y(), left.x(), left.y(), right.x(), right.y(),
                active && dragging ? COL_WHITE : COL_OUTLINE, active ? 1.8f : 1.4f);

        // Axis letter (X / Y / Z) offset perpendicularly beside the arrowhead tip to avoid overlapping grips.
        String name = (local ? LOCAL_AXIS_NAMES : AXIS_NAMES)[axis.part().axis];
        if (axis.depthAxis()) name += " 深度";
        float tw = ImGui.calcTextSizeX(name);
        float th = ImGui.calcTextSizeY(name);
        GizmoProjection.Point labelPos = tip.plus(axisLabelSide(dir).times(14f));
        float tx = labelPos.x() - tw * 0.5f;
        float ty = labelPos.y() - th * 0.5f;
        drawOutlinedText(draw, tx, ty, active ? COL_WHITE : color, name);
    }

    private static GizmoProjection.Point axisLabelSide(GizmoProjection.Point dir) {
        GizmoProjection.Point perp = new GizmoProjection.Point(-dir.y(), dir.x());
        if (perp.y() > 0.001f || (Math.abs(perp.y()) <= 0.001f && perp.x() < 0f)) {
            return perp.times(-1f);
        }
        return perp;
    }

    private static void drawGrip(ImDrawList draw, GizmoProjection.Grip grip, boolean active, boolean dragging) {
        int color = axisColor(grip.part().axis, active, dragging);
        float half = active ? (dragging ? 9.0f : 8.2f) : 7.0f;
        float cx = grip.point().x();
        float cy = grip.point().y();
        float x1 = cx - half;
        float y1 = cy - half;
        float x2 = cx + half;
        float y2 = cy + half;

        if (active && dragging) {
            draw.addRectFilled(x1 - 2.5f, y1 - 2.5f, x2 + 2.5f, y2 + 2.5f, COL_DRAG_GLOW, 3.5f);
        }
        draw.addRectFilled(x1, y1, x2, y2, color, 2.5f);
        draw.addRect(x1, y1, x2, y2, active && dragging ? COL_WHITE : COL_OUTLINE, 2.5f,
                ImDrawFlags.None, active ? 2.0f : 1.5f);

        // Crisp +/- mark inside the square.
        float arm = half * 0.48f;
        int markCol = active && dragging ? COL_OUTLINE : COL_WHITE;
        draw.addLine(cx - arm, cy, cx + arm, cy, markCol, 1.8f);
        if (grip.part().side > 0) {
            draw.addLine(cx, cy - arm, cx, cy + arm, markCol, 1.8f);
        }
    }

    private static void drawCenter(ImDrawList draw, GizmoProjection.Point center, boolean dragging) {
        float radius = dragging ? 4.8f : 4.2f;
        draw.addCircleFilled(center.x(), center.y(), radius + 1.4f, COL_OUTLINE, 16);
        draw.addCircleFilled(center.x(), center.y(), radius, COL_WHITE, 16);
    }

    private static void drawLabel(ImDrawList draw, GizmoProjection.Layout layout, GizmoProjection.Part hover,
                                  String text, boolean dragging) {
        float padX = 8f;
        float padY = 4f;
        float tw = ImGui.calcTextSizeX(text);
        float th = ImGui.calcTextSizeY(text);
        float w = tw + padX * 2f;
        float h = th + padY * 2f;

        GizmoProjection.Point anchor = labelAnchor(layout, hover);
        GizmoProjection.Point outDir = labelDirection(layout, hover, anchor);
        float bx;
        float by;
        if (outDir != null) {
            float halfExtent = Math.abs(outDir.x()) * (w * 0.5f) + Math.abs(outDir.y()) * (h * 0.5f);
            float offset = halfExtent + 14f;
            bx = anchor.x() + outDir.x() * offset - w * 0.5f;
            by = anchor.y() + outDir.y() * offset - h * 0.5f;
        } else {
            bx = layout.center().x() - w * 0.5f;
            by = layout.center().y() + 22f;
        }

        float maxX = Math.max(8f, ImGui.getIO().getDisplaySizeX() - w - 8f);
        float maxY = Math.max(8f, ImGui.getIO().getDisplaySizeY() - h - 8f);
        bx = Mth.clamp(bx, 8f, maxX);
        by = Mth.clamp(by, 8f, maxY);

        int borderCol = dragging ? AXIS_HOVER[hover.axis] : EditorWidgets.COL_BORDER;
        draw.addRectFilled(bx, by, bx + w, by + h, EditorWidgets.COL_POPUP_BG, 4f);
        draw.addRect(bx, by, bx + w, by + h, borderCol, 4f, ImDrawFlags.None, dragging ? 1.6f : 1.0f);
        draw.addText(bx + padX, by + padY, EditorWidgets.COL_TEXT_PRIMARY, text);
    }

    private static GizmoProjection.Point labelAnchor(GizmoProjection.Layout layout, GizmoProjection.Part hover) {
        if (hover == GizmoProjection.Part.TURN) {
            GizmoProjection.Point top = layout.center().plus(new GizmoProjection.Point(0f, -64f));
            for (GizmoProjection.Point p : layout.ring()) {
                if (p.y() < top.y()) {
                    top = p;
                }
            }
            return top;
        }
        for (GizmoProjection.Grip grip : layout.grips()) {
            if (grip.part() == hover) {
                return grip.point();
            }
        }
        for (GizmoProjection.Axis axis : layout.axes()) {
            if (axis.part() == hover) {
                return axis.end();
            }
        }
        return layout.center();
    }

    private static GizmoProjection.Point labelDirection(GizmoProjection.Layout layout, GizmoProjection.Part hover, GizmoProjection.Point anchor) {
        if (hover != GizmoProjection.Part.TURN && hover.side == 0) {
            for (GizmoProjection.Axis axis : layout.axes()) {
                if (axis.part() == hover) {
                    return axisLabelSide(axis.direction()).times(-1f);
                }
            }
        }
        GizmoProjection.Point out = anchor.minus(layout.center());
        float len = out.length();
        return len > 1f ? out.times(1f / len) : null;
    }

    private static void drawOutlinedText(ImDrawList draw, float x, float y, int color, String text) {
        draw.addText(x - 1f, y, COL_OUTLINE, text);
        draw.addText(x + 1f, y, COL_OUTLINE, text);
        draw.addText(x, y - 1f, COL_OUTLINE, text);
        draw.addText(x, y + 1f, COL_OUTLINE, text);
        draw.addText(x, y, color, text);
    }
}
