// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiStyleVar;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import top.aihmc.voxitect.world.Edits;

/** Shared palette, tint states, and compact widgets for Voxitect client panels. */
final class PanelWidgets {
    // Penpot rev 65 / D0 palette tokens
    static final int COL_MENU_BAR = rgba(0x14, 0x16, 0x1B, 0xF5);
    static final int COL_CHROME = rgba(0x18, 0x1A, 0x1F, 0xF2);
    static final int COL_PANEL_BG = rgba(0x1F, 0x22, 0x29, 0xEE);
    static final int COL_RAISED_BG = rgba(0x27, 0x2B, 0x33, 0xFF);
    static final int COL_HOVER_BG = rgba(0x2F, 0x35, 0x41, 0xFF);
    static final int COL_INPUT_BG = rgba(0x13, 0x15, 0x1A, 0xFF);
    static final int COL_BORDER = rgba(0x32, 0x37, 0x42, 0xFF);
    static final int COL_DIVIDER = rgba(0x2A, 0x2F, 0x3A, 0xFF);
    static final int COL_POPUP_BG = rgba(0x18, 0x1A, 0x1F, 0xF8);

    static final int COL_TEXT_PRIMARY = rgba(0xE6, 0xE9, 0xEF, 0xFF);
    static final int COL_TEXT_SECONDARY = rgba(0x9B, 0xA3, 0xB4, 0xFF);
    static final int COL_TEXT_MUTED = rgba(0x6B, 0x72, 0x80, 0xFF);

    static final int COL_ACCENT = rgba(0x3B, 0x82, 0xF6, 0xFF);
    static final int COL_ACCENT_SOFT = rgba(0x3B, 0x82, 0xF6, 0x38);
    static final int COL_ACCENT_TEXT = rgba(0x93, 0xC5, 0xFD, 0xFF);
    static final int COL_SELECTION = rgba(0x38, 0xBD, 0xF8, 0xFF);
    static final int COL_SUCCESS = rgba(0x22, 0xC5, 0x5E, 0xFF);
    static final int COL_WARNING = rgba(0xF5, 0x9E, 0x0B, 0xFF);
    static final int COL_DANGER = rgba(0xEF, 0x44, 0x44, 0xFF);

    // docs/design/actions.json icon tint tokens
    static final float[] TINT_DEFAULT = {0xC8 / 255f, 0xCE / 255f, 0xDB / 255f, 1.0f};
    static final float[] TINT_HOVER = {1.0f, 1.0f, 1.0f, 1.0f};
    static final float[] TINT_PRESSED = {0x93 / 255f, 0xC5 / 255f, 0xFD / 255f, 1.0f};
    static final float[] TINT_SELECTED = {0x3B / 255f, 0x82 / 255f, 0xF6 / 255f, 1.0f};
    static final float[] TINT_SELECTED_HOVER = {0x60 / 255f, 0xA5 / 255f, 0xFA / 255f, 1.0f};
    static final float[] TINT_DISABLED = {0x5D / 255f, 0x65 / 255f, 0x75 / 255f, 0.5f};

    static final float ICON_SIZE = 24f;
    static final float ICON_BUTTON_PAD = 4f; // 24 + 4*2 = 32px button

    private final Map<String, Integer> iconStates = new HashMap<>();

    PanelWidgets() {}

    static int rgba(int r, int g, int b, int a) {
        return ((a & 0xFF) << 24) | ((b & 0xFF) << 16) | ((g & 0xFF) << 8) | (r & 0xFF);
    }

    static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    static String formatPoint(BlockVector3 point) {
        return point == null ? "无" : point.getX() + ", " + point.getY() + ", " + point.getZ();
    }

    static String formatSize(BlockVector3 size) {
        return size == null ? "无" : size.getX() + " × " + size.getY() + " × " + size.getZ();
    }

    static String formatVolume(long volume) {
        return String.format(Locale.ROOT, "%,d 格", volume);
    }

    static String formatItems(long count) {
        return String.format(Locale.ROOT, "%,d 项", count);
    }

    static void pushBaseTheme(boolean compact) {
        ImGui.pushStyleColor(ImGuiCol.WindowBg, COL_PANEL_BG);
        ImGui.pushStyleColor(ImGuiCol.MenuBarBg, COL_MENU_BAR);
        ImGui.pushStyleColor(ImGuiCol.Border, COL_BORDER);
        ImGui.pushStyleColor(ImGuiCol.Text, COL_TEXT_PRIMARY);
        ImGui.pushStyleColor(ImGuiCol.TextDisabled, COL_TEXT_MUTED);
        ImGui.pushStyleColor(ImGuiCol.Separator, COL_DIVIDER);
        ImGui.pushStyleColor(ImGuiCol.FrameBg, COL_INPUT_BG);
        ImGui.pushStyleColor(ImGuiCol.FrameBgHovered, COL_HOVER_BG);
        ImGui.pushStyleColor(ImGuiCol.FrameBgActive, COL_INPUT_BG);
        ImGui.pushStyleColor(ImGuiCol.Button, COL_RAISED_BG);
        ImGui.pushStyleColor(ImGuiCol.ButtonHovered, COL_HOVER_BG);
        ImGui.pushStyleColor(ImGuiCol.ButtonActive, COL_ACCENT_SOFT);
        ImGui.pushStyleColor(ImGuiCol.Header, COL_ACCENT_SOFT);
        ImGui.pushStyleColor(ImGuiCol.HeaderHovered, COL_HOVER_BG);
        ImGui.pushStyleColor(ImGuiCol.HeaderActive, COL_ACCENT_SOFT);
        ImGui.pushStyleColor(ImGuiCol.PopupBg, COL_POPUP_BG);
        ImGui.pushStyleColor(ImGuiCol.CheckMark, COL_ACCENT);

        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 6f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowBorderSize, 1f);
        ImGui.pushStyleVar(ImGuiStyleVar.FrameRounding, 4f);
        ImGui.pushStyleVar(ImGuiStyleVar.FramePadding, compact ? 6f : 8f, compact ? 3f : 4f);
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 8f, compact ? 4f : 6f);
        ImGui.pushStyleVar(ImGuiStyleVar.PopupRounding, 6f);
    }

    static void popBaseTheme() {
        ImGui.popStyleVar(6);
        ImGui.popStyleColor(17);
    }

    static void textColored(int color, String text) {
        ImGui.pushStyleColor(ImGuiCol.Text, color);
        try {
            ImGui.textUnformatted(text == null ? "" : text);
        } finally {
            ImGui.popStyleColor();
        }
    }

    static void textWrappedColored(int color, String text) {
        ImGui.pushStyleColor(ImGuiCol.Text, color);
        ImGui.pushTextWrapPos(0f);
        try {
            ImGui.textUnformatted(text == null ? "" : text);
        } finally {
            ImGui.popTextWrapPos();
            ImGui.popStyleColor();
        }
    }

    static void sectionHeader(String title) {
        textColored(COL_TEXT_SECONDARY, title);
    }

    static void errorBanner(String error) {
        if (isBlank(error)) {
            return;
        }
        textColored(COL_DANGER, "操作提示");
        textWrappedColored(COL_DANGER, error.trim());
    }

    static boolean accentButton(String label, float width, boolean enabled) {
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleColor(ImGuiCol.Button, COL_ACCENT);
        try {
            return ImGui.button(label, width, 0f) && enabled;
        } finally {
            ImGui.popStyleColor();
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
    }

    static boolean toggleButton(String label, float width, boolean selected, boolean enabled) {
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleColor(ImGuiCol.Button, selected ? COL_ACCENT_SOFT : COL_RAISED_BG);
        try {
            return ImGui.button(label, width, 0f) && enabled;
        } finally {
            ImGui.popStyleColor();
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
    }

    static boolean vec3Row(String idPrefix, ImInt x, ImInt y, ImInt z, boolean enabled, boolean[] activeOut) {
        boolean edited = false;
        boolean active = false;
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            float availW = ImGui.getContentRegionAvailX();
            float itemW = Math.max(44f, (availW - 8f) / 3f);

            ImGui.setNextItemWidth(itemW);
            edited |= ImGui.inputInt("##" + idPrefix + "_x", x, 0, 0);
            active |= ImGui.isItemActive();

            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(itemW);
            edited |= ImGui.inputInt("##" + idPrefix + "_y", y, 0, 0);
            active |= ImGui.isItemActive();

            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(itemW);
            edited |= ImGui.inputInt("##" + idPrefix + "_z", z, 0, 0);
            active |= ImGui.isItemActive();
        } finally {
            ImGui.popStyleVar();
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
        if (activeOut != null && activeOut.length > 0) {
            activeOut[0] |= active;
        }
        return edited && enabled;
    }

    static boolean textInput(String label, String id, String hint, ImString value, boolean enabled) {
        textColored(COL_TEXT_SECONDARY, label);
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
            return ImGui.inputTextWithHint(id, hint, value) && enabled;
        } finally {
            ImGui.popStyleVar();
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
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

    static void keyValueRow(String label, String value, int valueColor) {
        String safeValue = value == null ? "" : value;
        float startX = ImGui.getCursorPosX();
        float availW = ImGui.getContentRegionAvailX();
        float labelW = ImGui.calcTextSizeX(label);
        float valueW = ImGui.calcTextSizeX(safeValue);

        textColored(COL_TEXT_SECONDARY, label);
        if (labelW + 8f + valueW <= availW) {
            ImGui.sameLine(startX + availW - valueW);
            textColored(valueColor, safeValue);
        } else {
            textWrappedColored(valueColor, safeValue);
        }
    }

    boolean iconButton(String id, long textureId, boolean selected, boolean enabled, String tooltip) {
        int prev = iconStates.getOrDefault(id, 0);
        boolean hovered = (prev & 1) != 0;
        boolean active = (prev & 2) != 0;
        float[] tint = selectTint(enabled, selected, hovered, active);

        int bgCol = selected ? COL_ACCENT_SOFT : COL_RAISED_BG;
        ImGui.pushStyleColor(ImGuiCol.Button, bgCol);
        ImGui.pushStyleVar(ImGuiStyleVar.FramePadding, ICON_BUTTON_PAD, ICON_BUTTON_PAD);
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        boolean clicked;
        try {
            clicked = ImGui.imageButton(
                    id, textureId, ICON_SIZE, ICON_SIZE,
                    0f, 0f, 1f, 1f,
                    0f, 0f, 0f, 0f,
                    tint[0], tint[1], tint[2], tint[3]);
            boolean nowHovered = ImGui.isItemHovered();
            boolean nowActive = ImGui.isItemActive();
            iconStates.put(id, (nowHovered ? 1 : 0) | (nowActive ? 2 : 0));
            if (nowHovered && !isBlank(tooltip)) {
                ImGui.beginTooltip();
                try {
                    ImGui.textUnformatted(tooltip);
                } finally {
                    ImGui.endTooltip();
                }
            }
        } finally {
            if (!enabled) {
                ImGui.endDisabled();
            }
            ImGui.popStyleVar();
            ImGui.popStyleColor();
        }
        return clicked && enabled;
    }

    private static float[] selectTint(boolean enabled, boolean selected, boolean hovered, boolean active) {
        if (!enabled) {
            return TINT_DISABLED;
        }
        if (active) {
            return TINT_PRESSED;
        }
        if (selected) {
            return hovered ? TINT_SELECTED_HOVER : TINT_SELECTED;
        }
        return hovered ? TINT_HOVER : TINT_DEFAULT;
    }
}
