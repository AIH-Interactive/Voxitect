// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import java.util.Locale;
import top.aihmc.voxitect.world.Edits;

final class PanelWidgets extends EditorWidgets {
    static String formatPoint(BlockVector3 point) {
        return point == null ? "无" : point.getX() + ", " + point.getY() + ", " + point.getZ();
    }

    static String formatSize(BlockVector3 size) {
        return size == null ? "无" : size.getX() + " × " + size.getY() + " × " + size.getZ();
    }

    static void editPreviewSection(EditorState editor, boolean compact) {
        Edits.Preview preview = editor.preview;
        if (preview == null) {
            return;
        }
        sectionHeader("修改预览 · " + preview.name());
        keyValueRow("匹配方块", formatVolume(preview.matched()), COL_TEXT_PRIMARY);
        int estimated = preview.changes();
        if (editor.conflicts.total() > 0) {
            int additional = editor.conflicts.total() - preview.conflicts().total();
            estimated = preview.inverse() ? Math.max(0, estimated - additional) : 0;
        }
        keyValueRow("预计修改", formatItems(estimated), estimated > 0 ? COL_WARNING : COL_TEXT_MUTED);
        String limitText = preview.limit() < 0 ? "默认上限" : formatItems(preview.limit());
        keyValueRow("本次限制", limitText, COL_TEXT_SECONDARY);

        int shown = preview.samples().size();
        if (editor.conflicts.total() == 0 && preview.changes() > shown) {
            String sampleMsg = shown > 0
                    ? String.format(Locale.ROOT, "视口仅高亮前 %,d 格方块 (共 %,d 项变化)", shown, preview.changes())
                    : String.format(Locale.ROOT, "共 %,d 项非方块变化 (群系/实体)", preview.changes());
            textWrappedColored(COL_WARNING, sampleMsg);
        }
        if (!isBlank(preview.note())) {
            String prefix = preview.inverse() && editor.conflicts.total() > preview.conflicts().total()
                    ? "生成预览时 · " : "";
            textWrappedColored(COL_TEXT_SECONDARY, prefix + preview.note().trim());
        }
        if (preview.changes() == 0) {
            textWrappedColored(COL_TEXT_MUTED, "预计无变化，无需写入世界");
        }

        float availW = ImGui.getContentRegionAvailX();
        float halfW = Math.max(60f, (availW - 8f) * 0.5f);
        String okLabel = compact ? "确认写入##edit_ok" : "确认写入 (Enter)##edit_ok";
        String cancelLabel = compact ? "取消##edit_cancel" : "取消预览 (Esc)##edit_cancel";
        if (accentButton(okLabel, halfW, editor.canConfirm())) {
            editor.confirm();
        }
        ImGui.sameLine(0f, 8f);
        if (toggleButton(cancelLabel, halfW, false, !editor.busy())) {
            editor.cancel();
        }
        if (!compact) {
            textWrappedColored(COL_TEXT_MUTED, "Enter 确认写入世界 · Esc 取消预览");
        }
    }
}
