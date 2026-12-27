// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.ImGuiViewport;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Reusable visual block picker button + virtualized searchable icon grid. */
final class BlockPicker {
    private static final int COL_RAISED_BG = rgba(0x27, 0x2B, 0x33, 0xFF);
    private static final int COL_INPUT_BG = rgba(0x13, 0x15, 0x1A, 0xFF);
    private static final int COL_TEXT_PRIMARY = rgba(0xE6, 0xE9, 0xEF, 0xFF);
    private static final int COL_TEXT_SECONDARY = rgba(0x9B, 0xA3, 0xB4, 0xFF);
    private static final int COL_TEXT_MUTED = rgba(0x6B, 0x72, 0x80, 0xFF);
    private static final int COL_ACCENT_SOFT = rgba(0x3B, 0x82, 0xF6, 0x38);
    private static final int COL_ACCENT_TEXT = rgba(0x93, 0xC5, 0xFD, 0xFF);
    private static final int COL_WARNING = rgba(0xF5, 0x9E, 0x0B, 0xFF);
    static final float ICON_SIZE = 28f;
    static final float CELL_PAD = 2f;
    static final float CELL_SIZE = ICON_SIZE + CELL_PAD * 2f; // 32px square button
    static final float CELL_GAP = 4f;
    static final float ROW_STEP = CELL_SIZE + CELL_GAP;

    private final ImString search = new ImString(128);
    private float popupAnchorX;
    private float popupAnchorY;

    BlockPicker() {}

    /**
     * Renders a label, a 32x32 visual block-picker button, and the full manual pattern text input.
     * Returns true when the text value was modified either by typing or by picking from the grid.
     */
    boolean field(
            String label,
            String id,
            String hint,
            ImString value,
            ImGuiRenderer renderer,
            boolean enabled,
            boolean compact) {
        return field(label, id, hint, value, renderer, enabled, compact, null);
    }

    boolean field(
            String label,
            String id,
            String hint,
            ImString value,
            ImGuiRenderer renderer,
            boolean enabled,
            boolean compact,
            Set<String> allowedIds) {
        textColored(COL_TEXT_SECONDARY, label);

        String raw = value.get();
        BlockCatalog.Entry current = isBlank(raw) ? null : renderer.blocks.lookup(raw);
        String popupId = "##bp_popup_" + id;

        boolean changed = false;
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        try {
            if (pickerButton("##bp_btn_" + id, current, raw, renderer, enabled)) {
                popupAnchorX = ImGui.getItemRectMinX();
                popupAnchorY = ImGui.getItemRectMinY();
                ImGui.openPopup(popupId);
            }

            ImGui.sameLine(0f, 4f);
            float inputW = Math.max(60f, ImGui.getContentRegionAvailX());
            ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
            ImGui.pushStyleVar(ImGuiStyleVar.FramePadding, compact ? 6f : 8f, 6f);
            try {
                ImGui.setNextItemWidth(inputW);
                changed |= ImGui.inputTextWithHint("##" + id, hint, value) && enabled;
            } finally {
                ImGui.popStyleVar(2);
            }
        } finally {
            if (!enabled) {
                ImGui.endDisabled();
            }
        }

        if (enabled && drawPopup(popupId, current, value, renderer, compact, allowedIds)) {
            changed = true;
        }
        return changed;
    }

    /** Renders a 28x28 inline inventory icon or a clear muted badge when no item exists. */
    static void inlineIcon(String id, BlockCatalog.Entry entry, ImGuiRenderer renderer) {
        if (entry != null && entry.hasIcon()) {
            ImGui.image(renderer.item(entry), ICON_SIZE, ICON_SIZE);
            return;
        }
        ImGui.pushStyleColor(ImGuiCol.Button, COL_INPUT_BG);
        ImGui.pushStyleColor(ImGuiCol.ButtonHovered, COL_INPUT_BG);
        ImGui.pushStyleColor(ImGuiCol.ButtonActive, COL_INPUT_BG);
        ImGui.pushStyleColor(ImGuiCol.Text, COL_TEXT_MUTED);
        ImGui.pushStyleVar(ImGuiStyleVar.FramePadding, 0f, 0f);
        try {
            ImGui.button(noIconBadge(entry) + id, ICON_SIZE, ICON_SIZE);
        } finally {
            ImGui.popStyleVar();
            ImGui.popStyleColor(4);
        }
    }

    private static boolean pickerButton(
            String id, BlockCatalog.Entry current, String raw, ImGuiRenderer renderer, boolean enabled) {
        boolean clicked;
        ImGui.pushStyleColor(ImGuiCol.Button, COL_RAISED_BG);
        ImGui.pushStyleVar(ImGuiStyleVar.FramePadding, CELL_PAD, CELL_PAD);
        try {
            if (current != null && current.hasIcon()) {
                clicked = ImGui.imageButton(id, renderer.item(current), ICON_SIZE, ICON_SIZE);
            } else {
                String badge = current != null ? noIconBadge(current) : (isBlank(raw) ? "选" : "式");
                ImGui.pushStyleColor(ImGuiCol.Text,
                        current != null ? COL_TEXT_SECONDARY : COL_ACCENT_TEXT);
                try {
                    clicked = ImGui.button(badge + id, CELL_SIZE, CELL_SIZE);
                } finally {
                    ImGui.popStyleColor();
                }
            }
            if (ImGui.isItemHovered()) {
                drawButtonTooltip(current, raw);
            }
        } finally {
            ImGui.popStyleVar();
            ImGui.popStyleColor();
        }
        return clicked && enabled;
    }

    private boolean drawPopup(
            String popupId,
            BlockCatalog.Entry current,
            ImString value,
            ImGuiRenderer renderer,
            boolean compact,
            Set<String> allowedIds) {
        ImGuiViewport vp = ImGui.getMainViewport();
        float vpX = vp.getPosX();
        float vpY = vp.getPosY();
        float vpW = vp.getSizeX();
        float vpH = vp.getSizeY();

        float popupW = Math.min(compact ? 304f : 364f, Math.max(220f, vpW - 24f));
        float popupH = Math.min(compact ? 250f : 360f, Math.max(180f, vpH - 48f));
        float posX = Math.max(vpX + 8f, Math.min(popupAnchorX - popupW - 12f, vpX + vpW - popupW - 8f));
        float posY = Math.max(vpY + 34f, Math.min(popupAnchorY - 24f, vpY + vpH - popupH - 8f));

        ImGui.setNextWindowPos(posX, posY, ImGuiCond.Appearing);
        ImGui.setNextWindowSize(popupW, popupH, ImGuiCond.Appearing);
        ImGui.setNextWindowSizeConstraints(220f, 180f, Math.max(220f, vpW - 16f), Math.max(180f, vpH - 32f));

        boolean picked = false;
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 8f, 8f);
        try {
            if (ImGui.beginPopup(popupId, ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoScrollWithMouse)) {
                try {
                    List<BlockCatalog.Entry> entries = filterEntries(renderer.blocks.search(search.get()), allowedIds);
                    drawPopupHeader(entries.size());

                    ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
                    try {
                        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
                        ImGui.inputTextWithHint("##bp_search", "搜索方块名称或 ID (含模组)...", search);
                    } finally {
                        ImGui.popStyleVar();
                    }

                    String selectedId = current != null ? current.id() : null;
                    picked = drawVirtualizedGrid(entries, selectedId, value, renderer);
                } finally {
                    ImGui.endPopup();
                }
            }
        } finally {
            ImGui.popStyleVar();
        }
        return picked;
    }

    private static List<BlockCatalog.Entry> filterEntries(List<BlockCatalog.Entry> all, Set<String> allowedIds) {
        if (allowedIds == null) {
            return all;
        }
        List<BlockCatalog.Entry> filtered = new ArrayList<>(Math.min(all.size(), allowedIds.size()));
        for (BlockCatalog.Entry entry : all) {
            if (allowedIds.contains(entry.id())) {
                filtered.add(entry);
            }
        }
        return filtered;
    }

    private static void drawPopupHeader(int count) {
        float startX = ImGui.getCursorPosX();
        float availW = ImGui.getContentRegionAvailX();
        textColored(COL_TEXT_PRIMARY, "选择方块");
        String countText = count + " 项";
        float countW = ImGui.calcTextSizeX(countText);
        if (availW > countW + 80f) {
            ImGui.sameLine(startX + availW - countW);
            textColored(COL_TEXT_MUTED, countText);
        }
    }

    private static boolean drawVirtualizedGrid(
            List<BlockCatalog.Entry> entries, String selectedId, ImString value, ImGuiRenderer renderer) {
        boolean picked = false;
        float gridH = Math.max(80f, ImGui.getContentRegionAvailY());
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, CELL_GAP, CELL_GAP);
        try {
            if (ImGui.beginChild("##bp_grid", 0f, gridH, true)) {
                if (entries.isEmpty()) {
                    textWrappedColored(COL_TEXT_MUTED, "未找到匹配的方块");
                } else {
                    float availW = Math.max(CELL_SIZE, ImGui.getContentRegionAvailX());
                    int cols = Math.max(1, (int) ((availW + CELL_GAP) / ROW_STEP));
                    int totalRows = (entries.size() + cols - 1) / cols;

                    float scrollY = ImGui.getScrollY();
                    float viewH = Math.max(ROW_STEP, ImGui.getWindowHeight());
                    int firstRow = Math.max(0, (int) Math.floor(scrollY / ROW_STEP) - 1);
                    int lastRow = Math.min(totalRows - 1, (int) Math.ceil((scrollY + viewH) / ROW_STEP) + 1);

                    if (firstRow > 0) {
                        ImGui.dummy(0f, firstRow * ROW_STEP - CELL_GAP);
                    }

                    ImGui.pushStyleVar(ImGuiStyleVar.FramePadding, CELL_PAD, CELL_PAD);
                    try {
                        for (int row = firstRow; row <= lastRow; row++) {
                            int rowStart = row * cols;
                            int rowEnd = Math.min(entries.size(), rowStart + cols);
                            for (int idx = rowStart; idx < rowEnd; idx++) {
                                if (idx > rowStart) {
                                    ImGui.sameLine(0f, CELL_GAP);
                                }
                                BlockCatalog.Entry entry = entries.get(idx);
                                if (drawGridCell(idx, entry, entry.id().equals(selectedId), renderer)) {
                                    value.set(entry.id());
                                    picked = true;
                                    ImGui.closeCurrentPopup();
                                }
                            }
                        }
                    } finally {
                        ImGui.popStyleVar();
                    }

                    int remainingRows = totalRows - 1 - lastRow;
                    if (remainingRows > 0) {
                        ImGui.dummy(0f, remainingRows * ROW_STEP - CELL_GAP);
                    }
                }
            }
        } finally {
            ImGui.endChild();
            ImGui.popStyleVar();
        }
        return picked;
    }

    private static boolean drawGridCell(
            int idx, BlockCatalog.Entry entry, boolean selected, ImGuiRenderer renderer) {
        int bgCol = selected ? COL_ACCENT_SOFT : COL_RAISED_BG;
        ImGui.pushStyleColor(ImGuiCol.Button, bgCol);
        boolean clicked;
        try {
            if (entry.hasIcon()) {
                clicked = ImGui.imageButton("##bp_c_" + idx, renderer.item(entry), ICON_SIZE, ICON_SIZE);
            } else {
                ImGui.pushStyleColor(ImGuiCol.Text, COL_TEXT_MUTED);
                try {
                    clicked = ImGui.button(noIconBadge(entry) + "##bp_c_" + idx, CELL_SIZE, CELL_SIZE);
                } finally {
                    ImGui.popStyleColor();
                }
            }
            if (ImGui.isItemHovered()) {
                drawEntryTooltip(entry);
            }
        } finally {
            ImGui.popStyleColor();
        }
        return clicked;
    }

    private static void drawButtonTooltip(BlockCatalog.Entry current, String raw) {
        ImGui.beginTooltip();
        try {
            if (current != null) {
                ImGui.textUnformatted(current.name());
                textColored(COL_ACCENT_TEXT, current.id());
                if (!current.hasIcon()) {
                    textColored(COL_WARNING, "无物品图标");
                }
            } else if (!isBlank(raw)) {
                ImGui.textUnformatted("复合 Pattern / 标签");
                textColored(COL_TEXT_SECONDARY, raw.trim());
            } else {
                ImGui.textUnformatted("未选择方块");
            }
            textColored(COL_TEXT_MUTED, "点击打开方块选择器");
        } finally {
            ImGui.endTooltip();
        }
    }

    private static void drawEntryTooltip(BlockCatalog.Entry entry) {
        ImGui.beginTooltip();
        try {
            ImGui.textUnformatted(entry.name());
            textColored(COL_ACCENT_TEXT, entry.id());
            int colon = entry.id().indexOf(':');
            if (colon > 0) {
                textColored(COL_TEXT_SECONDARY, "命名空间: " + entry.id().substring(0, colon));
            }
            if (!entry.hasIcon()) {
                textColored(COL_WARNING, "无物品图标 (仍可选中)");
            }
        } finally {
            ImGui.endTooltip();
        }
    }

    private static String noIconBadge(BlockCatalog.Entry entry) {
        if (entry == null || isBlank(entry.name())) {
            return "无";
        }
        String name = entry.name().trim();
        return name.substring(0, name.offsetByCodePoints(0, 1));
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static void textColored(int color, String text) {
        ImGui.pushStyleColor(ImGuiCol.Text, color);
        try {
            ImGui.textUnformatted(text == null ? "" : text);
        } finally {
            ImGui.popStyleColor();
        }
    }

    private static void textWrappedColored(int color, String text) {
        ImGui.pushStyleColor(ImGuiCol.Text, color);
        ImGui.pushTextWrapPos(0f);
        try {
            ImGui.textUnformatted(text == null ? "" : text);
        } finally {
            ImGui.popTextWrapPos();
            ImGui.popStyleColor();
        }
    }

    private static int rgba(int r, int g, int b, int a) {
        return ((a & 0xFF) << 24) | ((b & 0xFF) << 16) | ((g & 0xFF) << 8) | (r & 0xFF);
    }
}
