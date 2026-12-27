// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.util.Mth;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImDrawFlags;

/** Pure background-draw-list overlay for the remote 3D translation and resize gizmo. */
final class RemoteGizmoOverlay {
    private static final int COL_OUTLINE = rgba(0x0D, 0x10, 0x15, 0xE6);
    private static final int COL_WHITE = rgba(0xF8, 0xFA, 0xFC, 0xFF);
    private static final int COL_DRAG_GLOW = rgba(0xFF, 0xFF, 0xFF, 0xAA);
    private static final int COL_POPUP_BG = rgba(0x18, 0x1A, 0x1F, 0xF8);
    private static final int COL_BORDER = rgba(0x32, 0x37, 0x42, 0xFF);
    private static final int COL_TEXT_PRIMARY = rgba(0xE6, 0xE9, 0xEF, 0xFF);

    private static final int[] AXIS_NORMAL = {
        rgba(0xEF, 0x44, 0x44, 0xFF),
        rgba(0x22, 0xC5, 0x5E, 0xFF),
        rgba(0x3B, 0x82, 0xF6, 0xFF)
    };
    private static final int[] AXIS_HOVER = {
        rgba(0xF8, 0x71, 0x71, 0xFF),
        rgba(0x4A, 0xDE, 0x80, 0xFF),
        rgba(0x60, 0xA5, 0xFA, 0xFF)
    };
    private static final int[] AXIS_DRAG = {
        rgba(0xFC, 0xA5, 0xA5, 0xFF),
        rgba(0x86, 0xEF, 0xAC, 0xFF),
        rgba(0x93, 0xC5, 0xFD, 0xFF)
    };
    private static final int[] AXIS_DIM = {
        rgba(0xEF, 0x44, 0x44, 0x88),
        rgba(0x22, 0xC5, 0x5E, 0x88),
        rgba(0x3B, 0x82, 0xF6, 0x88)
    };

    private static final String[] AXIS_NAMES = {"X", "Y", "Z"};

    private RemoteGizmoOverlay() {}

    static void draw(RemoteGizmo gizmo) {
        if (gizmo == null || gizmo.layout == null) {
            return;
        }
        GizmoProjection.Layout layout = gizmo.layout;
        boolean dragging = gizmo.active != null;
        GizmoProjection.Part focus = dragging ? gizmo.active : gizmo.hot;
        ImDrawList draw = ImGui.getBackgroundDrawList();

        for (GizmoProjection.Axis axis : layout.axes()) {
            drawAxis(draw, layout.center(), axis, focus == axis.part(), dragging);
        }
        for (GizmoProjection.Grip grip : layout.grips()) {
            drawGrip(draw, grip, focus == grip.part(), dragging);
        }
        drawCenter(draw, layout.center(), dragging);

        if (focus != null) {
            drawLabel(draw, layout, focus, focus.label(), dragging);
        }
    }

    private static int axisColor(int axis, boolean active, boolean dragging) {
        if (active) {
            return dragging ? AXIS_DRAG[axis] : AXIS_HOVER[axis];
        }
        return dragging ? AXIS_DIM[axis] : AXIS_NORMAL[axis];
    }

    private static void drawAxis(
            ImDrawList draw,
            GizmoProjection.Point center,
            GizmoProjection.Axis axis,
            boolean active,
            boolean dragging) {
        int color = axisColor(axis.part().axis, active, dragging);
        GizmoProjection.Point dir = axis.direction();
        GizmoProjection.Point perp = new GizmoProjection.Point(-dir.y(), dir.x());

        float headLen = active ? 16f : 14f;
        float headHalfW = active ? 6.5f : 5.5f;
        float shaftWidth = active ? (dragging ? 4.4f : 3.6f) : 2.6f;

        GizmoProjection.Point start = axis.start();
        GizmoProjection.Point tip = axis.end();
        GizmoProjection.Point base = tip.minus(dir.times(headLen));

        draw.addLine(center.x(), center.y(), start.x(), start.y(), COL_OUTLINE, 3.0f);
        draw.addLine(center.x(), center.y(), start.x(), start.y(), color, 1.4f);

        if (active && dragging) {
            draw.addLine(start.x(), start.y(), base.x(), base.y(), COL_DRAG_GLOW, shaftWidth + 4.5f);
        }
        draw.addLine(start.x(), start.y(), base.x(), base.y(), COL_OUTLINE, shaftWidth + 2.4f);
        draw.addLine(start.x(), start.y(), base.x(), base.y(), color, shaftWidth);

        GizmoProjection.Point left = base.plus(perp.times(headHalfW));
        GizmoProjection.Point right = base.minus(perp.times(headHalfW));
        draw.addTriangleFilled(tip.x(), tip.y(), left.x(), left.y(), right.x(), right.y(), color);
        draw.addTriangle(
                tip.x(), tip.y(), left.x(), left.y(), right.x(), right.y(),
                active && dragging ? COL_WHITE : COL_OUTLINE,
                active ? 1.8f : 1.4f);

        String name = AXIS_NAMES[axis.part().axis];
        if (axis.depthAxis()) name += " 深度";
        float tw = ImGui.calcTextSizeX(name);
        float th = ImGui.calcTextSizeY(name);
        GizmoProjection.Point labelPos = tip.plus(axisLabelSide(dir).times(14f));
        drawOutlinedText(draw, labelPos.x() - tw * 0.5f, labelPos.y() - th * 0.5f, active ? COL_WHITE : color, name);
    }

    private static GizmoProjection.Point axisLabelSide(GizmoProjection.Point dir) {
        GizmoProjection.Point perp = new GizmoProjection.Point(-dir.y(), dir.x());
        if (perp.y() > 0.001f || (Math.abs(perp.y()) <= 0.001f && perp.x() < 0f)) {
            return perp.times(-1f);
        }
        return perp;
    }

    private static void drawGrip(
            ImDrawList draw, GizmoProjection.Grip grip, boolean active, boolean dragging) {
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
        draw.addRect(
                x1, y1, x2, y2,
                active && dragging ? COL_WHITE : COL_OUTLINE,
                2.5f,
                ImDrawFlags.None,
                active ? 2.0f : 1.5f);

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

    private static void drawLabel(
            ImDrawList draw,
            GizmoProjection.Layout layout,
            GizmoProjection.Part focus,
            String text,
            boolean dragging) {
        float padX = 8f;
        float padY = 4f;
        float tw = ImGui.calcTextSizeX(text);
        float th = ImGui.calcTextSizeY(text);
        float w = tw + padX * 2f;
        float h = th + padY * 2f;

        GizmoProjection.Point anchor = labelAnchor(layout, focus);
        GizmoProjection.Point outDir = labelDirection(layout, focus, anchor);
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

        int borderCol = dragging ? AXIS_HOVER[focus.axis] : COL_BORDER;
        draw.addRectFilled(bx, by, bx + w, by + h, COL_POPUP_BG, 4f);
        draw.addRect(bx, by, bx + w, by + h, borderCol, 4f, ImDrawFlags.None, dragging ? 1.6f : 1.0f);
        draw.addText(bx + padX, by + padY, COL_TEXT_PRIMARY, text);
    }

    private static GizmoProjection.Point labelAnchor(GizmoProjection.Layout layout, GizmoProjection.Part focus) {
        for (GizmoProjection.Grip grip : layout.grips()) {
            if (grip.part() == focus) {
                return grip.point();
            }
        }
        for (GizmoProjection.Axis axis : layout.axes()) {
            if (axis.part() == focus) {
                return axis.end();
            }
        }
        return layout.center();
    }

    private static GizmoProjection.Point labelDirection(
            GizmoProjection.Layout layout, GizmoProjection.Part focus, GizmoProjection.Point anchor) {
        if (focus.side == 0) {
            for (GizmoProjection.Axis axis : layout.axes()) {
                if (axis.part() == focus) {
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

    private static int rgba(int r, int g, int b, int a) {
        return ((a & 0xFF) << 24) | ((b & 0xFF) << 16) | ((g & 0xFF) << 8) | (r & 0xFF);
    }
}
