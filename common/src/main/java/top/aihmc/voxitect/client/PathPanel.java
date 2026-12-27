// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import imgui.flag.ImGuiStyleVar;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.function.IntConsumer;
import top.aihmc.voxitect.world.PathCurve;
import top.aihmc.voxitect.world.PathOps;

/** Inspector panel for F10 path, surface, lettering, and rotational modeling tools. */
final class PathPanel {
    private static final String[] TURN_LABELS = {"0°", "90°", "180°", "270°"};

    private final BlockPicker blockPicker = new BlockPicker();
    private final ImString materialInput = new ImString(256);
    private final ImString stripeInput = new ImString(256);
    private final ImString foundationInput = new ImString(256);
    private final ImString nodeMaterialInput = new ImString(256);
    private final ImString textInput = new ImString(128);
    private final ImString fontInput = new ImString(128);

    private final ImInt nodeX = new ImInt(0);
    private final ImInt nodeY = new ImInt(64);
    private final ImInt nodeZ = new ImInt(0);
    private final ImInt nodeRadius = new ImInt(4);
    private final ImInt nodeRoll = new ImInt(0);
    private final ImInt defaultRadius = new ImInt(4);
    private final ImInt defaultRoll = new ImInt(0);
    private final ImInt sag = new ImInt(15);
    private final ImInt supportDepth = new ImInt(0);
    private final ImInt columns = new ImInt(3);
    private final ImInt degrees = new ImInt(360);
    private final ImInt copies = new ImInt(3);
    private final ImInt exponent = new ImInt(20);
    private final ImInt textSize = new ImInt(12);

    private boolean nodeEditing = false;

    PathPanel() {}

    void draw(EditorState editor, ImGuiRenderer renderer, boolean compact) {
        PathDraft path = editor.path;
        boolean locked = editor.busy() || editor.gizmo.dragging();
        syncInputs(editor, path);

        drawModeSection(path, locked);
        ImGui.separator();
        drawQuickControls(editor, path, locked);
        if (path.mode == PathOps.Mode.ROAD) {
            ImGui.separator();
            drawRoadBlueprintSection(editor, path, locked);
        }
        ImGui.separator();
        drawNodeSection(path, renderer, locked, compact);
        ImGui.separator();
        drawParamsSection(path, renderer, locked, compact);
        ImGui.separator();
        drawPreviewSection(editor, path, locked, compact);
    }

    private void syncInputs(EditorState editor, PathDraft path) {
        syncString(materialInput, path.material);
        syncString(stripeInput, path.stripe);
        syncString(foundationInput, path.foundation);
        syncString(textInput, path.text);
        syncString(fontInput, path.font);

        defaultRadius.set(path.radius);
        defaultRoll.set(path.roll);
        sag.set(path.sag);
        supportDepth.set(path.supportDepth);
        columns.set(path.columns);
        degrees.set(path.degrees);
        copies.set(path.copies);
        exponent.set(path.exponent);
        textSize.set(path.size);

        PathCurve.Node current = path.current();
        if (current != null && (!nodeEditing || editor.gizmo.dragging())) {
            BlockVector3 p = current.position();
            nodeX.set(p.getX());
            nodeY.set(p.getY());
            nodeZ.set(p.getZ());
            nodeRadius.set((int) Math.round(current.radius()));
            nodeRoll.set((int) Math.round(current.roll()));
            syncString(nodeMaterialInput, current.material());
        }
    }

    private static void syncString(ImString target, String value) {
        String safe = value == null ? "" : value;
        if (!target.get().equals(safe)) {
            target.set(safe);
        }
    }

    private void drawModeSection(PathDraft path, boolean locked) {
        PanelWidgets.sectionHeader("路径与建模模式");
        if (locked) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
            if (ImGui.beginCombo("##path_mode", path.mode.label)) {
                try {
                    for (PathOps.Mode m : PathOps.Mode.values()) {
                        boolean selected = path.mode == m;
                        if (ImGui.selectable(m.label + "##pm_" + m.name(), selected)) {
                            path.mode(m);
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
            if (locked) {
                ImGui.endDisabled();
            }
        }
        PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_SECONDARY, modeHint(path.mode));
    }

    private void drawQuickControls(EditorState editor, PathDraft path, boolean locked) {
        PanelWidgets.sectionHeader("交互与控制");
        float availW = ImGui.getContentRegionAvailX();
        float halfW = Math.max(60f, (availW - 4f) * 0.5f);

        if (PanelWidgets.toggleButton("控制点##path_ctrl", halfW, !path.freehand, !locked)) {
            if (path.freehand) {
                path.hand(false);
            }
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("手绘延伸##path_hand", halfW, path.freehand, !locked)) {
            if (!path.freehand) {
                path.hand(true);
            }
        }

        if (PanelWidgets.toggleButton("全局轴##path_global", halfW, !path.local, !locked)) {
            path.local = false;
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("局部轴##path_local", halfW, path.local, !locked)) {
            path.local = true;
        }

        if (PanelWidgets.toggleButton("恢复上次控制点##path_restore", availW, false, !locked && path.saved != null)) {
            path.restore();
        }
    }

    private void drawRoadBlueprintSection(EditorState editor, PathDraft path, boolean locked) {
        PanelWidgets.sectionHeader("蓝图路面 (可选)");
        PanelWidgets.textWrappedColored(
                PanelWidgets.COL_TEXT_MUTED,
                "先在蓝图库选单层奇数宽蓝图后切本工具，沿 Z 循环");

        float availW = ImGui.getContentRegionAvailX();
        String selectedName = editor.library.selected != null ? editor.library.selected.name() : "未选中";
        PanelWidgets.keyValueRow("图库当前", selectedName,
                editor.library.selected != null ? PanelWidgets.COL_TEXT_PRIMARY : PanelWidgets.COL_TEXT_MUTED);

        if (path.profile != null) {
            PanelWidgets.keyValueRow("路面来源", path.profile.entry().path(), PanelWidgets.COL_ACCENT_TEXT);
            float halfW = Math.max(60f, (availW - 4f) * 0.5f);
            if (PanelWidgets.toggleButton("重新读取##road_bp_use", halfW, false, !locked)) {
                path.useSelected();
            }
            ImGui.sameLine(0f, 4f);
            if (PanelWidgets.toggleButton("分离蓝图##road_bp_detach", halfW, false, !locked)) {
                path.detach();
            }
        } else {
            if (PanelWidgets.toggleButton("使用已选蓝图路面##road_bp_use", availW, false, !locked)) {
                path.useSelected();
            }
        }
    }

    private void drawNodeSection(PathDraft path, ImGuiRenderer renderer, boolean locked, boolean compact) {
        int total = path.nodes.size();
        String title = total > 0 && path.active >= 0
                ? "当前控制点 (" + (path.active + 1) + "/" + total + ")"
                : "当前控制点 (0)";
        PanelWidgets.sectionHeader(title);

        float availW = ImGui.getContentRegionAvailX();
        float quarterW = Math.max(44f, (availW - 12f) * 0.25f);
        boolean hasCurrent = path.current() != null;

        if (PanelWidgets.toggleButton("上一个##pn_prev", quarterW, false, !locked && path.active > 0)) {
            path.select(path.active - 1);
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("下一个##pn_next", quarterW, false,
                !locked && path.active >= 0 && path.active + 1 < total)) {
            path.select(path.active + 1);
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("插入##pn_ins", quarterW, false,
                !locked && path.active >= 0 && path.active + 1 < total && total < 1024)) {
            path.insert();
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("删除##pn_del", quarterW, false, !locked && hasCurrent)) {
            path.remove();
        }

        if (!hasCurrent) {
            nodeEditing = false;
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "左键点击视口添加控制点");
            return;
        }

        boolean activeNow = false;
        boolean edited = false;
        boolean deactivated = false;

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "点坐标 XYZ");
        if (locked) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            float itemW = Math.max(44f, (availW - 8f) / 3f);

            ImGui.setNextItemWidth(itemW);
            edited |= ImGui.inputInt("##pn_x", nodeX, 0, 0);
            activeNow |= ImGui.isItemActive();
            deactivated |= ImGui.isItemDeactivatedAfterEdit();

            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(itemW);
            edited |= ImGui.inputInt("##pn_y", nodeY, 0, 0);
            activeNow |= ImGui.isItemActive();
            deactivated |= ImGui.isItemDeactivatedAfterEdit();

            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(itemW);
            edited |= ImGui.inputInt("##pn_z", nodeZ, 0, 0);
            activeNow |= ImGui.isItemActive();
            deactivated |= ImGui.isItemDeactivatedAfterEdit();
        } finally {
            ImGui.popStyleVar();
            if (locked) {
                ImGui.endDisabled();
            }
        }

        if (path.mode.sweep() || path.mode == PathOps.Mode.SUPER) {
            float halfW = Math.max(60f, (availW - 4f) * 0.5f);
            PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "当前点半径 (0–32) / 滚转 (±1440°)");
            if (locked) {
                ImGui.beginDisabled(true);
            }
            ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
            try {
                ImGui.setNextItemWidth(halfW);
                edited |= ImGui.inputInt("##pn_rad", nodeRadius, 1, 4);
                activeNow |= ImGui.isItemActive();
                deactivated |= ImGui.isItemDeactivatedAfterEdit();

                ImGui.sameLine(0f, 4f);
                ImGui.setNextItemWidth(halfW);
                edited |= ImGui.inputInt("##pn_roll", nodeRoll, 5, 15);
                activeNow |= ImGui.isItemActive();
                deactivated |= ImGui.isItemDeactivatedAfterEdit();
            } finally {
                ImGui.popStyleVar();
                if (locked) {
                    ImGui.endDisabled();
                }
            }
        }

        boolean matPicked = false;
        if (path.mode.sweep()) {
            boolean matChanged = blockPicker.field("当前点材料覆盖", "pn_mat", "留空沿用主材质",
                    nodeMaterialInput, renderer, !locked, compact);
            activeNow |= ImGui.isItemActive();
            deactivated |= ImGui.isItemDeactivatedAfterEdit();
            if (matChanged) {
                edited = true;
                if (!ImGui.isItemActive()) {
                    matPicked = true;
                }
            }
            if (!PanelWidgets.isBlank(nodeMaterialInput.get())
                    && PanelWidgets.toggleButton("清空材料覆盖##pn_mat_clr", availW, false, !locked)) {
                nodeMaterialInput.set("");
                edited = true;
                matPicked = true;
            }
        }

        nodeEditing = activeNow;
        if (edited && !locked) {
            int r = clamp(nodeRadius.get(), 0, 32);
            int rl = clamp(nodeRoll.get(), -1440, 1440);
            nodeRadius.set(r);
            nodeRoll.set(rl);
            path.update(BlockVector3.at(nodeX.get(), nodeY.get(), nodeZ.get()), r, rl, nodeMaterialInput.get());
        }
        if ((deactivated || matPicked) && !locked) {
            path.preview();
        }
    }

    private void drawParamsSection(PathDraft path, ImGuiRenderer renderer, boolean locked, boolean compact) {
        PanelWidgets.sectionHeader("参数与材质");
        PathOps.Mode mode = path.mode;

        if (mode.sweep()) {
            drawCurveCombo(path, locked);
            if (path.kind == PathCurve.Kind.CATENARY) {
                if (intField("悬链垂度 (1–100)", "##p_sag", sag, 1, 5, !locked, v -> {
                    path.sag = clamp(v, 1, 100);
                    path.changed();
                })) {
                    path.preview();
                }
            }
        }

        if (mode.sweep() || mode == PathOps.Mode.SUPER) {
            if (intField("新点默认半径 (0–32)", "##p_def_rad", defaultRadius, 1, 4, !locked, v -> {
                path.radius = clamp(v, 0, 32);
            })) {
                // Default new-point parameter only affects subsequent points.
            }
            if (intField("新点默认滚转 (±1440°)", "##p_def_roll", defaultRoll, 5, 15, !locked, v -> {
                path.roll = clamp(v, -1440, 1440);
            })) {
                // Default new-point parameter only affects subsequent points.
            }
        }

        if (mode == PathOps.Mode.PATCH) {
            if (intField("曲面网格列数 (2–8)", "##p_cols", columns, 1, 2, !locked, v -> {
                path.columns = clamp(v, 2, 8);
                path.changed();
            })) {
                path.preview();
            }
        }

        if (mode == PathOps.Mode.LATHE || mode == PathOps.Mode.ARRAY || mode == PathOps.Mode.TWIST) {
            String degLabel = switch (mode) {
                case LATHE -> "回转角度 (±1440°)";
                case ARRAY -> "旋转步进角度 (±1440°)";
                default -> "扭转总角度 (±1440°)";
            };
            if (intField(degLabel, "##p_deg", degrees, 15, 45, !locked, v -> {
                path.degrees = clamp(v, -1440, 1440);
                path.changed();
            })) {
                path.preview();
            }
        }

        if (mode == PathOps.Mode.ARRAY) {
            if (intField("复制份数 (1–256)", "##p_copies", copies, 1, 8, !locked, v -> {
                path.copies = clamp(v, 1, 256);
                path.changed();
            })) {
                path.preview();
            }
        }

        if (mode == PathOps.Mode.SUPER) {
            if (intField("超二次幂次 (1–100，即 0.1–10)", "##p_exp", exponent, 1, 5, !locked, v -> {
                path.exponent = clamp(v, 1, 100);
                path.changed();
            })) {
                path.preview();
            }
        }

        if (mode == PathOps.Mode.TEXT) {
            drawTextParams(path, locked);
        }

        drawCheckboxes(path, locked);

        if (mode.sweep()) {
            if (intField("向下支撑深度 (0–128)", "##p_sup_d", supportDepth, 1, 8, !locked, v -> {
                path.supportDepth = clamp(v, 0, 128);
                path.changed();
            })) {
                path.preview();
            }
            if (path.supportDepth > 0) {
                drawBlockField(path, "支撑材料", "p_found", "如 minecraft:stone",
                        foundationInput, renderer, locked, compact, v -> path.foundation = v);
            }
        }

        if (!mode.transform() && (mode != PathOps.Mode.ROAD || path.profile == null)) {
            drawBlockField(path, "主材质", "p_mat", "如 minecraft:gray_concrete",
                    materialInput, renderer, locked, compact, v -> path.material = v);
            if (mode == PathOps.Mode.ROAD) {
                drawBlockField(path, "中线材质", "p_stripe", "如 minecraft:white_concrete",
                        stripeInput, renderer, locked, compact, v -> path.stripe = v);
            }
        }
    }

    private void drawCurveCombo(PathDraft path, boolean locked) {
        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "曲线类型");
        if (locked) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
            if (ImGui.beginCombo("##p_curve", path.kind.label)) {
                try {
                    for (PathCurve.Kind k : PathCurve.Kind.values()) {
                        boolean selected = path.kind == k;
                        if (ImGui.selectable(k.label + "##pk_" + k.name(), selected)) {
                            if (path.kind != k) {
                                path.kind = k;
                                path.changed();
                                path.preview();
                            }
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
            if (locked) {
                ImGui.endDisabled();
            }
        }
    }

    private void drawTextParams(PathDraft path, boolean locked) {
        if (PanelWidgets.textInput("文字内容 (1–128 字符)", "##p_text", "输入文字", textInput, !locked)) {
            path.text = textInput.get();
            path.changed();
        }
        if (ImGui.isItemDeactivatedAfterEdit() && !locked) {
            path.preview();
        }

        if (PanelWidgets.textInput("字体名称", "##p_font", "如 Noto Sans SC", fontInput, !locked)) {
            path.font = fontInput.get();
            path.changed();
        }
        if (ImGui.isItemDeactivatedAfterEdit() && !locked) {
            path.preview();
        }

        if (intField("字号 (4–128)", "##p_tsize", textSize, 1, 4, !locked, v -> {
            path.size = clamp(v, 4, 128);
            path.changed();
        })) {
            path.preview();
        }

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "文字方向");
        float availW = ImGui.getContentRegionAvailX();
        float btnW = Math.max(40f, (availW - 12f) * 0.25f);
        for (int i = 0; i < 4; i++) {
            if (i > 0) {
                ImGui.sameLine(0f, 4f);
            }
            if (PanelWidgets.toggleButton(TURN_LABELS[i] + "##p_turn_" + i, btnW, path.turns == i, !locked)) {
                if (path.turns != i) {
                    path.turns = i;
                    path.changed();
                    path.preview();
                }
            }
        }
    }

    private void drawCheckboxes(PathDraft path, boolean locked) {
        PathOps.Mode mode = path.mode;
        if (locked) {
            ImGui.beginDisabled(true);
        }
        try {
            if ((mode.sweep() || mode == PathOps.Mode.FAN || mode == PathOps.Mode.MESH)
                    && ImGui.checkbox("闭合路径##p_closed", path.closed)) {
                path.closed = !path.closed;
                path.changed();
                path.preview();
            }
            if (mode.sweep() && ImGui.checkbox("锁定高度##p_lock_y", path.lockHeight)) {
                path.lockHeight = !path.lockHeight;
            }
            if (ImGui.checkbox("外侧命中##p_on_face", path.onFace)) {
                path.onFace = !path.onFace;
            }
            if (mode != PathOps.Mode.TWIST && ImGui.checkbox("保留原方块##p_keep", path.keepExisting)) {
                path.keepExisting = !path.keepExisting;
                path.changed();
                path.preview();
            }
            if ((mode == PathOps.Mode.PIPE || mode == PathOps.Mode.BOX || mode == PathOps.Mode.SUPER)
                    && ImGui.checkbox("空心##p_hollow", path.hollow)) {
                path.hollow = !path.hollow;
                path.changed();
                path.preview();
            }
            if (mode == PathOps.Mode.TEXT && ImGui.checkbox("平铺地面##p_flat", path.flat)) {
                path.flat = !path.flat;
                path.changed();
                path.preview();
            }
            if (ImGui.checkbox("启用复合遮罩##p_filter", path.useFilter)) {
                path.useFilter = !path.useFilter;
                path.changed();
                path.preview();
            }
        } finally {
            if (locked) {
                ImGui.endDisabled();
            }
        }
    }

    private void drawBlockField(
            PathDraft path, String label, String id, String hint, ImString input,
            ImGuiRenderer renderer, boolean locked, boolean compact, java.util.function.Consumer<String> assign) {
        boolean changed = blockPicker.field(label, id, hint, input, renderer, !locked, compact);
        boolean deactivated = ImGui.isItemDeactivatedAfterEdit();
        if (changed) {
            assign.accept(input.get());
            path.changed();
            if (!ImGui.isItemActive()) {
                path.preview();
            }
        } else if (deactivated && !locked) {
            path.preview();
        }
    }

    private void drawPreviewSection(EditorState editor, PathDraft path, boolean locked, boolean compact) {
        PanelWidgets.sectionHeader("预览与确认");
        float availW = ImGui.getContentRegionAvailX();
        if (PanelWidgets.accentButton("计算预览##p_preview", availW, !locked && path.ready())) {
            path.preview();
        }
        if (editor.preview != null) {
            ImGui.separator();
            PanelWidgets.editPreviewSection(editor, compact);
        } else if (!path.ready()) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "布设足够控制点后可预览或自动预览");
        }
    }

    private static boolean intField(
            String label, String id, ImInt value, int step, int stepFast, boolean enabled, IntConsumer onEdit) {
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
            deactivated = ImGui.isItemDeactivatedAfterEdit();
        } finally {
            ImGui.popStyleVar();
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
        return deactivated && enabled;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String modeHint(PathOps.Mode mode) {
        return switch (mode) {
            case ROAD -> "至少 2 点，沿路径铺设公路与中线（支持蓝图路面）";
            case STRIP -> "至少 2 点，按各点半径与滚转铺设带状面";
            case PIPE -> "至少 2 点，沿路径扫掠圆形管道";
            case BOX -> "至少 2 点，沿路径扫掠方形管道";
            case PATCH -> "按行布点（2–8 行，总点数为列数倍数），生成贝塞尔曲面";
            case FAN -> "至少 3 点，第 1 点为中心顶点，依次连成三角扇";
            case MESH -> "至少 3 点，相邻三点依次连成三角带";
            case LATHE -> "至少 3 点，第 1 点为回转轴心，后续点为轮廓折线";
            case SUPER -> "2 点定中心与轴端点（第 1 点半径=宽、滚转=倾角，第 2 点半径=高）";
            case TEXT -> "1 点定文字起点，按所选字体与方向生成方块字";
            case ARRAY -> "1 点定旋转枢轴，将当前选区绕 Y 轴旋转复制";
            case TWIST -> "1 点定扭转枢轴，将当前选区沿高度绕 Y 轴扭转";
        };
    }
}
