// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import java.util.Locale;
import top.aihmc.voxitect.protocol.HistoryPage;

/** Centered floating history timeline window. Independent of WorldEdit classes. */
final class RemoteHistoryPanel {
    private static final String WINDOW_ID = "历史时间线##voxitect_remote_history";
    private static final int WINDOW_FLAGS =
            ImGuiWindowFlags.NoCollapse
                    | ImGuiWindowFlags.NoSavedSettings
                    | ImGuiWindowFlags.NoResize;

    private final imgui.type.ImString title = new imgui.type.ImString(136);
    private final ImBoolean open = new ImBoolean(true);

    RemoteHistoryPanel() {}

    void draw(RemoteEditor editor, float bodyX, float bodyY, float bodyW, float bodyH, boolean compact) {
        HistoryPage page = editor.timeline.page;
        if (page == null || editor.hasDraft() || editor.library.visible) {
            return;
        }

        float margin = compact ? 12f : 24f;
        float winW = Math.min(compact ? 420f : 520f, Math.max(260f, bodyW - margin * 2f));
        float winH = Math.min(compact ? 260f : 380f, Math.max(160f, bodyH - margin * 2f));
        float winX = bodyX + (bodyW - winW) * 0.5f;
        float winY = bodyY + (bodyH - winH) * 0.5f;

        open.set(true);
        ImGui.setNextWindowPos(winX, winY, ImGuiCond.Appearing);
        ImGui.setNextWindowSize(winW, winH, ImGuiCond.Always);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, compact ? 8f : 10f, compact ? 6f : 8f);
        try {
            if (ImGui.begin(WINDOW_ID, open, WINDOW_FLAGS)) {
                drawHeader(editor, page, compact);
                ImGui.separator();
                drawRows(editor, page, compact);
            }
        } finally {
            ImGui.end();
            ImGui.popStyleVar();
        }

        if (!open.get()) {
            editor.timeline.page = null;
        }
    }

    private void drawHeader(RemoteEditor editor, HistoryPage page, boolean compact) {
        float startX = ImGui.getCursorPosX();
        float availW = ImGui.getContentRegionAvailX();
        String summary = "已应用 " + page.cursor() + " / 共 " + page.total() + " 条";
        EditorWidgets.textColored(EditorWidgets.COL_TEXT_PRIMARY, summary);

        float btnW = compact ? 64f : 72f;
        float rightX = startX + availW - btnW * 2f - 4f;
        if (rightX > ImGui.getCursorPosX() + 8f) {
            ImGui.sameLine(rightX);
        }
        if (EditorWidgets.actionButton("刷新##rm_hist_refresh", btnW, editor.timeline.ready())) {
            editor.timeline.refresh();
        }
        ImGui.sameLine(0f, 4f);
        if (EditorWidgets.actionButton("关闭##rm_hist_close", btnW, true)) {
            editor.timeline.page = null;
        }

        if (editor.extended) {
            ImGui.setNextItemWidth(availW);
            ImGui.inputTextWithHint("##milestone_name", "里程碑名称 · 当前会话", title);
        }
        EditorWidgets.textWrappedColored(
                EditorWidgets.COL_TEXT_SECONDARY,
                "定位会连续撤销或重做。独立恢复需预览确认。");
    }

    private void drawRows(RemoteEditor editor, HistoryPage page, boolean compact) {
        float listH = Math.max(60f, ImGui.getContentRegionAvailY());
        if (ImGui.beginChild("##rm_hist_rows", 0f, listH, true)) {
            try {
                boolean ready = editor.timeline.ready();
                boolean canReversePerm = editor.allowed("history.reverse");
                float btnW = compact ? 52f : 64f;
                float revW = compact ? 68f : 76f;

                for (HistoryPage.Row row : page.rows()) {
                    boolean isCurrent = row.position() == page.cursor();
                    boolean isApplied = row.position() <= page.cursor();
                    boolean showSeek = row.seek()
                            && editor.allowed(row.position() < page.cursor() ? "undo" : "redo");
                    boolean showReverse = row.reverse() && canReversePerm;
                    int previous = row.position() - page.rows().get(0).position() - 1;
                    var before = previous >= 0 ? page.rows().get(previous) : null;
                    boolean showBefore = before != null && before.seek()
                            && editor.allowed(before.position() < page.cursor() ? "undo" : "redo");
                    boolean showMark = editor.extended && before != null
                            && !row.label().startsWith("其他世界") && !row.label().startsWith("磁盘记录");

                    ImGui.pushID(row.position());
                    try {
                        if (isCurrent) {
                            ImGui.pushStyleColor(ImGuiCol.ChildBg, EditorWidgets.COL_ACCENT_SOFT);
                        }
                        try {
                            float rowH = showMark || showBefore ? 70f : 40f;
                            if (ImGui.beginChild("##row", 0f, rowH, false, ImGuiWindowFlags.NoScrollbar)) {
                                try {
                                    float availW = ImGui.getContentRegionAvailX();
                                    float buttonsW = showMark || showBefore ? 0f : (showSeek ? btnW : 0f)
                                            + (showReverse ? revW : 0f)
                                            + (showSeek && showReverse ? 4f : 0f);
                                    float textMaxW = Math.max(80f, availW - buttonsW - 8f);

                                    String tag = isCurrent ? "当前" : (isApplied ? "已应用" : "未应用");
                                    int tagCol = isCurrent
                                            ? EditorWidgets.COL_ACCENT_TEXT
                                            : (isApplied ? EditorWidgets.COL_SUCCESS : EditorWidgets.COL_TEXT_SECONDARY);
                                    String label = row.label().isEmpty() ? "初始状态" : row.label();
                                    String changes = row.changes() >= 0
                                            ? " · " + String.format(Locale.ROOT, "%,d", row.changes()) + "格"
                                            : "";
                                    String line = "#" + row.position() + " [" + tag + "] " + label + changes;

                                    ImGui.setCursorPosY(ImGui.getCursorPosY() + (36f - ImGui.getTextLineHeight()) * 0.5f);
                                    ImGui.pushTextWrapPos(ImGui.getCursorPosX() + textMaxW);
                                    try {
                                        EditorWidgets.textColored(isCurrent ? EditorWidgets.COL_TEXT_PRIMARY : tagCol, line);
                                    } finally {
                                        ImGui.popTextWrapPos();
                                    }

                                    if (showMark || showBefore) {
                                        ImGui.setCursorPosY(35f);
                                        if (showMark) {
                                            String action = row.label().startsWith("★ ") ? "取消标记" : "标记";
                                            if (EditorWidgets.actionButton(action, revW, ready)) editor.timeline.mark(row, title.get());
                                            if (showBefore || showSeek || showReverse) ImGui.sameLine(0f, 4f);
                                        }
                                        if (showBefore) {
                                            if (EditorWidgets.actionButton("之前", btnW, ready)) editor.timeline.seek(before);
                                            if (showSeek || showReverse) ImGui.sameLine(0f, 4f);
                                        }
                                    }
                                    if (showSeek || showReverse) {
                                        if (!showMark && !showBefore) {
                                            ImGui.sameLine(availW - buttonsW);
                                            ImGui.setCursorPosY((rowH - 32f) * 0.5f);
                                        }
                                        if (showSeek) {
                                            if (EditorWidgets.actionButton(before == null ? "定位##seek" : "之后##seek", btnW, ready)) {
                                                editor.timeline.seek(row);
                                            }
                                            if (showReverse) {
                                                ImGui.sameLine(0f, 4f);
                                            }
                                        }
                                        if (showReverse) {
                                            if (EditorWidgets.accentButton("独立恢复##rev", revW, ready)) {
                                                editor.timeline.reverse(row);
                                            }
                                        }
                                    }
                                } finally {
                                    ImGui.endChild();
                                }
                            } else {
                                ImGui.endChild();
                            }
                        } finally {
                            if (isCurrent) {
                                ImGui.popStyleColor();
                            }
                        }
                    } finally {
                        ImGui.popID();
                    }
                }
            } finally {
                ImGui.endChild();
            }
        } else {
            ImGui.endChild();
        }
    }
}
