// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.util.Mth;
import imgui.ImGui;
import imgui.flag.ImGuiStyleVar;
import imgui.type.ImInt;
import imgui.type.ImString;

/** Inspector panel for Expression Brush and Fluid Simulation tools. */
final class AdvancedPanel {
    private static final String[][] PRESETS = {
        {"棋盘", "d > r ? 0 : (x + z) % 2 == 0 ? 1 : -1"},
        {"圆环", "d <= r && d >= r - 1 ? 1 : 0"},
        {"噪声", "n > 0.55 ? 1 : n < 0.45 ? -1 : 0"},
        {"条纹", "(dx + dy + dz) % 4 == 0 ? 1 : -1"}
    };

    private final BlockPicker pickerA = new BlockPicker();
    private final BlockPicker pickerB = new BlockPicker();
    private final ImString formulaInput = new ImString(512);
    private final ImString positiveInput = new ImString(256);
    private final ImString negativeInput = new ImString(256);
    private final ImInt seedInput = new ImInt(42);
    private final int[] sliderBuf = new int[1];

    AdvancedPanel() {}

    void draw(EditorState editor, ImGuiRenderer renderer, boolean compact) {
        AdvancedDraft adv = editor.advanced;
        boolean locked = editor.busy() || editor.gizmo.dragging();
        boolean hasSelection = editor.selection != null && editor.selection.bounds() != null;
        float availW = ImGui.getContentRegionAvailX();

        if (editor.tool == EditorState.Tool.FLUID) {
            drawFluid(editor, adv, locked, hasSelection, availW, compact);
        } else {
            drawExpression(editor, renderer, adv, locked, hasSelection, availW, compact);
        }

        if (editor.preview != null) {
            ImGui.separator();
            PanelWidgets.editPreviewSection(editor, compact);
        }
    }

    private void drawExpression(
            EditorState editor,
            ImGuiRenderer renderer,
            AdvancedDraft adv,
            boolean locked,
            boolean hasSelection,
            float availW,
            boolean compact) {
        syncString(formulaInput, adv.formula);
        syncString(positiveInput, adv.positive);
        syncString(negativeInput, adv.negative);
        seedInput.set(adv.seed);

        PanelWidgets.sectionHeader("表达式笔刷");
        PanelWidgets.textWrappedColored(
                PanelWidgets.COL_TEXT_MUTED,
                "正值取 A，负值取 B，零值跳过。变量: x y z 绝对 · dx dy dz 局部 · d 距离 · r 半径 · n 噪声(0..1)。运算符: + - * / % > < >= <= == != && || ? :");

        float presetW = Math.max(44f, (availW - 12f) / 4f);
        for (int i = 0; i < PRESETS.length; i++) {
            if (i > 0) {
                ImGui.sameLine(0f, 4f);
            }
            if (PanelWidgets.toggleButton(PRESETS[i][0] + "##exp_pre_" + i, presetW,
                    PRESETS[i][1].equals(adv.formula), !locked)) {
                adv.formula = PRESETS[i][1];
                formulaInput.set(adv.formula);
                adv.changed();
            }
        }

        if (PanelWidgets.textInput("表达式公式", "##exp_formula", "如 d > r ? 0 : (x + z) % 2 == 0 ? 1 : -1",
                formulaInput, !locked)) {
            adv.formula = formulaInput.get();
            adv.changed();
        }

        if (pickerA.field("正值材质 A (> 0)", "exp_pos", "如 minecraft:quartz_block",
                positiveInput, renderer, !locked, compact)) {
            adv.positive = positiveInput.get();
            adv.changed();
        }
        if (pickerB.field("负值材质 B (< 0)", "exp_neg", "如 minecraft:black_concrete",
                negativeInput, renderer, !locked, compact)) {
            adv.negative = negativeInput.get();
            adv.changed();
        }

        if (intSlider("笔刷半径 (r)", "##exp_radius", adv.radius, 0, 31, !locked)) {
            adv.radius = sliderBuf[0];
            adv.changed();
        }
        if (intSlider("噪声尺度", "##exp_scale", adv.scale, 1, 64, !locked)) {
            adv.scale = sliderBuf[0];
            adv.changed();
        }

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "噪声种子");
        if (locked) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            ImGui.setNextItemWidth(availW);
            if (ImGui.inputInt("##exp_seed", seedInput, 1, 10) && !locked) {
                adv.seed = seedInput.get();
                adv.changed();
            }
        } finally {
            ImGui.popStyleVar();
            if (locked) {
                ImGui.endDisabled();
            }
        }

        if (checkbox("使用选区筛选##exp_filter", adv.useFilter, !locked)) {
            adv.useFilter = !adv.useFilter;
            adv.changed();
        }

        drawActionRow(adv, locked, hasSelection, availW, "计算预览##exp_go", "清除落点##exp_clr");
        PanelWidgets.textWrappedColored(
                PanelWidgets.COL_TEXT_MUTED,
                adv.points.isEmpty()
                        ? "未落点时直接对当前选区求值；左键落笔松开自动预览"
                        : "已记录 " + adv.points.size() + " 个落点，松开自动预览");
    }

    private void drawFluid(
            EditorState editor,
            AdvancedDraft adv,
            boolean locked,
            boolean hasSelection,
            float availW,
            boolean compact) {
        PanelWidgets.sectionHeader("流体模拟");
        float halfW = Math.max(60f, (availW - 4f) * 0.5f);
        if (PanelWidgets.toggleButton("水流##fld_water", halfW, !adv.lava, !locked)) {
            if (adv.lava) {
                adv.lava = false;
                adv.changed();
            }
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("熔岩##fld_lava", halfW, adv.lava, !locked)) {
            if (!adv.lava) {
                adv.lava = true;
                adv.renew = false;
                adv.changed();
            }
        }

        if (intSlider("扩散步数", "##fld_steps", adv.steps, 1, 64, !locked)) {
            adv.steps = sliderBuf[0];
            adv.changed();
        }
        if (intSlider("横向衰减上限", "##fld_reach", adv.reach, 1, 7, !locked)) {
            adv.reach = sliderBuf[0];
            adv.changed();
        }

        if (checkbox("起点生成源头##fld_source", adv.source, !locked)) {
            adv.source = !adv.source;
            adv.changed();
        }
        if (!adv.lava && checkbox("无限水规则 (仅水)##fld_renew", adv.renew, !locked)) {
            adv.renew = !adv.renew;
            adv.changed();
        }
        if (checkbox("横向需要底部支撑##fld_sup", adv.supported, !locked)) {
            adv.supported = !adv.supported;
            adv.changed();
        }
        if (checkbox("起点贴附点击面##fld_face", adv.onFace, !locked)) {
            adv.onFace = !adv.onFace;
            adv.changed();
        }
        if (checkbox("使用选区筛选##fld_filter", adv.useFilter, !locked)) {
            adv.useFilter = !adv.useFilter;
            adv.changed();
        }

        PanelWidgets.textWrappedColored(
                PanelWidgets.COL_WARNING,
                "仅写入当前选区内；确认后自然流动可能越界且不计入本次撤销。");

        drawActionRow(adv, locked, hasSelection, availW, "计算预览##fld_go", "清除起点##fld_clr");
        PanelWidgets.textWrappedColored(
                PanelWidgets.COL_TEXT_MUTED,
                adv.points.isEmpty()
                        ? "未落点时读取选区内已有源头；左键落点松开自动预览"
                        : "已放置 " + adv.points.size() + " 个流体起点");
    }

    private static void drawActionRow(
            AdvancedDraft adv, boolean locked, boolean hasSelection, float availW, String goLabel, String clrLabel) {
        float halfW = Math.max(60f, (availW - 4f) * 0.5f);
        if (PanelWidgets.accentButton(goLabel, halfW, !locked && hasSelection)) {
            adv.preview();
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton(clrLabel, halfW, false, !locked && !adv.points.isEmpty())) {
            adv.clear();
        }
        if (!hasSelection) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "请先建立选区后再计算预览");
        }
    }

    private boolean intSlider(String label, String id, int value, int min, int max, boolean enabled) {
        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, label);
        sliderBuf[0] = Mth.clamp(value, min, max);
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        try {
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
            return ImGui.sliderInt(id, sliderBuf, min, max) && enabled;
        } finally {
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
    }

    private static boolean checkbox(String label, boolean value, boolean enabled) {
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        try {
            return ImGui.checkbox(label, value) && enabled;
        } finally {
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
    }

    private static void syncString(ImString target, String source) {
        String safe = source == null ? "" : source;
        if (!safe.equals(target.get())) {
            target.set(safe);
        }
    }
}
