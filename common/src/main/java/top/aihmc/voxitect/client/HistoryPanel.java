// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.type.ImString;
import java.util.List;
import java.util.Locale;
import top.aihmc.voxitect.world.Edits;
import top.aihmc.voxitect.world.HistoryBook;

/** Inspector panel for shared WorldEdit history timeline, milestones, seek, and independent reverse. */
final class HistoryPanel {
    private final ImString markerInput = new ImString(81);
    private int syncedRow = Integer.MIN_VALUE;
    private long syncedVersion = -1L;

    HistoryPanel() {}

    void draw(EditorState editor, boolean compact) {
        HistoryDraft history = editor.history;
        boolean locked = editor.busy() || editor.gizmo.dragging();
        boolean canAct = !locked && !editor.hasDraft();
        float availW = ImGui.getContentRegionAvailX();

        PanelWidgets.sectionHeader("共享历史与撤销");
        float thirdW = Math.max(52f, (availW - 8f) / 3f);
        if (PanelWidgets.accentButton("撤销##hist_undo", thirdW, canAct)) {
            editor.history(false);
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("重做##hist_redo", thirdW, false, canAct)) {
            editor.history(true);
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("刷新##hist_refresh", thirdW, false, !locked && editor.preview == null)) {
            history.refresh();
        }

        if (history.target >= 0) {
            PanelWidgets.textWrappedColored(
                    PanelWidgets.COL_WARNING,
                    "待确认定位: " + history.label() + " · 按 Enter 或点击底部确认条执行");
        } else if (editor.hasDraft()) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "存在未确认的草稿或预览时不可切换历史");
        }

        ImGui.separator();
        drawTimeline(editor, history, canAct, availW, compact);

        if (editor.preview != null) {
            ImGui.separator();
            PanelWidgets.editPreviewSection(editor, compact);
        }

        ImGui.separator();
        drawRecent(editor, compact);
    }

    private void drawTimeline(
            EditorState editor, HistoryDraft history, boolean canAct, float availW, boolean compact) {
        HistoryBook.Timeline timeline = history.timeline;
        if (timeline == null) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "尚未读取共享历史，请点击刷新");
            return;
        }

        List<HistoryBook.Row> rows = timeline.rows();
        int cursor = timeline.cursor();
        int redoCount = Math.max(0, rows.size() - cursor);
        PanelWidgets.keyValueRow(
                "共享时间线",
                String.format(Locale.ROOT, "%d 已执行 · %d 可重做", cursor, redoCount),
                PanelWidgets.COL_ACCENT_TEXT);

        if (rows.isEmpty()) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "当前 WorldEdit 会话暂无历史记录");
            return;
        }

        float listH = compact ? 112f : 156f;
        try {
            if (ImGui.beginChild("##hist_timeline", 0f, listH, true)) {
                for (int i = rows.size() - 1; i >= 0; i--) {
                    HistoryBook.Row row = rows.get(i);
                    boolean executed = row.index() < cursor;
                    boolean selected = history.row == row.index();
                    String state = executed ? "已执行" : "可重做";
                    String mark = PanelWidgets.isBlank(row.marker()) ? "" : " [" + row.marker() + "]";
                    String worldTag = row.currentWorld() ? "" : " (跨维度)";
                    String display = String.format(
                            Locale.ROOT,
                            "#%d %s · %s (%d)%s%s",
                            row.index() + 1,
                            state,
                            row.name(),
                            row.changes(),
                            mark,
                            worldTag);
                    String label = display + "##hrow_" + row.index();

                    int textCol = !row.currentWorld()
                            ? PanelWidgets.COL_TEXT_MUTED
                            : (executed ? PanelWidgets.COL_TEXT_PRIMARY : PanelWidgets.COL_TEXT_SECONDARY);
                    ImGui.pushStyleColor(ImGuiCol.Text, textCol);
                    try {
                        if (ImGui.selectable(label, selected)) {
                            history.row = row.index();
                        }
                    } finally {
                        ImGui.popStyleColor();
                    }
                    if (ImGui.isItemHovered()) {
                        ImGui.beginTooltip();
                        ImGui.pushTextWrapPos(360f);
                        try {
                            ImGui.textUnformatted(display);
                            if (!PanelWidgets.isBlank(row.world())) {
                                PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "维度: " + row.world());
                            }
                            if (!PanelWidgets.isBlank(row.marker())) {
                                PanelWidgets.textColored(PanelWidgets.COL_ACCENT_TEXT, "里程碑: " + row.marker());
                            }
                        } finally {
                            ImGui.popTextWrapPos();
                            ImGui.endTooltip();
                        }
                    }
                }
            }
        } finally {
            ImGui.endChild();
        }

        HistoryBook.Row selected = history.selected();
        if (selected == null) {
            return;
        }
        if (syncedRow != selected.index() || syncedVersion != timeline.version()) {
            markerInput.set(selected.marker() == null ? "" : selected.marker());
            syncedRow = selected.index();
            syncedVersion = timeline.version();
        }

        PanelWidgets.keyValueRow(
                "选中 #" + (selected.index() + 1),
                selected.world() + " · " + selected.changes() + " 项",
                selected.currentWorld() ? PanelWidgets.COL_TEXT_PRIMARY : PanelWidgets.COL_WARNING);

        PanelWidgets.textInput("里程碑名称 (至多 80 字)", "##hist_marker", "留空可移除", markerInput, canAct && selected.currentWorld());
        float halfW = Math.max(60f, (availW - 4f) * 0.5f);
        if (PanelWidgets.toggleButton("标记里程碑##hist_mark", halfW, false,
                canAct && selected.currentWorld() && !PanelWidgets.isBlank(markerInput.get()))) {
            history.mark(markerInput.get());
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("移除标记##hist_unmark", halfW, false,
                canAct && selected.currentWorld() && !PanelWidgets.isBlank(selected.marker()))) {
            history.mark("");
        }

        boolean canBefore = canAct && selected.currentWorld() && selected.index() != cursor;
        boolean canAfter = canAct && selected.currentWorld() && selected.index() + 1 != cursor;
        if (PanelWidgets.toggleButton("定位到此之前##hist_before", halfW, false, canBefore)) {
            history.stage(selected.index());
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("定位到此之后##hist_after", halfW, false, canAfter)) {
            history.stage(selected.index() + 1);
        }
        PanelWidgets.textWrappedColored(
                PanelWidgets.COL_TEXT_MUTED,
                "定位需二次确认 (Enter / 底部确认条)，会依次更改多笔世界。");

        boolean canReverse = canAct && selected.currentWorld() && selected.index() < cursor;
        if (PanelWidgets.accentButton("独立恢复此笔 (预览)##hist_reverse", availW, canReverse)) {
            history.reverse();
        }
        PanelWidgets.textWrappedColored(
                PanelWidgets.COL_TEXT_MUTED,
                "独立恢复仅还原仍匹配旧结果的方块，跳过冲突并新增一笔共享历史。");
    }

    private void drawRecent(EditorState editor, boolean compact) {
        PanelWidgets.sectionHeader("执行报告与最近结果 (" + editor.recent.size() + ")");
        if (editor.recent.isEmpty()) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "尚无写入、定位或独立恢复报告");
            return;
        }
        float listH = compact ? 96f : 132f;
        try {
            if (ImGui.beginChild("##hist_recent_list", 0f, listH, true)) {
                int idx = 0;
                for (Edits.Result item : editor.recent) {
                    if (idx++ > 0) {
                        ImGui.separator();
                    }
                    String header = item.partial() ? "[部分成功] " + item.name() : item.name();
                    int color = item.partial() ? PanelWidgets.COL_WARNING : PanelWidgets.COL_ACCENT_TEXT;
                    PanelWidgets.textWrappedColored(color, header);
                    PanelWidgets.textWrappedColored(
                            item.partial() ? PanelWidgets.COL_WARNING : PanelWidgets.COL_TEXT_PRIMARY,
                            item.message());
                }
            }
        } finally {
            ImGui.endChild();
        }
    }
}
