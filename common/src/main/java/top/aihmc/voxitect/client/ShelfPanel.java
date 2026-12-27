// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Inspector panel for locally auto-saved per-tool drafts. */
final class ShelfPanel {
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    ShelfPanel() {}

    void draw(EditorState editor, boolean compact) {
        ToolShelf shelf = editor.shelf;
        boolean locked = editor.busy() || editor.gizmo.dragging();

        PanelWidgets.sectionHeader("草稿箱 (" + shelf.entries.size() + ")");
        PanelWidgets.textWrappedColored(
                PanelWidgets.COL_TEXT_SECONDARY,
                "切换工具时自动在本地保存未确认草稿。恢复仅还原参数，按当前选区、剪贴板与世界重新预览，不直接写入世界。");

        if (!PanelWidgets.isBlank(shelf.message)) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_ACCENT_TEXT, shelf.message);
        }

        List<ToolShelf.Entry> entries = shelf.entries;
        if (entries.isEmpty()) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "暂无已保存的工具草稿");
            return;
        }

        float listH = compact ? 180f : 280f;
        try {
            if (ImGui.beginChild("##shelf_list", 0f, listH, true)) {
                float innerW = ImGui.getContentRegionAvailX();
                float halfW = Math.max(54f, (innerW - 4f) * 0.5f);
                for (int i = 0; i < entries.size(); i++) {
                    if (i > 0) {
                        ImGui.separator();
                    }
                    ToolShelf.Entry entry = entries.get(i);
                    PanelWidgets.keyValueRow(
                            entry.tool().label,
                            TIME_FMT.format(Instant.ofEpochMilli(entry.savedAt())),
                            PanelWidgets.COL_TEXT_SECONDARY);
                    String selText = entry.selection() != null
                            ? PanelWidgets.formatSize(entry.selection().size())
                            : "无选区";
                    PanelWidgets.keyValueRow("保存时选区", selText, PanelWidgets.COL_TEXT_MUTED);

                    if (PanelWidgets.accentButton("恢复预览##sh_res_" + i, halfW, !locked)) {
                        shelf.restore(entry);
                    }
                    ImGui.sameLine(0f, 4f);
                    if (PanelWidgets.toggleButton("丢弃##sh_dis_" + i, halfW, false, !locked)) {
                        shelf.discard(entry);
                    }
                }
            }
        } finally {
            ImGui.endChild();
        }
    }
}
