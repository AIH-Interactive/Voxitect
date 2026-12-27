// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.flag.ImGuiStyleVar;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.function.IntConsumer;
import top.aihmc.voxitect.world.BrushOps;
import top.aihmc.voxitect.world.Cells;

/** Inspector panel for F9 brush and terrain tools (18 modes). */
final class BrushPanel {
    private static final BrushOps.Interpolation[] INTERPOLATIONS = {
            BrushOps.Interpolation.LINEAR,
            BrushOps.Interpolation.BEZIER,
            BrushOps.Interpolation.NEAREST
    };

    private final BlockPicker blockPicker = new BlockPicker();
    private final ImString primaryInput = new ImString(256);
    private final ImString secondaryInput = new ImString(256);
    private final ImString biomeInput = new ImString(128);
    private final ImInt radius = new ImInt(3);
    private final ImInt strength = new ImInt(100);
    private final ImInt softness = new ImInt(0);
    private final ImInt spacing = new ImInt(1);
    private final ImInt seed = new ImInt(42);
    private final ImInt scale = new ImInt(8);
    private final ImInt threshold = new ImInt(50);
    private final ImInt height = new ImInt(1);
    private final ImInt limit = new ImInt(4096);

    BrushPanel() {}

    void draw(EditorState editor, ImGuiRenderer renderer, boolean compact) {
        BrushDraft brush = editor.brush;
        boolean busy = editor.busy();
        syncInputs(brush);

        drawModeSection(brush, busy);
        ImGui.separator();
        drawMaterialSection(brush, renderer, busy, compact);
        drawModeParamsSection(brush, busy);
        drawStrokeSection(brush, busy);
        ImGui.separator();
        drawScopeSection(brush, busy);
        ImGui.separator();
        drawPreviewSection(editor, brush, busy, compact);
    }

    private void syncInputs(BrushDraft brush) {
        if (!primaryInput.get().equals(brush.primary)) {
            primaryInput.set(brush.primary);
        }
        if (!secondaryInput.get().equals(brush.secondary)) {
            secondaryInput.set(brush.secondary);
        }
        if (!biomeInput.get().equals(brush.biome)) {
            biomeInput.set(brush.biome);
        }
        radius.set(brush.radius);
        strength.set(brush.strength);
        softness.set(brush.softness);
        spacing.set(brush.spacing);
        seed.set(brush.seed);
        scale.set(brush.scale);
        threshold.set(brush.threshold);
        height.set(brush.height);
        limit.set(brush.limit);
    }

    private void drawModeSection(BrushDraft brush, boolean busy) {
        PanelWidgets.sectionHeader("笔刷模式");
        if (busy) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
            if (ImGui.beginCombo("##brush_mode", brush.mode.label)) {
                try {
                    for (BrushOps.Mode m : BrushOps.Mode.values()) {
                        boolean selected = brush.mode == m;
                        if (ImGui.selectable(m.label + "##brm_" + m.name(), selected)) {
                            brush.mode(m);
                        }
                        if (selected) {
                            ImGui.setItemDefaultFocus();
                        }
                    }
                } finally {
                    ImGui.endCombo();
                }
            }
        } finally {
            ImGui.popStyleVar();
            if (busy) {
                ImGui.endDisabled();
            }
        }
        PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_SECONDARY, modeHint(brush.mode));
        if (brush.mode == BrushOps.Mode.BIOME) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_WARNING,
                    "按方块逐格修改群系，青色标明落点，整笔一次确认与撤销。");
        }
    }

    private void drawMaterialSection(BrushDraft brush, ImGuiRenderer renderer, boolean busy, boolean compact) {
        BrushOps.Mode mode = brush.mode;
        boolean hasPrimary = usesPrimary(mode);
        boolean hasSecondary = usesSecondary(mode);
        boolean isBiome = mode == BrushOps.Mode.BIOME;
        if (!hasPrimary && !isBiome) {
            return;
        }

        PanelWidgets.sectionHeader(isBiome ? "群系目标" : "材质设置");
        if (hasPrimary) {
            String label = hasSecondary ? "主材质" : (mode == BrushOps.Mode.ROCK ? "岩石材质" : "目标材质");
            if (blockPicker.field(label, "br_primary", "如 minecraft:terracotta",
                    primaryInput, renderer, !busy, compact)) {
                brush.primary = primaryInput.get();
                brush.changed();
                if (!ImGui.isAnyItemActive()) {
                    brush.preview();
                }
            } else if (!busy && ImGui.isItemDeactivatedAfterEdit()) {
                brush.preview();
            }
        }
        if (hasSecondary) {
            if (blockPicker.field("次材质", "br_secondary", "如 minecraft:white_terracotta",
                    secondaryInput, renderer, !busy, compact)) {
                brush.secondary = secondaryInput.get();
                brush.changed();
                if (!ImGui.isAnyItemActive()) {
                    brush.preview();
                }
            } else if (!busy && ImGui.isItemDeactivatedAfterEdit()) {
                brush.preview();
            }
        }
        if (isBiome) {
            if (PanelWidgets.textInput("群系 ID", "##br_biome", "如 minecraft:desert", biomeInput, !busy)) {
                brush.biome = biomeInput.get();
                brush.changed();
            }
            if (!busy && ImGui.isItemDeactivatedAfterEdit()) {
                brush.preview();
            }
        }

        if (busy) {
            ImGui.beginDisabled(true);
        }
        try {
            if ((mode.paint() || mode == BrushOps.Mode.FILL)
                    && ImGui.checkbox("保留原方块状态##br_preserve", brush.preserve)) {
                brush.preserve = !brush.preserve;
                brush.changed();
                brush.preview();
            }
            if (mode.paint() && ImGui.checkbox("仅作用于暴露表面##br_surface", brush.surface)) {
                brush.surface = !brush.surface;
                brush.changed();
                brush.preview();
            }
            if (mode == BrushOps.Mode.FILL && ImGui.checkbox("匹配精确方块状态##br_exact", brush.exact)) {
                brush.exact = !brush.exact;
                brush.changed();
                brush.preview();
            }
            if (isBiome && ImGui.checkbox("整列纵贯 (垂直整列)##br_bvert", brush.vertical)) {
                brush.vertical = !brush.vertical;
                brush.changed();
                brush.preview();
            }
        } finally {
            if (busy) {
                ImGui.endDisabled();
            }
        }
        ImGui.separator();
    }

    private void drawModeParamsSection(BrushDraft brush, boolean busy) {
        BrushOps.Mode mode = brush.mode;
        boolean hasAny = usesHeight(mode) || usesThreshold(mode) || usesScale(mode)
                || usesProtect(mode) || mode == BrushOps.Mode.GRADIENT || mode == BrushOps.Mode.CRACK
                || mode == BrushOps.Mode.FILL || mode == BrushOps.Mode.SLOPE
                || mode == BrushOps.Mode.SCULPT || mode == BrushOps.Mode.DISTORT || mode == BrushOps.Mode.ROUGH;
        if (!hasAny) {
            return;
        }

        PanelWidgets.sectionHeader("模式参数");
        if (usesHeight(mode)) {
            if (intField(heightLabel(mode), "##br_height", height, 1, 8, !busy, v -> {
                brush.height = clamp(v, -64, 64);
                brush.changed();
            })) {
                brush.preview();
            }
        }
        if (usesThreshold(mode)) {
            if (intField(thresholdLabel(mode), "##br_thresh", threshold, 1, 10, !busy, v -> {
                brush.threshold = clamp(v, 0, 100);
                brush.changed();
            })) {
                brush.preview();
            }
        }
        if (usesScale(mode)) {
            if (intField("空间尺度 (1–1024)", "##br_scale", scale, 1, 8, !busy, v -> {
                brush.scale = clamp(v, 1, 1024);
                brush.changed();
            })) {
                brush.preview();
            }
        }
        if (mode == BrushOps.Mode.FILL) {
            if (intField("连通上限 (1–65536)", "##br_limit", limit, 64, 512, !busy, v -> {
                brush.limit = clamp(v, 1, Cells.MAX_CONNECTED);
                brush.changed();
            })) {
                brush.preview();
            }
        }

        if (mode == BrushOps.Mode.GRADIENT) {
            PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "渐变插值");
            float availW = ImGui.getContentRegionAvailX();
            float cellW = Math.max(48f, (availW - 8f) / 3f);
            for (int i = 0; i < INTERPOLATIONS.length; i++) {
                if (i > 0) {
                    ImGui.sameLine(0f, 4f);
                }
                BrushOps.Interpolation interp = INTERPOLATIONS[i];
                if (PanelWidgets.toggleButton(interp.label + "##br_gi_" + interp.name(),
                        cellW, brush.interpolation == interp, !busy)) {
                    if (brush.interpolation != interp) {
                        brush.interpolation = interp;
                        brush.changed();
                        brush.preview();
                    }
                }
            }
        }

        if (mode == BrushOps.Mode.DISTORT) {
            PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "扭曲轴向");
            float availW = ImGui.getContentRegionAvailX();
            float cellW = Math.max(48f, (availW - 8f) / 3f);
            if (PanelWidgets.toggleButton("X 轴##br_ax", cellW, brush.axisX, !busy)) {
                brush.axisX = !brush.axisX;
                brush.changed();
                brush.preview();
            }
            ImGui.sameLine(0f, 4f);
            if (PanelWidgets.toggleButton("Y 轴##br_ay", cellW, brush.axisY, !busy)) {
                brush.axisY = !brush.axisY;
                brush.changed();
                brush.preview();
            }
            ImGui.sameLine(0f, 4f);
            if (PanelWidgets.toggleButton("Z 轴##br_az", cellW, brush.axisZ, !busy)) {
                brush.axisZ = !brush.axisZ;
                brush.changed();
                brush.preview();
            }
        }

        if (busy) {
            ImGui.beginDisabled(true);
        }
        try {
            if (mode == BrushOps.Mode.GRADIENT && ImGui.checkbox("球形渐变 (从首点向外)##br_rad", brush.radial)) {
                brush.radial = !brush.radial;
                brush.changed();
                brush.preview();
            }
            if (mode == BrushOps.Mode.CRACK && ImGui.checkbox("垂直裂纹 (忽略 Y 轴)##br_cvert", brush.vertical)) {
                brush.vertical = !brush.vertical;
                brush.changed();
                brush.preview();
            }
            if (mode == BrushOps.Mode.SLOPE && ImGui.checkbox("锥形坡 (首点向外坡降)##br_cone", brush.cone)) {
                brush.cone = !brush.cone;
                brush.changed();
                brush.preview();
            }
            if (mode == BrushOps.Mode.SCULPT) {
                if (ImGui.checkbox("反向挖除 (关=外推 / 开=内挖)##br_sub", brush.subtract)) {
                    brush.subtract = !brush.subtract;
                    brush.changed();
                    brush.preview();
                }
                if (ImGui.checkbox("锁定垂直 +Y 方向##br_locky", brush.lockY)) {
                    brush.lockY = !brush.lockY;
                    brush.changed();
                    brush.preview();
                }
            }
            if (mode == BrushOps.Mode.ROUGH
                    && ImGui.checkbox("减料粗糙 (关=增料 / 开=减料)##br_rsub", brush.subtract)) {
                brush.subtract = !brush.subtract;
                brush.changed();
                brush.preview();
            }
            if (usesProtect(mode)) {
                String protectLabel = mode == BrushOps.Mode.ROCK
                        ? "只在空白处生成##br_prot" : "保护薄顶##br_prot";
                if (ImGui.checkbox(protectLabel, brush.protect)) {
                    brush.protect = !brush.protect;
                    brush.changed();
                    brush.preview();
                }
            }
        } finally {
            if (busy) {
                ImGui.endDisabled();
            }
        }
        ImGui.separator();
    }

    private void drawStrokeSection(BrushDraft brush, boolean busy) {
        if (brush.mode == BrushOps.Mode.FILL) {
            return;
        }
        PanelWidgets.sectionHeader("笔触参数");
        if (intPair("半径 (0–31)", "##br_rad", radius, 1, 4, v -> {
            brush.radius = clamp(v, 0, 31);
            brush.changed();
        }, "强度 (1–100)", "##br_str", strength, 5, 10, v -> {
            brush.strength = clamp(v, 1, 100);
            brush.changed();
        }, !busy)) {
            brush.preview();
        }
        if (intPair("软边 (0–100)", "##br_soft", softness, 5, 10, v -> {
            brush.softness = clamp(v, 0, 100);
            brush.changed();
        }, "间距 (1–64)", "##br_spc", spacing, 1, 4, v -> {
            brush.spacing = clamp(v, 1, 64);
            brush.changed();
        }, !busy)) {
            brush.preview();
        }
        if (!brush.mode.terrain()) {
            if (intField("随机种子", "##br_seed", seed, 1, 100, !busy, v -> {
                brush.seed = v;
                brush.changed();
            })) {
                brush.preview();
            }
        }
    }

    private void drawScopeSection(BrushDraft brush, boolean busy) {
        PanelWidgets.sectionHeader("选区与遮罩");
        if (busy) {
            ImGui.beginDisabled(true);
        }
        try {
            if (ImGui.checkbox("仅限当前选区内##br_within", brush.within)) {
                brush.within = !brush.within;
                brush.changed();
                brush.preview();
            }
            if (ImGui.checkbox("复用复合选区筛选遮罩##br_filter", brush.useFilter)) {
                brush.useFilter = !brush.useFilter;
                brush.changed();
                brush.preview();
            }
        } finally {
            if (busy) {
                ImGui.endDisabled();
            }
        }

        int got = brush.points.size();
        PanelWidgets.keyValueRow("已采落点", got + " 个",
                got > 0 ? PanelWidgets.COL_SUCCESS : PanelWidgets.COL_TEXT_MUTED);
        if (got > 0 && PanelWidgets.toggleButton("清空落点##br_clear_pts",
                ImGui.getContentRegionAvailX(), false, !busy)) {
            brush.points.clear();
            brush.changed();
        }
    }

    private void drawPreviewSection(EditorState editor, BrushDraft brush, boolean busy, boolean compact) {
        PanelWidgets.sectionHeader("预览与确认");
        float availW = ImGui.getContentRegionAvailX();
        if (PanelWidgets.accentButton("计算预览##br_preview", availW, !busy && !brush.points.isEmpty())) {
            brush.preview();
        }
        if (editor.preview != null) {
            ImGui.separator();
            PanelWidgets.editPreviewSection(editor, compact);
        } else {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "视口左键落笔松开后将自动生成预览");
        }
    }

    private static boolean intField(
            String label, String id, ImInt value, int step, int stepFast,
            boolean enabled, IntConsumer onEdit) {
        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, label);
        boolean deactivated = false;
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
            if (ImGui.inputInt(id, value, step, stepFast) && enabled) {
                onEdit.accept(value.get());
            }
            deactivated = ImGui.isItemDeactivatedAfterEdit() && enabled;
        } finally {
            ImGui.popStyleVar();
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
        return deactivated;
    }

    private static boolean intPair(
            String labelA, String idA, ImInt valA, int stepA, int fastA, IntConsumer onEditA,
            String labelB, String idB, ImInt valB, int stepB, int fastB, IntConsumer onEditB,
            boolean enabled) {
        float availW = ImGui.getContentRegionAvailX();
        float halfW = Math.max(60f, (availW - 4f) * 0.5f);
        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, labelA + " / " + labelB);
        boolean deactivated = false;
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            ImGui.setNextItemWidth(halfW);
            if (ImGui.inputInt(idA, valA, stepA, fastA) && enabled) {
                onEditA.accept(valA.get());
            }
            deactivated |= ImGui.isItemDeactivatedAfterEdit() && enabled;

            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(halfW);
            if (ImGui.inputInt(idB, valB, stepB, fastB) && enabled) {
                onEditB.accept(valB.get());
            }
            deactivated |= ImGui.isItemDeactivatedAfterEdit() && enabled;
        } finally {
            ImGui.popStyleVar();
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
        return deactivated;
    }

    private static boolean usesPrimary(BrushOps.Mode m) {
        return m.paint() || m == BrushOps.Mode.FILL || m == BrushOps.Mode.ROCK;
    }

    private static boolean usesSecondary(BrushOps.Mode m) {
        return m == BrushOps.Mode.NOISE || m == BrushOps.Mode.GRADIENT;
    }

    private static boolean usesHeight(BrushOps.Mode m) {
        return m == BrushOps.Mode.RAISE || m == BrushOps.Mode.LEVEL || m == BrushOps.Mode.SLOPE
                || m == BrushOps.Mode.SCULPT || m == BrushOps.Mode.DISTORT;
    }

    private static boolean usesThreshold(BrushOps.Mode m) {
        return m == BrushOps.Mode.NOISE || m == BrushOps.Mode.CRACK || m == BrushOps.Mode.WELD
                || m == BrushOps.Mode.MELT || m == BrushOps.Mode.SMOOTH || m == BrushOps.Mode.ROUGH;
    }

    private static boolean usesScale(BrushOps.Mode m) {
        return m == BrushOps.Mode.NOISE || m == BrushOps.Mode.CRACK
                || m == BrushOps.Mode.ROCK || m == BrushOps.Mode.DISTORT;
    }

    private static boolean usesProtect(BrushOps.Mode m) {
        return m.terrain() || m == BrushOps.Mode.ROCK || m == BrushOps.Mode.WELD
                || m == BrushOps.Mode.MELT || m == BrushOps.Mode.SMOOTH
                || m == BrushOps.Mode.DISTORT || m == BrushOps.Mode.ROUGH;
    }

    private static String heightLabel(BrushOps.Mode m) {
        return switch (m) {
            case RAISE -> "升降高度 (-64..64)";
            case LEVEL -> "相对首点偏移 (-64..64)";
            case SLOPE -> "终点高差 (-64..64)";
            case SCULPT -> "雕刻深度 (-64..64)";
            case DISTORT -> "扭曲幅度 (-64..64)";
            default -> "高度 (-64..64)";
        };
    }

    private static String thresholdLabel(BrushOps.Mode m) {
        return switch (m) {
            case NOISE -> "噪声阈值 (0–100)";
            case CRACK -> "裂纹宽度 (0–100)";
            case WELD -> "融合阈值 (0–100)";
            case MELT -> "消融阈值 (0–100)";
            case SMOOTH -> "平滑阈值 (0–100)";
            case ROUGH -> "粗糙阈值 (0–100)";
            default -> "阈值 (0–100)";
        };
    }

    private static String modeHint(BrushOps.Mode m) {
        return switch (m) {
            case PAINT -> "左键拖动绘制目标材质，松开自动预览";
            case NOISE -> "按三维空间噪声在主/次材质间自然过渡";
            case GRADIENT -> "拖动两点确定线性渐变，或开启球形从首点向外渐变";
            case BIOME -> "沿笔迹修改群系，可开启整列纵贯";
            case FILL -> "左键点选种子方块，连通填充同类区域";
            case RAISE -> "抬升或降低地表列高度，自动填充支撑列";
            case LEVEL -> "将笔迹范围内地表整平至首点高度加偏移";
            case SLOPE -> "拖出水平方向生成斜坡，或开启锥形坡";
            case HEIGHT_SMOOTH -> "高斯平滑地表列高度，消除尖锐落差";
            case SCULPT -> "沿命中面法向或锁定 +Y 方向外推或内挖";
            case ROCK -> "点选接地面，按空间噪声生成自然岩块";
            case WELD -> "按邻域支撑度填补缝隙与凹坑";
            case MELT -> "按邻域支撑度消融尖刺与悬垂块";
            case SMOOTH -> "三维形态平滑，同时收敛凹凸细节";
            case DISTORT -> "按噪声在指定 XYZ 轴向上随机扭曲形态";
            case ROUGH -> "为表面随机增料或减料以增加粗糙质感";
            case BLEND -> "按邻域材质自然混合过渡方块表面";
            case CRACK -> "沿 Voronoi 边界在表面刻画裂纹材质";
        };
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
