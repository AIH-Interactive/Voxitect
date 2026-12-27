// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import imgui.flag.ImGuiStyleVar;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.Locale;
import top.aihmc.voxitect.world.Cells;
import top.aihmc.voxitect.world.ShapeOps;

/** Inspector panel for F7 composite shape selection, filtering, and preview. */
final class ShapePanel {
    private static final int HIGHLIGHT_CAP = 2048;

    private static final ShapeOps.Mode[] MODES = {
            ShapeOps.Mode.WAND, ShapeOps.Mode.BOX, ShapeOps.Mode.POLYGON,
            ShapeOps.Mode.CYLINDER, ShapeOps.Mode.ELLIPSOID, ShapeOps.Mode.CONVEX,
            ShapeOps.Mode.DRAW, ShapeOps.Mode.LASSO, ShapeOps.Mode.FILTER
    };

    private static final Cells.Combine[] COMBINES = {
            Cells.Combine.REPLACE, Cells.Combine.ADD, Cells.Combine.SUBTRACT, Cells.Combine.INTERSECT
    };

    private final BlockPicker blockPicker = new BlockPicker();
    private final ImInt ptX = new ImInt(0);
    private final ImInt ptY = new ImInt(64);
    private final ImInt ptZ = new ImInt(0);
    private final ImInt below = new ImInt(0);
    private final ImInt above = new ImInt(0);
    private final ImInt depth = new ImInt(1);
    private final ImInt gap = new ImInt(0);
    private final ImInt limit = new ImInt(4096);
    private final ImInt minY = new ImInt(-2048);
    private final ImInt maxY = new ImInt(2047);
    private final ImString blockInput = new ImString(256);
    private final ImString maskInput = new ImString(256);
    private final ImString neighborInput = new ImString(256);

    ShapePanel() {}

    void draw(EditorState editor, ImGuiRenderer renderer, boolean compact) {
        ShapeDraft shape = editor.shape;
        boolean busy = editor.busy();
        syncInputs(shape);

        drawModeSection(shape, busy);
        ImGui.separator();
        drawCombineSection(shape, busy);
        ImGui.separator();
        drawModeParamsSection(shape, busy);
        if (shape.mode != ShapeOps.Mode.FILTER) {
            ImGui.separator();
            drawPointsSection(editor, shape, busy);
        }
        ImGui.separator();
        drawFilterSection(shape, renderer, busy, compact);
        ImGui.separator();
        drawPreviewSection(editor, shape, busy, compact);
    }

    private void syncInputs(ShapeDraft shape) {
        below.set(shape.below);
        above.set(shape.above);
        depth.set(shape.depth);
        gap.set(shape.gap);
        limit.set(shape.limit);
        minY.set(shape.minY);
        maxY.set(shape.maxY);
        if (!blockInput.get().equals(shape.block)) {
            blockInput.set(shape.block);
        }
        if (!maskInput.get().equals(shape.mask)) {
            maskInput.set(shape.mask);
        }
        if (!neighborInput.get().equals(shape.neighbor)) {
            neighborInput.set(shape.neighbor);
        }
    }

    private void drawModeSection(ShapeDraft shape, boolean busy) {
        PanelWidgets.sectionHeader("形状模式");
        float availW = ImGui.getContentRegionAvailX();
        float cellW = Math.max(54f, (availW - 8f) / 3f);

        for (int i = 0; i < MODES.length; i++) {
            ShapeOps.Mode m = MODES[i];
            if (i % 3 != 0) {
                ImGui.sameLine(0f, 4f);
            }
            String shortLabel = m == ShapeOps.Mode.FILTER ? "筛选选区" : m.label;
            if (PanelWidgets.toggleButton(shortLabel + "##sm_" + m.name(), cellW, shape.mode == m, !busy)) {
                shape.mode(m);
            }
            if (ImGui.isItemHovered()) {
                ImGui.beginTooltip();
                try {
                    ImGui.textUnformatted(m.label);
                    PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, modeHint(m));
                } finally {
                    ImGui.endTooltip();
                }
            }
        }
        PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_SECONDARY, modeHint(shape.mode));
    }

    private void drawCombineSection(ShapeDraft shape, boolean busy) {
        PanelWidgets.sectionHeader("组合方式");
        float availW = ImGui.getContentRegionAvailX();
        float cellW = Math.max(40f, (availW - 12f) / 4f);
        for (int i = 0; i < COMBINES.length; i++) {
            Cells.Combine c = COMBINES[i];
            if (i > 0) {
                ImGui.sameLine(0f, 4f);
            }
            if (PanelWidgets.toggleButton(combineLabel(c) + "##sc_" + c.name(), cellW, shape.combine == c, !busy)) {
                if (shape.combine != c) {
                    shape.combine = c;
                    shape.changed();
                }
            }
        }
    }

    private void drawModeParamsSection(ShapeDraft shape, boolean busy) {
        switch (shape.mode) {
            case WAND -> {
                PanelWidgets.sectionHeader("魔棒参数");
                if (busy) {
                    ImGui.beginDisabled(true);
                }
                try {
                    if (ImGui.checkbox("匹配完整方块状态##sw_exact", shape.exactState)) {
                        shape.exactState = !shape.exactState;
                        shape.changed();
                    }
                    if (ImGui.checkbox("仅限原选区内##sw_within", shape.within)) {
                        shape.within = !shape.within;
                        shape.changed();
                    }
                    if (ImGui.checkbox("仅水平传播##sw_horiz", shape.horizontalOnly)) {
                        shape.horizontalOnly = !shape.horizontalOnly;
                        shape.changed();
                    }
                    ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
                    try {
                        float availW = ImGui.getContentRegionAvailX();
                        float halfW = Math.max(60f, (availW - 4f) * 0.5f);

                        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "间隔 (0..3) / 上限 (1..65536)");
                        ImGui.setNextItemWidth(halfW);
                        if (ImGui.inputInt("##sw_gap", gap, 1, 1)) {
                            shape.gap = clamp(gap.get(), 0, 3);
                            shape.changed();
                        }
                        ImGui.sameLine(0f, 4f);
                        ImGui.setNextItemWidth(halfW);
                        if (ImGui.inputInt("##sw_limit", limit, 64, 512)) {
                            shape.limit = clamp(limit.get(), 1, Cells.MAX_CONNECTED);
                            shape.changed();
                        }
                    } finally {
                        ImGui.popStyleVar();
                    }
                    PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "间隔 0 相邻、1 可跨一格");
                } finally {
                    if (busy) {
                        ImGui.endDisabled();
                    }
                }
            }
            case LASSO -> {
                PanelWidgets.sectionHeader("套索参数");
                if (busy) {
                    ImGui.beginDisabled(true);
                }
                try {
                    if (ImGui.checkbox("沿视线取深度##sl_sight", shape.bySight)) {
                        shape.bySight = !shape.bySight;
                        shape.clear();
                    }
                    if (shape.sightLasso()) {
                        if (ImGui.checkbox("命中非固体##sl_nonsolid", shape.nonSolid)) {
                            shape.nonSolid = !shape.nonSolid;
                            shape.changed();
                        }
                        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
                        try {
                            PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "沿视线深度 (-64..64，0 不提交)");
                            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
                            if (ImGui.inputInt("##sl_depth", depth, 1, 8)) {
                                shape.depth = clamp(depth.get(), -64, 64);
                                shape.changed();
                            }
                        } finally {
                            ImGui.popStyleVar();
                        }
                        PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED,
                                "左键拖画，1 取可见表面，正值向内，负值向视角一侧取格");
                    } else {
                        drawVerticalDepthInputs(shape, false);
                        PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "按首点 Y 上下深度");
                    }
                } finally {
                    if (busy) {
                        ImGui.endDisabled();
                    }
                }
            }
            case POLYGON, CYLINDER -> {
                boolean isCyl = shape.mode == ShapeOps.Mode.CYLINDER;
                PanelWidgets.sectionHeader(isCyl ? "圆柱上下加深" : "按首点 Y 上下深度");
                if (busy) {
                    ImGui.beginDisabled(true);
                }
                try {
                    drawVerticalDepthInputs(shape, isCyl);
                } finally {
                    if (busy) {
                        ImGui.endDisabled();
                    }
                }
            }
            default -> {
                // No extra mode-specific numeric parameters.
            }
        }
    }

    private void drawVerticalDepthInputs(ShapeDraft shape, boolean isCyl) {
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            float availW = ImGui.getContentRegionAvailX();
            float halfW = Math.max(60f, (availW - 4f) * 0.5f);
            PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY,
                    isCyl ? "下加深 / 上加深 (0..4095)" : "下深 / 上深 (0..4095)");
            ImGui.setNextItemWidth(halfW);
            if (ImGui.inputInt("##sd_below", below, 1, 8)) {
                shape.below = clamp(below.get(), 0, 4095);
                shape.changed();
            }
            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(halfW);
            if (ImGui.inputInt("##sd_above", above, 1, 8)) {
                shape.above = clamp(above.get(), 0, 4095);
                shape.changed();
            }
        } finally {
            ImGui.popStyleVar();
        }
    }

    private void drawPointsSection(EditorState editor, ShapeDraft shape, boolean busy) {
        boolean sightLasso = shape.sightLasso();
        PanelWidgets.sectionHeader(sightLasso ? "轮廓与操作" : "取点与坐标");
        int count = shape.points.size();
        int min = shape.mode.minimum;
        int countCol = count >= min ? PanelWidgets.COL_SUCCESS : PanelWidgets.COL_WARNING;
        PanelWidgets.keyValueRow(sightLasso ? "轮廓点数" : "已选点", count + " 个 (至少 " + min + ")", countCol);
        if (!sightLasso && !shape.points.isEmpty()) {
            PanelWidgets.keyValueRow("末点", PanelWidgets.formatPoint(shape.points.get(shape.points.size() - 1)),
                    PanelWidgets.COL_TEXT_PRIMARY);
        }

        float availW = ImGui.getContentRegionAvailX();
        boolean hasDraft = !shape.points.isEmpty() || shape.pending != null;
        if (sightLasso) {
            float halfW = Math.max(60f, (availW - 4f) * 0.5f);
            if (PanelWidgets.toggleButton("删末点##sp_pop", halfW, false, !busy && !shape.points.isEmpty())) {
                shape.remove();
            }
            ImGui.sameLine(0f, 4f);
            if (PanelWidgets.toggleButton("清空##sp_clear", halfW, false, !busy && hasDraft)) {
                shape.clear();
            }
            return;
        }

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "精确坐标 XYZ (可含空中点)");
        PanelWidgets.vec3Row("sp_pt", ptX, ptY, ptZ, !busy, null);

        float thirdW = Math.max(54f, (availW - 8f) / 3f);
        if (PanelWidgets.toggleButton("添加点##sp_add", thirdW, false, !busy)) {
            shape.point(BlockVector3.at(ptX.get(), ptY.get(), ptZ.get()), true);
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("删末点##sp_pop", thirdW, false, !busy && !shape.points.isEmpty())) {
            shape.remove();
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("清空##sp_clear", thirdW, false, !busy && hasDraft)) {
            shape.clear();
        }

        if (editor.hover != null) {
            PanelWidgets.keyValueRow("悬停方块", PanelWidgets.formatPoint(editor.hover),
                    PanelWidgets.COL_TEXT_MUTED);
        }
    }

    private void drawFilterSection(ShapeDraft shape, ImGuiRenderer renderer, boolean busy, boolean compact) {
        if (!ImGui.collapsingHeader("筛选条件 (可选)##shape_filter")) {
            return;
        }
        if (blockPicker.field("来源方块 / 状态", "sf_block", "如 minecraft:stone 或留空",
                blockInput, renderer, !busy, compact)) {
            shape.block = blockInput.get();
            shape.changed();
        }
        if (PanelWidgets.textInput("WorldEdit 遮罩", "##sf_mask", "如 #solid、!air", maskInput, !busy)) {
            shape.mask = maskInput.get();
            shape.changed();
        }

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "Y 范围 (最低 / 最高)");
        if (busy) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            float availW = ImGui.getContentRegionAvailX();
            float halfW = Math.max(60f, (availW - 4f) * 0.5f);
            ImGui.setNextItemWidth(halfW);
            if (ImGui.inputInt("##sf_miny", minY, 1, 16)) {
                shape.minY = minY.get();
                shape.changed();
            }
            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(halfW);
            if (ImGui.inputInt("##sf_maxy", maxY, 1, 16)) {
                shape.maxY = maxY.get();
                shape.changed();
            }
        } finally {
            ImGui.popStyleVar();
            if (busy) {
                ImGui.endDisabled();
            }
        }

        if (PanelWidgets.textInput("六面邻接遮罩", "##sf_neighbor", "如 air、water 或留空",
                neighborInput, !busy)) {
            shape.neighbor = neighborInput.get();
            shape.changed();
        }

        if (busy) {
            ImGui.beginDisabled(true);
        }
        try {
            if (ImGui.checkbox("反转邻接条件##sf_inv_nb", shape.invertNeighbor)) {
                shape.invertNeighbor = !shape.invertNeighbor;
                shape.changed();
            }
        } finally {
            if (busy) {
                ImGui.endDisabled();
            }
        }
    }

    private void drawPreviewSection(EditorState editor, ShapeDraft shape, boolean busy, boolean compact) {
        PanelWidgets.sectionHeader("预览与确认");
        float availW = ImGui.getContentRegionAvailX();
        boolean zeroDepth = shape.sightLasso() && shape.depth == 0;
        boolean canPreview = !busy && !zeroDepth && shape.points.size() >= shape.mode.minimum;
        if (PanelWidgets.accentButton("计算预览##sp_preview", availW, canPreview)) {
            shape.preview();
        }
        if (zeroDepth) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_WARNING, "沿视线深度为 0 时不提交，请改为非零值");
        }

        ShapeOps.Preview pending = shape.pending;
        if (pending == null) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "仅更新选区，不写入世界");
            return;
        }

        int members = pending.cells().members().size();
        int air = pending.air();
        int solid = Math.max(0, members - air);
        PanelWidgets.keyValueRow("实际成员", PanelWidgets.formatVolume(members),
                members > 0 ? PanelWidgets.COL_SELECTION : PanelWidgets.COL_WARNING);
        PanelWidgets.keyValueRow("实方块 / 空气",
                String.format(Locale.ROOT, "%,d / %,d", solid, air), PanelWidgets.COL_TEXT_PRIMARY);
        PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_SECONDARY,
                "视口标识: 蓝=实方块 · 紫=选中空气 · 无色=未选孔洞");
        if (members > HIGHLIGHT_CAP) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_WARNING,
                    String.format(Locale.ROOT, "已取样高亮前 %,d 格 (共 %,d 格)", HIGHLIGHT_CAP, members));
        }
        if (members == 0) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_WARNING, "当前预览为空，确认将清除现有选区");
        } else {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "确认仅更新选区，不写入世界");
        }

        float halfW = Math.max(60f, (availW - 8f) * 0.5f);
        String okLabel = members == 0
                ? (compact ? "清除选区##sp_ok" : "确认清除选区##sp_ok")
                : (compact ? "确认选区##sp_ok" : "确认更新选区##sp_ok");
        if (PanelWidgets.accentButton(okLabel, halfW, editor.canConfirm())) {
            editor.confirm();
        }
        ImGui.sameLine(0f, 8f);
        if (PanelWidgets.toggleButton("取消##sp_cancel", halfW, false, !busy)) {
            editor.cancel();
        }
    }

    private static String combineLabel(Cells.Combine combine) {
        return switch (combine) {
            case REPLACE -> "替换";
            case ADD -> "加";
            case SUBTRACT -> "减";
            case INTERSECT -> "交";
        };
    }

    private static String modeHint(ShapeOps.Mode mode) {
        return switch (mode) {
            case WAND -> "左键点击方块作为种子，按连通传播选中";
            case BOX -> "左键点击或拖动两点确定两角范围";
            case POLYGON -> "左键逐点添加至少 3 个轮廓点，按首点 Y 上下深度";
            case CYLINDER -> "左键两点定中心与半径，可上下加深";
            case ELLIPSOID -> "左键两点定中心与三轴半径";
            case CONVEX -> "左键逐点添加至少 4 个不共面顶点";
            case DRAW -> "左键连续拖动绘制笔迹";
            case LASSO -> "左键拖画闭合轮廓，松开预览";
            case FILTER -> "按下方筛选条件过滤当前已有选区";
        };
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
