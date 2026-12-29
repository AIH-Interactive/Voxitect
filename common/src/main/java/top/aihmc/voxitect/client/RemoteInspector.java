// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import static top.aihmc.voxitect.client.EditorWidgets.*;

import imgui.ImGui;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import top.aihmc.voxitect.client.EditorKeybindings.Action;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message.Op;

final class RemoteInspector {
    private final RemoteScenePanel scenePanel = new RemoteScenePanel();
    private final ImInt dx = new ImInt();
    private final ImInt dy = new ImInt();
    private final ImInt dz = new ImInt();
    private final ImInt width = new ImInt();
    private final ImInt height = new ImInt();
    private final ImInt length = new ImInt();
    private final RemoteToolPanel toolPanel = new RemoteToolPanel();
    final RemoteLibraryPanel libraryPanel = new RemoteLibraryPanel();
    final RemoteHistoryPanel historyPanel = new RemoteHistoryPanel();
    private final BlockPicker blockPicker = new BlockPicker();
    private final BlockPicker fromPicker = new BlockPicker();
    private final ImString blockBuf = new ImString(160);
    private final ImString fromBuf = new ImString(160);
    private String lastSyncedBlock;
    private String lastSyncedFrom;

    private final ImInt minX = new ImInt();
    private final ImInt minY = new ImInt();
    private final ImInt minZ = new ImInt();
    private final ImInt maxX = new ImInt();
    private final ImInt maxY = new ImInt();
    private final ImInt maxZ = new ImInt();
    private Cell.Bounds lastSyncedBox;
    private boolean cornerActive;

    void syncInputs(RemoteEditor editor) {
        if (!Objects.equals(editor.block, lastSyncedBlock)) {
            blockBuf.set(editor.block == null ? "" : editor.block);
            lastSyncedBlock = editor.block;
        }
        if (!Objects.equals(editor.from, lastSyncedFrom)) {
            fromBuf.set(editor.from == null ? "" : editor.from);
            lastSyncedFrom = editor.from;
        }
        if (!cornerActive && !Objects.equals(editor.box, lastSyncedBox)) {
            if (editor.box != null) {
                width.set(editor.box.width());
                height.set(editor.box.height());
                length.set(editor.box.length());
                minX.set(editor.box.min().x());
                minY.set(editor.box.min().y());
                minZ.set(editor.box.min().z());
                maxX.set(editor.box.max().x());
                maxY.set(editor.box.max().y());
                maxZ.set(editor.box.max().z());
            }
            lastSyncedBox = editor.box;
        }
    }

    void draw(RemoteEditor editor, ImGuiRenderer renderer, boolean compact) {
        if (editor.busy) textWrappedColored(COL_WARNING, statusText(editor));
        if (editor.hasDraft()) {
            drawPreviewSection(editor, compact);
            ImGui.separator();
        }
        if (!editor.timeline.error.isBlank() && editor.timeline.available()) {
            textWrappedColored(COL_DANGER, editor.timeline.error);
        }
        var category = editor.palette.selected();
        sectionHeader(category.label);
        if (editor.extended && editor.hasDraft() && editor.changes > 0
                && actionButton("暂存至草稿架", ImGui.getContentRegionAvailX(), !editor.busy)) {
            editor.send(Op.STATUS, Map.of("shelf", "save"));
        }
        if (category == EditorTool.INSPECT) {
            textWrappedColored(COL_TEXT_SECONDARY, "左键设置参考点，Alt 取样");
            if (editor.hover != null) keyValueRow("指向", formatCell(editor.hover), COL_TEXT_PRIMARY);
            if (editor.reference != null) {
                keyValueRow("参考点", formatCell(editor.reference), COL_ACCENT_TEXT);
                if (ImGui.button("清除参考点")) editor.reference = null;
            }
        } else if (category == EditorTool.RULER || category == EditorTool.NOTE) {
            scenePanel.draw(editor, renderer, compact);
            if (editor.scene.ready() && accentButton("确认 · " + editor.scene.action(),
                    ImGui.getContentRegionAvailX(), !editor.busy)) editor.scene.confirm();
        } else if (category == EditorTool.DRAFTS) {
            drawShelf(editor);
        } else if (category == EditorTool.MATERIAL) {
            drawEditSection(editor, renderer, true, editor.allowed("region.replace"), compact, true);
        } else if (editor.palette.operationActive()) {
            toolPanel.drawSelector(editor);
            boolean primary = toolPanel.needsPrimaryBlock(editor);
            boolean secondary = toolPanel.needsSecondaryBlock(editor);
            if (primary || secondary) {
                drawEditSection(editor, renderer, primary, secondary, compact, editor.tools.standardBox());
            }
            toolPanel.drawParams(editor, compact);
            toolPanel.drawActions(editor, compact);
            toolPanel.drawGuide(editor);
        } else if (category == EditorTool.SHIFT && !editor.allowed("selection.shift")) {
            textWrappedColored(COL_TEXT_MUTED, "拖动选框手柄调整范围");
        } else if (category == EditorTool.HAND || category == EditorTool.SHIFT) {
            textWrappedColored(COL_TEXT_MUTED, category.tooltip());
        }
        ImGui.separator();
        drawInspectorSections(editor, compact);
    }

    private void drawShelf(RemoteEditor editor) {
        textWrappedColored(COL_TEXT_SECONDARY, "当前会话 · 恢复时需原选区，确认仍受 120 秒预览时限约束");
        if (editor.shelf.isEmpty()) textColored(COL_TEXT_MUTED, "暂无草稿");
        for (var row : editor.shelf.split(",")) {
            var parts = row.split(":");
            if (parts.length != 3) continue;
            textColored(COL_TEXT_PRIMARY, "#" + parts[0] + " · " + parts[1] + " · " + parts[2] + " 格");
            if (actionButton("恢复预览##" + parts[0], 105f, !editor.busy && !editor.hasDraft())) {
                editor.send(Op.STATUS, Map.of("shelf", "restore", "id", parts[0]));
            }
            ImGui.sameLine();
            if (actionButton("丢弃##" + parts[0], 76f, !editor.busy)) {
                editor.send(Op.STATUS, Map.of("shelf", "discard", "id", parts[0]));
            }
        }
    }

    private void drawEditSection(
            RemoteEditor editor,
            ImGuiRenderer renderer,
            boolean needPrimary,
            boolean needSecondary,
            boolean compact,
            boolean region) {
        textColored(COL_TEXT_SECONDARY, region ? "区域编辑" : "材质");
        boolean inputsEnabled = !editor.busy && (!editor.hasDraft() || editor.steps > 0 && editor.tools.tool.stroke());
        if (needPrimary && blockPicker.field(
                region ? "目标方块 (Alt 取样)" : toolPanel.primaryBlockLabel(editor.tools.tool),
                "rm_block",
                "minecraft:stone",
                blockBuf,
                renderer,
                inputsEnabled,
                compact,
                editor.materialsReady ? editor.materials : null)) {
            editor.block = blockBuf.get();
            lastSyncedBlock = editor.block;
        }

        if (needSecondary && fromPicker.field(
                region ? "替换源方块 (Shift+Alt 取样)" : toolPanel.secondaryBlockLabel(editor.tools.tool),
                "rm_from",
                "minecraft:air",
                fromBuf,
                renderer,
                inputsEnabled,
                compact,
                editor.materialsReady ? editor.materials : null)) {
            editor.from = fromBuf.get();
            lastSyncedFrom = editor.from;
        }

        if (!editor.materialsReady) {
            textColored(COL_WARNING, "正在同步服务端材质目录...");
        }

        if (!region) {
            return;
        }

        boolean canSet = editor.allowed("region.set");
        boolean canReplace = editor.allowed("region.replace");
        boolean canRun = !editor.busy && editor.box != null && editor.materialsReady && !editor.hasDraft();
        float availW = ImGui.getContentRegionAvailX();
        if (editor.extended) {
            if (canReplace) editor.materialOptions.toggle("preserve", "替换时保留原方块属性");
            editor.materialOptions.filter();
        }
        if (canSet && actionButton("清空区域预览", availW, canRun)) {
            var previous = editor.block;
            editor.block = "minecraft:air";
            try {
                editor.fill(false);
            } finally {
                editor.block = previous;
            }
        }
        if (canSet && canReplace) {
            float halfW = Math.max(60f, (availW - 4f) * 0.5f);
            if (accentButton("填充预览##rm_fill", halfW, canRun)) {
                editor.fill(false);
            }
            ImGui.sameLine(0f, 4f);
            if (accentButton("替换预览##rm_replace", halfW, canRun)) {
                editor.fill(true);
            }
        } else if (canSet) {
            if (accentButton("填充预览##rm_fill", availW, canRun)) {
                editor.fill(false);
            }
        } else if (canReplace) {
            if (accentButton("替换预览##rm_replace", availW, canRun)) {
                editor.fill(true);
            }
        }
    }

    private void drawPreviewSection(RemoteEditor editor, boolean compact) {
        String label = editor.previewLabel();
        textColored(COL_WARNING, (label.isEmpty() ? "修改" : label) + " 预览");
        int estimated = editor.estimatedChanges();
        keyValueRow("预计修改", formatCount(estimated) + " 格", estimated > 0 ? COL_WARNING : COL_TEXT_MUTED);
        keyValueRow("抽样高亮", formatCount(editor.highlighted()) + " 格", COL_TEXT_SECONDARY);
        if (editor.steps > 0) {
            keyValueRow("笔迹步数", editor.cursor + " / " + editor.steps, COL_ACCENT_TEXT);
        }
        if ("FLUID".equals(editor.preview)) {
            textWrappedColored(COL_WARNING, "自然流动可越界，不计入撤销");
        } else if ("history.reverse".equals(editor.preview)) {
            textWrappedColored(COL_ACCENT_TEXT, statusText(editor));
        }

        float availW = ImGui.getContentRegionAvailX();
        float halfW = Math.max(60f, (availW - 4f) * 0.5f);
        if (accentButton(compact ? "确认##rm_ok" : "确认 (Enter)##rm_ok", halfW, editor.canConfirm())) {
            editor.confirm();
        }
        ImGui.sameLine(0f, 4f);
        if (actionButton(compact ? "取消##rm_cancel" : "取消 (Esc)##rm_cancel", halfW, !editor.busy)) {
            editor.cancel();
        }
    }

    private void drawInspectorSections(RemoteEditor editor, boolean compact) {
        if (editor.conflicts.total() > 0) {
            textWrappedColored(COL_DANGER, editor.conflicts.label());
            textWrappedColored(COL_WARNING, editor.preview.equals("history.reverse")
                    ? "红框内保留当前方块，确认时再次核对" : "红框内的方块已变化，请重新预览");
            ImGui.separator();
        }
        drawSelectionSection(editor, compact);
        if (editor.allowed("analysis.distr")) {
            ImGui.separator();
            drawAnalysisSection(editor);
        }
        ImGui.separator();
        textColored(COL_TEXT_SECONDARY, "远程会话");
        keyValueRow("服务端", safe(editor.server), COL_TEXT_PRIMARY);
        keyValueRow("维度", safe(editor.dimension), COL_TEXT_PRIMARY);
        keyValueRow("引擎", safe(editor.engine), COL_TEXT_PRIMARY);
        String statusText = statusText(editor);
        keyValueRow("状态", statusText, editor.conflicts.total() > 0 ? COL_DANGER
                : editor.busy ? COL_WARNING : COL_SUCCESS);
    }

    private void drawSelectionSection(RemoteEditor editor, boolean compact) {
        textColored(COL_TEXT_SECONDARY, "选区");
        if (editor.box != null) {
            keyValueRow("体积", formatCount(editor.volume) + " 格", COL_TEXT_PRIMARY);
            keyValueRow(
                    "尺寸",
                    editor.box.width() + " × " + editor.box.height() + " × " + editor.box.length(),
                    COL_TEXT_SECONDARY);
            if (editor.composite) {
                textColored(COL_WARNING, "不规则选区 (仅显示外接包围盒)");
            }
        } else if (editor.anchor != null) {
            keyValueRow("角点 1", formatCell(editor.anchor), COL_ACCENT_TEXT);
            textColored(COL_TEXT_MUTED, "点击或拖动确定角点 2");
        } else {
            textColored(COL_TEXT_MUTED, "未选中区域 (左键点击或拖选)");
        }

        if (editor.box != null && !editor.composite) {
            boolean ready = !editor.busy && !editor.hasDraft();
            var box = editor.box;
            try {
                if (editor.allowed("selection.shift")) {
                    textColored(COL_TEXT_SECONDARY, "平移量 X / Y / Z");
                    vec3Row("offset", dx, dy, dz, ready, new boolean[1]);
                    if (actionButton("平移选框", ImGui.getContentRegionAvailX(), ready)) {
                        var next = box.offset(dx.get(), dy.get(), dz.get());
                        editor.select(next.min(), next.max(), "shift");
                    }
                }
                if (editor.allowed("selection.expand") || editor.allowed("selection.contract")) {
                    textColored(COL_TEXT_SECONDARY, "尺寸 X / Y / Z");
                    vec3Row("size", width, height, length, ready, new boolean[1]);
                    boolean positive = width.get() > 0 && height.get() > 0 && length.get() > 0;
                    boolean expand = width.get() > box.width() || height.get() > box.height() || length.get() > box.length();
                    boolean shrink = width.get() < box.width() || height.get() < box.height() || length.get() < box.length();
                    if (actionButton("应用尺寸", ImGui.getContentRegionAvailX(), ready && positive
                            && (!expand || editor.allowed("selection.expand")) && (!shrink || editor.allowed("selection.contract")))) {
                        editor.select(box.min(), box.min().offset(width.get() - 1, height.get() - 1, length.get() - 1), "resize");
                    }
                }
            } catch (IllegalArgumentException invalid) {
                editor.status = invalid.getMessage();
            }
        }
        if (editor.allowed("selection.pos")) {
            boolean canEdit = !editor.busy && !editor.hasDraft();
            boolean[] activeOut = {false};
            textColored(COL_TEXT_SECONDARY, "角点 1 (X / Y / Z)");
            vec3Row("rm_min", minX, minY, minZ, canEdit, activeOut);
            textColored(COL_TEXT_SECONDARY, "角点 2 (X / Y / Z)");
            vec3Row("rm_max", maxX, maxY, maxZ, canEdit, activeOut);
            cornerActive = activeOut[0];

            float availW = ImGui.getContentRegionAvailX();
            if (actionButton("应用选区坐标##rm_apply_box", availW, canEdit)) {
                try {
                    Cell a = new Cell(minX.get(), minY.get(), minZ.get());
                    Cell b = new Cell(maxX.get(), maxY.get(), maxZ.get());
                    editor.select(a, b, "box");
                } catch (IllegalArgumentException invalid) {
                    editor.status = invalid.getMessage();
                }
            }
        } else if (editor.box != null) {
            keyValueRow("角点 1", formatCell(editor.box.min()), COL_TEXT_PRIMARY);
            keyValueRow("角点 2", formatCell(editor.box.max()), COL_TEXT_PRIMARY);
        }

        float availW = ImGui.getContentRegionAvailX();
        float halfW = Math.max(60f, (availW - 4f) * 0.5f);
        if (actionButton("刷新选区##rm_refresh", halfW, !editor.busy)) {
            editor.send(Op.STATUS, Map.of());
        }
        ImGui.sameLine(0f, 4f);
        boolean canClear = !editor.busy && (editor.box != null || editor.anchor != null);
        if (actionButton(compact ? "清空##rm_clear" : "清空 (" + Action.DESELECT.key() + ")##rm_clear", halfW, canClear)) {
            editor.clear();
        }
        if (editor.allowed("clipboard.copy")) {
            boolean canCopy = !editor.busy && editor.box != null && !editor.hasDraft();
            if (actionButton("复制当前选区##rm_sel_copy", availW, canCopy)) {
                editor.copy();
            }
        }
    }

    private void drawAnalysisSection(RemoteEditor editor) {
        textColored(COL_TEXT_SECONDARY, "统计与分布");
        float availW = ImGui.getContentRegionAvailX();
        boolean canAnalyze = !editor.busy && editor.box != null;
        if (editor.extended && ImGui.checkbox("按精确状态统计", editor.analyzeStates)) {
            editor.analyzeStates = !editor.analyzeStates;
            if (canAnalyze) editor.analyze();
        }
        if (actionButton("统计方块分布##rm_distr", availW, canAnalyze)) {
            editor.analyze();
        }
        if (editor.distribution != null && !editor.distribution.isBlank()) {
            float listH = Math.min(140f, Math.max(60f, ImGui.getContentRegionAvailY() - 96f));
            if (ImGui.beginChild("##rm_distr_list", 0f, listH, true)) {
                try {
                    for (var row : editor.distribution.trim().split("\n")) {
                        int end = row.lastIndexOf(" × ");
                        if (end > 0 && editor.allowed("region.replace")) {
                            if (ImGui.selectable(row, false)) {
                                editor.from = row.substring(0, end);
                                editor.palette.select(EditorTool.MATERIAL);
                            }
                        } else textWrappedColored(COL_TEXT_PRIMARY, row);
                    }
                } finally {
                    ImGui.endChild();
                }
            } else {
                ImGui.endChild();
            }
        }
    }

    static void drawStatus(RemoteEditor editor) {
        boolean reversePreview = "history.reverse".equals(editor.preview);
        int statusCol = editor.busy || reversePreview ? COL_WARNING : COL_TEXT_PRIMARY;
        if (editor.conflicts.total() == 0) textColored(statusCol, statusText(editor));
        else textColored(COL_DANGER, editor.conflicts.label()
                + (reversePreview ? " · 跳过冲突" : " · 请重新预览"));
        ImGui.sameLine(0f, 10f);
        if (reversePreview) {
            textColored(COL_ACCENT_TEXT, "独立恢复预览 · Enter 确认 / Esc 取消");
        } else {
            textColored(COL_TEXT_SECONDARY, "维度: " + safe(editor.dimension));
        }

    }

    private static String formatCell(Cell cell) {
        return cell == null ? "无" : cell.x() + ", " + cell.y() + ", " + cell.z();
    }

    private static String formatCount(long count) {
        return String.format(Locale.ROOT, "%,d", count);
    }

    private static String statusText(RemoteEditor editor) {
        if (editor.conflicts.total() > 0 && editor.hasDraft() && !editor.preview.equals("history.reverse")) {
            return editor.conflicts.label() + " · 请取消后重新预览";
        }
        if (editor.preview.equals("history.reverse") && editor.conflicts.total() > editor.skipped) {
            return "当前可恢复 " + editor.estimatedChanges() + " 格 · 冲突跳过 " + editor.conflicts.total()
                    + " 格 · 遮罩跳过 " + editor.masked + " 格";
        }
        return editor.status == null || editor.status.isBlank() ? "已连接" : editor.status.trim();
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "未知" : value.trim();
    }
}
