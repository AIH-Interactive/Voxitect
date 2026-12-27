// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.flag.ImGuiStyleVar;
import imgui.type.ImInt;
import imgui.type.ImString;
import net.minecraft.util.Mth;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import top.aihmc.voxitect.protocol.Tool;

/** Remote advanced tool selector, parameter controls, and guidance. Independent of WorldEdit classes. */
final class RemoteToolPanel {
    private static final String[] COMBINE_IDS = {"replace", "add", "subtract", "intersect"};
    private static final String[] COMBINE_LABELS = {"替换", "并集", "差集", "交集"};

    private final int[] sliderBuf = new int[1];
    private final ImInt seedBuf = new ImInt();
    private final ImString formulaBuf = new ImString(512);
    private String lastSyncedFormula;

    RemoteToolPanel() {}

    boolean drawSelector(RemoteEditor editor, boolean compact) {
        RemoteTools tools = editor.tools;
        List<Tool.Group> groups = allowedGroups(tools);
        if (groups.isEmpty()) {
            return false;
        }
        if (!tools.allowed(tools.tool)) {
            Tool fallback = firstTool(tools, groups.get(0));
            if (fallback != null) {
                tools.choose(fallback);
            }
        }

        RemotePanel.textColored(RemotePanel.COL_TEXT_SECONDARY, "工具");
        boolean disabled = editor.busy;
        if (disabled) {
            ImGui.beginDisabled(true);
        }
        try {
            float availW = ImGui.getContentRegionAvailX();
            boolean split = availW >= 184f;
            float groupW = split ? Math.max(76f, availW * 0.42f - 2f) : availW;
            float toolW = split ? Math.max(88f, availW - groupW - 4f) : availW;

            ImGui.setNextItemWidth(groupW);
            if (ImGui.beginCombo("##rm_group", tools.tool.group.label)) {
                try {
                    for (Tool.Group group : groups) {
                        boolean selected = group == tools.tool.group;
                        Tool target = firstChoosableTool(tools, group);
                        boolean canPick = selected || target != null;
                        if (!canPick) {
                            ImGui.beginDisabled(true);
                        }
                        try {
                            if (ImGui.selectable(group.label, selected) && !selected && target != null) {
                                tools.choose(target);
                            }
                        } finally {
                            if (!canPick) {
                                ImGui.endDisabled();
                            }
                        }
                    }
                } finally {
                    ImGui.endCombo();
                }
            }

            if (split) {
                ImGui.sameLine(0f, 4f);
            }

            ImGui.setNextItemWidth(toolW);
            if (ImGui.beginCombo("##rm_tool", tools.tool.label)) {
                try {
                    for (Tool candidate : Tool.values()) {
                        if (candidate.group != tools.tool.group || !tools.allowed(candidate)) {
                            continue;
                        }
                        boolean selected = candidate == tools.tool;
                        boolean canPick = selected || tools.canChoose(candidate);
                        if (!canPick) {
                            ImGui.beginDisabled(true);
                        }
                        try {
                            if (ImGui.selectable(candidate.label, selected) && !selected) {
                                tools.choose(candidate);
                            }
                        } finally {
                            if (!canPick) {
                                ImGui.endDisabled();
                            }
                        }
                    }
                } finally {
                    ImGui.endCombo();
                }
            }
        } finally {
            if (disabled) {
                ImGui.endDisabled();
            }
        }
        return true;
    }

    boolean needsPrimaryBlock(RemoteEditor editor) {
        Tool t = editor.tools.tool;
        if (!editor.tools.allowed(t)) {
            return false;
        }
        if (editor.tools.standardBox()) {
            return editor.allowed("region.set") || editor.allowed("region.replace");
        }
        return switch (t) {
            case FILTER, DRAW, LINE, WALLS, PAINT, NOISE, GRADIENT, FLOOD, SCULPT, PATH, SCATTER, EXPRESSION -> true;
            default -> false;
        };
    }

    boolean needsSecondaryBlock(RemoteEditor editor) {
        Tool t = editor.tools.tool;
        if (!editor.tools.allowed(t)) {
            return false;
        }
        if (editor.tools.standardBox()) {
            return editor.allowed("region.replace");
        }
        return t == Tool.NOISE || t == Tool.GRADIENT || t == Tool.EXPRESSION;
    }

    String primaryBlockLabel(Tool t) {
        return switch (t) {
            case FILTER -> "筛选方块 (Alt 取样)";
            case NOISE -> "方块 A (Alt 取样)";
            case GRADIENT -> "起始方块 (Alt 取样)";
            case EXPRESSION -> "正值方块 (>0, Alt 取样)";
            default -> "目标方块 (Alt 取样)";
        };
    }

    String secondaryBlockLabel(Tool t) {
        return switch (t) {
            case NOISE -> "方块 B (Shift+Alt 取样)";
            case GRADIENT -> "目标方块 (Shift+Alt 取样)";
            case EXPRESSION -> "负值方块 (<0, Shift+Alt 取样)";
            default -> "替换源方块 (Shift+Alt 取样)";
        };
    }

    void drawParams(RemoteEditor editor, boolean compact) {
        RemoteTools tools = editor.tools;
        Tool t = tools.tool;
        if (!tools.allowed(t)) {
            return;
        }
        boolean enabled = !editor.busy && (!editor.hasDraft() || editor.steps > 0 && t.stroke());

        boolean hasAny = t.group == Tool.Group.SELECT
                || t.group == Tool.Group.ADVANCED
                || hasAbove(t)
                || hasRadius(t)
                || hasHeight(t)
                || hasChance(t)
                || hasSeed(t)
                || t == Tool.STACK
                || supportsFreehand(t)
                || hasSkipAir(t)
                || supportsWithin(t)
                || (t.minimum > 0 && !tools.standardBox());
        if (!hasAny) {
            return;
        }

        RemotePanel.textColored(RemotePanel.COL_TEXT_SECONDARY, "工具参数");
        if (t.group == Tool.Group.ADVANCED && editor.box == null) {
            RemotePanel.textWrappedColored(RemotePanel.COL_WARNING, "请先选择区域，再使用高级工具。");
        }
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        try {
            float availW = ImGui.getContentRegionAvailX();

            if (t.group == Tool.Group.SELECT) {
                ImGui.setNextItemWidth(availW);
                if (ImGui.beginCombo("##rm_combine", "组合: " + combineLabel(tools.combine))) {
                    try {
                        for (int i = 0; i < COMBINE_IDS.length; i++) {
                            boolean selected = COMBINE_IDS[i].equals(tools.combine);
                            if (ImGui.selectable(COMBINE_LABELS[i], selected) && !selected) {
                                tools.combine = COMBINE_IDS[i];
                                if (tools.standardBox()) {
                                    tools.reset();
                                }
                            }
                        }
                    } finally {
                        ImGui.endCombo();
                    }
                }
            }

            boolean above = hasAbove(t);
            boolean below = hasBelow(t);
            if (above && below) {
                float halfW = Math.max(60f, (availW - 4f) * 0.5f);
                tools.above = slider("##rm_above", tools.above, 0, 128, "上延 %d", halfW);
                ImGui.sameLine(0f, 4f);
                tools.below = slider("##rm_below", tools.below, 0, 128, "下延 %d", halfW);
            } else if (above) {
                tools.above = slider("##rm_above", tools.above, 0, 128, "上延 %d", availW);
            }

            if (t == Tool.EXPRESSION) {
                if (!Objects.equals(tools.formula, lastSyncedFormula)) {
                    formulaBuf.set(tools.formula == null ? "" : tools.formula);
                    lastSyncedFormula = tools.formula;
                }
                RemotePanel.textColored(RemotePanel.COL_TEXT_SECONDARY, "表达式 (0 跳过)");
                ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
                try {
                    ImGui.setNextItemWidth(availW);
                    if (ImGui.inputText("##rm_formula", formulaBuf)) {
                        tools.formula = formulaBuf.get();
                        lastSyncedFormula = tools.formula;
                    }
                } finally {
                    ImGui.popStyleVar();
                }
                RemotePanel.textWrappedColored(
                        RemotePanel.COL_TEXT_MUTED,
                        "变量: x y z / dx dy dz / d r noise");
            }

            if (hasRadius(t)) {
                int maxRadius = t == Tool.EXPRESSION ? 31 : 32;
                tools.radius = slider("##rm_radius", tools.radius, 0, maxRadius, "半径 %d", availW);
            }

            if (t == Tool.EXPRESSION) {
                tools.scale = slider("##rm_scale", tools.scale, 1, 1024, "缩放 %d", availW);
            }

            if (t == Tool.FLUID) {
                if (ImGui.checkbox("岩浆模式##rm_lava", tools.lava)) {
                    tools.lava = !tools.lava;
                    if (tools.lava) {
                        tools.renew = false;
                    }
                }
                tools.fluidSteps = slider("##rm_fsteps", tools.fluidSteps, 1, 64, "步数 %d", availW);
                tools.reach = slider("##rm_freach", tools.reach, 1, 7, "扩散 %d", availW);
                if (ImGui.checkbox("放置源头##rm_fsource", tools.source)) {
                    tools.source = !tools.source;
                }
                if (!tools.lava) {
                    if (ImGui.checkbox("无限水源##rm_frenew", tools.renew)) {
                        tools.renew = !tools.renew;
                    }
                }
                if (ImGui.checkbox("仅支撑面##rm_fsupport", tools.supported)) {
                    tools.supported = !tools.supported;
                }
            }

            if (hasHeight(t)) {
                tools.height = slider("##rm_height", tools.height, -12, 12, "高度 %d", availW);
            }

            if (hasChance(t)) {
                tools.chance = slider("##rm_chance", tools.chance, 0, 100, "概率 %d%%", availW);
            }

            if (hasSeed(t)) {
                seedBuf.set(tools.seed);
                ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
                try {
                    ImGui.setNextItemWidth(availW);
                    if (ImGui.inputInt("##rm_seed", seedBuf, 1, 10)) {
                        tools.seed = seedBuf.get();
                    }
                } finally {
                    ImGui.popStyleVar();
                }
                if (ImGui.isItemHovered()) {
                    ImGui.setTooltip("随机种子");
                }
            }

            if (t == Tool.STACK) {
                tools.count = slider("##rm_count", tools.count, 1, 32, "堆叠 %d 次", availW);
            }

            if (supportsFreehand(t)) {
                if (ImGui.checkbox("手绘轨迹##rm_freehand", tools.freehand)) {
                    tools.freehand = !tools.freehand;
                    tools.reset();
                }
                if (!tools.freehand && supportsBezier(t)) {
                    if (availW >= 184f) {
                        ImGui.sameLine(0f, 8f);
                    }
                    if (ImGui.checkbox("贝塞尔##rm_bezier", tools.bezier)) {
                        tools.bezier = !tools.bezier;
                    }
                }
            }

            if (hasRotateMirror(t)) {
                if (editor.allowed("clipboard.rotate")) {
                    tools.turns = slider("##rm_turns", tools.turns, 0, 3, "旋转 %d×90°", availW);
                }
                if (editor.allowed("clipboard.flip")) {
                    if (ImGui.checkbox("镜像翻转##rm_mirror", tools.mirror)) {
                        tools.mirror = !tools.mirror;
                    }
                }
            }
            if (hasSkipAir(t)) {
                if (ImGui.checkbox("跳过空气##rm_skipair", tools.skipAir)) {
                    tools.skipAir = !tools.skipAir;
                }
            }

            if (supportsWithin(t)) {
                boolean disableWithin = editor.box == null && !tools.within;
                if (disableWithin) {
                    ImGui.beginDisabled(true);
                }
                try {
                    if (ImGui.checkbox("仅在选区内##rm_within", tools.within)) {
                        tools.within = !tools.within;
                    }
                } finally {
                    if (disableWithin) {
                        ImGui.endDisabled();
                    }
                }
            }

            if ((t.minimum > 0 && !tools.standardBox()) || t == Tool.FLUID) {
                if (ImGui.checkbox("面外放置##rm_onface", tools.onFace)) {
                    tools.onFace = !tools.onFace;
                }
            }
        } finally {
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
    }

    void drawActions(RemoteEditor editor, boolean compact) {
        RemoteTools tools = editor.tools;
        Tool t = tools.tool;
        if (!tools.allowed(t)) {
            return;
        }
        float availW = ImGui.getContentRegionAvailX();

        if (editor.allowed("clipboard.copy") && (t.group == Tool.Group.CLIPBOARD || t.readsClipboard())) {
            boolean canCopy = !editor.busy && editor.box != null && !editor.hasDraft();
            if (RemotePanel.actionButton("复制当前选区##rm_copy", availW, canCopy)) {
                editor.copy();
            }
        }

        if (tools.standardBox()) {
            return;
        }

        if (t.minimum > 0) {
            String pts = tools.points.size() + " / 最少 " + t.minimum;
            int color = tools.points.size() >= t.minimum ? RemotePanel.COL_SUCCESS : RemotePanel.COL_TEXT_SECONDARY;
            RemotePanel.keyValueRow("控制点", pts, color);
        } else if (t == Tool.FLUID) {
            String pts = tools.points.isEmpty() ? "0 (选区源头)" : tools.points.size() + " 个";
            int color = tools.points.isEmpty() ? RemotePanel.COL_TEXT_SECONDARY : RemotePanel.COL_SUCCESS;
            RemotePanel.keyValueRow("流体源点", pts, color);
        }

        float halfW = Math.max(60f, (availW - 4f) * 0.5f);
        String submitLabel = t.group == Tool.Group.SELECT ? "应用选区##rm_submit" : "生成预览##rm_submit";
        if (t.minimum > 0 || t == Tool.FLUID) {
            if (RemotePanel.actionButton(compact ? "清空点##rm_pts_clear" : "清空控制点##rm_pts_clear",
                    halfW, !editor.busy && !tools.points.isEmpty())) {
                tools.reset();
            }
            ImGui.sameLine(0f, 4f);
            if (RemotePanel.accentButton(submitLabel, halfW, tools.canSubmit())) {
                tools.submit();
            }
        } else {
            if (RemotePanel.accentButton(submitLabel, availW, tools.canSubmit())) {
                tools.submit();
            }
        }
    }

    void drawGuide(RemoteEditor editor) {
        RemoteTools tools = editor.tools;
        Tool t = tools.tool;
        if (!tools.allowed(t)) {
            return;
        }
        String guide;
        if (tools.standardBox()) {
            guide = "左键点击或拖选长方体，拖动彩轴调整；Alt 取样。";
        } else if (t == Tool.EXPRESSION) {
            guide = "左键按住拖动画笔，空点点击“生成预览”作用于全选区；按 Enter 确认写入。";
        } else if (t == Tool.FLUID) {
            guide = "左键点击布点，空点读取选区现有源头。自然流动可能越界且不计入撤销。";
        } else if (t.minimum == 0) {
            guide = t.group == Tool.Group.SELECT
                    ? "基于当前选区执行，点击上方按钮应用选区。"
                    : "基于当前选区执行，点击上方按钮生成预览，按 Enter 确认写入。";
        } else if (tools.collectStroke()) {
            if (t.group == Tool.Group.SELECT) {
                guide = "左键按住拖动绘制，松开应用选区。";
            } else if (t.stroke()) {
                guide = "左键按住拖动生成预览，松开结束本步，可连续绘制并撤销单步；按 Enter 确认写入。";
            } else {
                guide = "左键按住拖动轨迹，松开仅生成预览，按 Enter 才确认写入。";
            }
        } else if (t.minimum == 1) {
            guide = t.group == Tool.Group.SELECT
                    ? "左键点击目标位置应用选区；可勾选“面外放置”。"
                    : "左键点击目标位置生成预览，按 Enter 确认写入；可勾选“面外放置”。";
        } else {
            guide = t.group == Tool.Group.SELECT
                    ? "左键依次点选至少 " + t.minimum + " 个控制点，可撤销控制点，按 Enter 或点击按钮应用选区。"
                    : "左键依次点选至少 " + t.minimum + " 个控制点，可撤销控制点，点击按钮生成预览，按 Enter 确认写入。";
        }
        RemotePanel.textWrappedColored(RemotePanel.COL_TEXT_MUTED, guide);
    }

    private int slider(String id, int value, int min, int max, String format, float width) {
        sliderBuf[0] = Mth.clamp(value, min, max);
        ImGui.setNextItemWidth(width);
        if (ImGui.sliderInt(id, sliderBuf, min, max, format)) {
            return Mth.clamp(sliderBuf[0], min, max);
        }
        return value;
    }

    private static List<Tool.Group> allowedGroups(RemoteTools tools) {
        List<Tool.Group> result = new ArrayList<>();
        for (Tool.Group group : Tool.Group.values()) {
            if (firstTool(tools, group) != null) {
                result.add(group);
            }
        }
        return result;
    }

    private static Tool firstTool(RemoteTools tools, Tool.Group group) {
        for (Tool t : Tool.values()) {
            if (t.group == group && tools.allowed(t)) {
                return t;
            }
        }
        return null;
    }

    private static Tool firstChoosableTool(RemoteTools tools, Tool.Group group) {
        for (Tool t : Tool.values()) {
            if (t.group == group && tools.canChoose(t)) {
                return t;
            }
        }
        return null;
    }

    private static String combineLabel(String combine) {
        for (int i = 0; i < COMBINE_IDS.length; i++) {
            if (COMBINE_IDS[i].equals(combine)) {
                return COMBINE_LABELS[i];
            }
        }
        return "替换";
    }

    private static boolean hasAbove(Tool t) {
        return t == Tool.CYLINDER || t == Tool.ELLIPSOID || t == Tool.POLYGON || t == Tool.LASSO || t == Tool.TRACE;
    }

    private static boolean hasBelow(Tool t) {
        return t == Tool.CYLINDER || t == Tool.POLYGON || t == Tool.LASSO || t == Tool.TRACE;
    }

    private static boolean hasRadius(Tool t) {
        return (t.group == Tool.Group.BRUSH && t != Tool.FLOOD)
                || t.group == Tool.Group.TERRAIN
                || t == Tool.DRAW || t == Tool.ERASE || t == Tool.LINE
                || t == Tool.PATH || t == Tool.SCATTER || t == Tool.EXPRESSION;
    }

    private static boolean hasHeight(Tool t) {
        return t == Tool.RAISE || t == Tool.SLOPE;
    }

    private static boolean hasChance(Tool t) {
        return t == Tool.PAINT || t == Tool.NOISE || t == Tool.GRADIENT || t == Tool.SCATTER || t == Tool.STAMP;
    }

    private static boolean hasSeed(Tool t) {
        return t == Tool.NOISE || t == Tool.SCATTER || t == Tool.STAMP || t == Tool.PAINT || t == Tool.EXPRESSION;
    }

    private static boolean supportsFreehand(Tool t) {
        return t.group == Tool.Group.PATH;
    }

    private static boolean supportsBezier(Tool t) {
        return t == Tool.PATH || t == Tool.ROAD || t == Tool.SWEEP;
    }

    private static boolean hasRotateMirror(Tool t) {
        return t == Tool.PASTE || t == Tool.STAMP || t == Tool.MOVE;
    }

    private static boolean hasSkipAir(Tool t) {
        return t.readsClipboard() || t == Tool.MOVE;
    }

    private static boolean supportsWithin(Tool t) {
        return t == Tool.WAND
                || (t.group != Tool.Group.SELECT
                        && t.group != Tool.Group.ADVANCED
                        && t != Tool.WALLS && t != Tool.HOLLOW
                        && t != Tool.CUT && t != Tool.MOVE && t != Tool.STACK);
    }
}
