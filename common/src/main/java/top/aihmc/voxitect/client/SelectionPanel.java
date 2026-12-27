// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.client.EditorKeybindings.Action;
import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import imgui.flag.ImGuiStyleVar;
import imgui.type.ImInt;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.Selections;

/** Dedicated inspector panel for F2 cuboid selection editing and read-only block analysis. */
final class SelectionPanel {
    private final ImInt p1x = new ImInt(0);
    private final ImInt p1y = new ImInt(64);
    private final ImInt p1z = new ImInt(0);

    private final ImInt p2x = new ImInt(0);
    private final ImInt p2y = new ImInt(64);
    private final ImInt p2z = new ImInt(0);

    private final ImInt sizeX = new ImInt(1);
    private final ImInt sizeY = new ImInt(1);
    private final ImInt sizeZ = new ImInt(1);

    private final ImInt shiftX = new ImInt(0);
    private final ImInt shiftY = new ImInt(0);
    private final ImInt shiftZ = new ImInt(0);

    private boolean anyInputActive = false;
    private Box syncedBox = null;
    private BlockVector3 syncedPartial = null;
    private boolean syncedDraft = false;
    private boolean showStates = false;
    private int selectedStatIndex = -1;

    SelectionPanel() {}

    void draw(EditorState editor, ImGuiRenderer renderer, boolean compact) {
        syncFromState(editor);

        Selections.Snapshot snap = editor.selection;
        Box box = editor.frame();
        boolean hasCompleted = snap != null && snap.bounds() != null;
        boolean nonCuboid = hasCompleted && !snap.cuboid() && editor.frameDraft == null;

        drawSummarySection(editor, snap, box, hasCompleted, nonCuboid);
        ImGui.separator();
        drawEditSection(editor, box, nonCuboid);
        ImGui.separator();
        drawAnalysisSection(editor, renderer, hasCompleted, compact);
    }

    private void syncFromState(EditorState editor) {
        if (anyInputActive) {
            return;
        }
        Box box = editor.frame();
        BlockVector3 partial = editor.selection != null ? editor.selection.partial() : null;
        boolean hasDraft = editor.frameDraft != null;
        if (Objects.equals(box, syncedBox)
                && Objects.equals(partial, syncedPartial)
                && hasDraft == syncedDraft) {
            return;
        }
        boolean hadSelection = syncedBox != null || syncedPartial != null;
        syncedBox = box;
        syncedPartial = partial;
        syncedDraft = hasDraft;
        if (box != null) {
            setVec(box.first(), p1x, p1y, p1z);
            setVec(box.second(), p2x, p2y, p2z);
            setVec(box.size(), sizeX, sizeY, sizeZ);
        } else if (partial != null) {
            setVec(partial, p1x, p1y, p1z);
            setVec(partial, p2x, p2y, p2z);
            sizeX.set(1);
            sizeY.set(1);
            sizeZ.set(1);
        } else if (hadSelection) {
            BlockVector3 origin = BlockVector3.at(0, 64, 0);
            setVec(origin, p1x, p1y, p1z);
            setVec(origin, p2x, p2y, p2z);
            sizeX.set(1);
            sizeY.set(1);
            sizeZ.set(1);
        }
    }

    private static void setVec(BlockVector3 v, ImInt x, ImInt y, ImInt z) {
        x.set(v.getX());
        y.set(v.getY());
        z.set(v.getZ());
    }

    private void drawSummarySection(
            EditorState editor, Selections.Snapshot snap, Box box, boolean hasCompleted, boolean nonCuboid) {
        PanelWidgets.sectionHeader("选区概览");

        if (editor.frameDraft != null) {
            PanelWidgets.keyValueRow("选区状态", "草稿 (确认仅更新选区)", PanelWidgets.COL_SELECTION);
        } else if (nonCuboid) {
            String kind = snap.cells() != null ? "复合选区 (禁止矩形调整)" : "非长方体 (仅只读分析)";
            PanelWidgets.keyValueRow("选区状态", kind, PanelWidgets.COL_WARNING);
        } else if (hasCompleted) {
            PanelWidgets.keyValueRow("选区状态", "长方体选区", PanelWidgets.COL_SUCCESS);
        } else if (snap != null && snap.partial() != null) {
            PanelWidgets.keyValueRow("选区状态", "已选单点，等待第二点", PanelWidgets.COL_WARNING);
        } else {
            PanelWidgets.keyValueRow("选区状态", "无选区", PanelWidgets.COL_TEXT_MUTED);
        }

        if (box != null) {
            PanelWidgets.keyValueRow("端点 1", PanelWidgets.formatPoint(box.first()), PanelWidgets.COL_TEXT_PRIMARY);
            PanelWidgets.keyValueRow("端点 2", PanelWidgets.formatPoint(box.second()), PanelWidgets.COL_TEXT_PRIMARY);
            PanelWidgets.keyValueRow("尺寸", PanelWidgets.formatSize(box.size()), PanelWidgets.COL_TEXT_PRIMARY);
            if (nonCuboid && snap.cells() != null) {
                PanelWidgets.keyValueRow("复合选区成员", PanelWidgets.formatVolume(snap.cells().members().size()),
                        PanelWidgets.COL_SELECTION);
            } else {
                long volume = nonCuboid && snap.info() != null ? snap.info().selectedVolume() : box.volume();
                PanelWidgets.keyValueRow("体积", PanelWidgets.formatVolume(volume), PanelWidgets.COL_SELECTION);
            }
        } else if (snap != null && snap.partial() != null) {
            PanelWidgets.keyValueRow("部分点", PanelWidgets.formatPoint(snap.partial()), PanelWidgets.COL_WARNING);
        }

        PanelWidgets.keyValueRow("悬停方块", PanelWidgets.formatPoint(editor.hover),
                editor.hover != null ? PanelWidgets.COL_TEXT_PRIMARY : PanelWidgets.COL_TEXT_MUTED);

        float availW = ImGui.getContentRegionAvailX();
        if (PanelWidgets.toggleButton("取消选择 (" + Action.DESELECT.key() + ")##sel_deselect", availW, false, editor.canDeselect())) {
            editor.deselect();
        }
    }

    private void drawEditSection(EditorState editor, Box box, boolean nonCuboid) {
        PanelWidgets.sectionHeader("选框数值编辑");
        if (nonCuboid) {
            PanelWidgets.textWrappedColored(
                    PanelWidgets.COL_WARNING,
                    "当前为非长方体选区，仅支持只读分析，不可编辑或平移外框代替原形状。");
            anyInputActive = false;
            return;
        }

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_MUTED, "草稿与确认仅更新选区，不移动方块");

        boolean busy = editor.busy();
        boolean[] active = {false};

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "端点 1 (X / Y / Z)");
        boolean p1Edited = PanelWidgets.vec3Row("sel_p1", p1x, p1y, p1z, !busy, active);

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "端点 2 (X / Y / Z)");
        boolean p2Edited = PanelWidgets.vec3Row("sel_p2", p2x, p2y, p2z, !busy, active);

        if ((p1Edited || p2Edited) && !busy) {
            editor.setBox(BlockVector3.at(p1x.get(), p1y.get(), p1z.get()),
                    BlockVector3.at(p2x.get(), p2y.get(), p2z.get()));
        }

        float availW = ImGui.getContentRegionAvailX();
        if (box == null) {
            if (PanelWidgets.toggleButton("按端点建立选框草稿##sel_create", availW, false, !busy)) {
                editor.setBox(BlockVector3.at(p1x.get(), p1y.get(), p1z.get()),
                        BlockVector3.at(p2x.get(), p2y.get(), p2z.get()));
            }
        }

        boolean hasBox = box != null && !busy;
        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "从最小点改尺寸 (X / Y / Z)");
        PanelWidgets.vec3Row("sel_size", sizeX, sizeY, sizeZ, hasBox, active);
        if (PanelWidgets.toggleButton("应用尺寸##sel_resize", availW, false, hasBox)) {
            editor.resize(BlockVector3.at(sizeX.get(), sizeY.get(), sizeZ.get()));
        }

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "按偏移平移 (dX / dY / dZ)");
        PanelWidgets.vec3Row("sel_shift", shiftX, shiftY, shiftZ, hasBox, active);
        if (PanelWidgets.toggleButton("平移选框##sel_shift", availW, false, hasBox)) {
            editor.shift(BlockVector3.at(shiftX.get(), shiftY.get(), shiftZ.get()));
        }

        anyInputActive = active[0];

        float halfW = Math.max(60f, (availW - 8f) * 0.5f);
        if (PanelWidgets.accentButton("确认选框##sel_confirm", halfW, editor.canConfirm())) {
            editor.confirm();
        }
        ImGui.sameLine(0f, 8f);
        if (PanelWidgets.toggleButton("取消草稿##sel_cancel", halfW, false, !busy && editor.hasDraft())) {
            editor.cancel();
        }
    }

    private void drawAnalysisSection(
            EditorState editor, ImGuiRenderer renderer, boolean hasCompleted, boolean compact) {
        PanelWidgets.sectionHeader("只读方块分析");
        boolean busy = editor.busy();
        boolean canAnalyze = !busy && hasCompleted && !editor.hasDraft();
        float availW = ImGui.getContentRegionAvailX();

        if (PanelWidgets.accentButton("分析选区方块##sel_analyze", availW, canAnalyze)) {
            selectedStatIndex = -1;
            editor.analyze();
        }

        if (!hasCompleted) {
            PanelWidgets.textColored(PanelWidgets.COL_TEXT_MUTED, "完成选区后可统计方块分布");
            return;
        }
        if (editor.hasDraft()) {
            PanelWidgets.textColored(PanelWidgets.COL_TEXT_MUTED, "请先确认或取消选框草稿后再分析");
            return;
        }
        Selections.Distribution stats = editor.stats;
        if (stats == null) {
            return;
        }

        float halfW = Math.max(60f, (availW - 4f) * 0.5f);
        String typesLabel = "按类型 (" + stats.types().size() + ")##tab_types";
        String statesLabel = "完整状态 (" + stats.states().size() + ")##tab_states";
        if (PanelWidgets.toggleButton(typesLabel, halfW, !showStates, true)) {
            showStates = false;
            selectedStatIndex = -1;
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton(statesLabel, halfW, showStates, true)) {
            showStates = true;
            selectedStatIndex = -1;
        }

        List<Selections.Row> rows = showStates ? stats.states() : stats.types();
        if (rows.isEmpty()) {
            PanelWidgets.textColored(PanelWidgets.COL_TEXT_MUTED, "选区内无统计项");
            return;
        }
        if (selectedStatIndex >= rows.size()) {
            selectedStatIndex = -1;
        }

        float listH = compact ? 132f : 180f;
        float rowGap = 4f;
        float rowStep = BlockPicker.ICON_SIZE + rowGap;
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 6f, rowGap);
        try {
            if (ImGui.beginChild("##sel_stats_list", 0f, listH, true)) {
                float scrollY = ImGui.getScrollY();
                float viewH = Math.max(rowStep, ImGui.getWindowHeight());
                int first = Math.max(0, (int) Math.floor(scrollY / rowStep) - 1);
                int last = Math.min(rows.size() - 1, (int) Math.ceil((scrollY + viewH) / rowStep) + 1);

                if (first > 0) {
                    ImGui.dummy(0f, first * rowStep - rowGap);
                }
                for (int i = first; i <= last; i++) {
                    Selections.Row row = rows.get(i);
                    BlockCatalog.Entry entry = renderer.blocks.lookup(row.id());
                    BlockPicker.inlineIcon("##stat_ic_" + i, entry, renderer);
                    ImGui.sameLine(0f, 6f);
                    String label = entry != null
                            ? String.format(Locale.ROOT, "%,d  %s · %s##stat_%d", row.count(), entry.name(), row.id(), i)
                            : String.format(Locale.ROOT, "%,d  %s##stat_%d", row.count(), row.id(), i);
                    if (ImGui.selectable(label, selectedStatIndex == i, 0, 0f, BlockPicker.ICON_SIZE)) {
                        selectedStatIndex = i;
                    }
                    if (ImGui.isItemHovered()) {
                        ImGui.beginTooltip();
                        try {
                            if (entry != null) {
                                ImGui.textUnformatted(entry.name());
                            }
                            PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, row.id());
                            PanelWidgets.textColored(PanelWidgets.COL_ACCENT_TEXT,
                                    String.format(Locale.ROOT, "数量: %,d 格", row.count()));
                            if (entry != null && !entry.hasIcon()) {
                                PanelWidgets.textColored(PanelWidgets.COL_WARNING, "无物品图标");
                            }
                        } finally {
                            ImGui.endTooltip();
                        }
                    }
                }
                int remaining = rows.size() - 1 - last;
                if (remaining > 0) {
                    ImGui.dummy(0f, remaining * rowStep - rowGap);
                }
            }
        } finally {
            ImGui.endChild();
            ImGui.popStyleVar();
        }

        if (selectedStatIndex >= 0 && selectedStatIndex < rows.size()) {
            Selections.Row sel = rows.get(selectedStatIndex);
            PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY,
                    String.format(Locale.ROOT, "选中项 (%,d 格):", sel.count()));
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_PRIMARY, sel.id());
            if (PanelWidgets.accentButton("设为换材来源##sel_to_material", availW, !busy)) {
                editor.source(sel.id());
            }
        } else if (showStates) {
            PanelWidgets.textColored(PanelWidgets.COL_TEXT_MUTED, "悬停或点击列表项可查看完整状态");
        }
    }
}
