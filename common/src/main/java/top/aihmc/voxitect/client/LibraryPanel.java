// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiMouseButton;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiTableFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import net.minecraft.util.Mth;
import java.util.List;
import java.util.Locale;
import top.aihmc.voxitect.world.BlueprintLibrary;
import top.aihmc.voxitect.world.SchematicFiles;

/** Center blueprint browser and right inspector for Tool.LIBRARY (F5). */
final class LibraryPanel {
    private static final String BROWSER_ID = "##voxitect_library_browser";
    private static final int BROWSER_FLAGS =
            ImGuiWindowFlags.NoTitleBar
                    | ImGuiWindowFlags.NoResize
                    | ImGuiWindowFlags.NoMove
                    | ImGuiWindowFlags.NoCollapse
                    | ImGuiWindowFlags.NoSavedSettings
                    | ImGuiWindowFlags.NoScrollbar
                    | ImGuiWindowFlags.NoScrollWithMouse;

    private final PlacementPanel placementPanel = new PlacementPanel();
    private final ImString query = new ImString(128);
    private final ImString exportName = new ImString(128);
    private boolean convertMode = false;
    private boolean useAnchor = false;
    private boolean includeEntities = false;
    private boolean includeBiomes = false;
    private SchematicFiles.Entry pendingOverwrite = null;

    LibraryPanel() {}

    void drawBrowser(
            EditorState editor, ImGuiRenderer renderer, float x, float y, float w, float h, boolean compact) {
        if (w < 80f || h < 80f) {
            return;
        }
        ImGui.setNextWindowPos(x, y, ImGuiCond.Always);
        ImGui.setNextWindowSize(w, h, ImGuiCond.Always);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, PanelWidgets.COL_PANEL_BG);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, compact ? 8f : 12f, compact ? 6f : 10f);
        try {
            if (ImGui.begin(BROWSER_ID, BROWSER_FLAGS)) {
                drawBrowserTopBar(editor, compact);
                if (!editor.library.all) {
                    drawFolderBar(editor, compact);
                }
                ImGui.separator();
                drawCardGrid(editor, renderer, w, compact);
            }
        } finally {
            ImGui.end();
            ImGui.popStyleVar(2);
            ImGui.popStyleColor();
        }
    }

    private void drawBrowserTopBar(EditorState editor, boolean compact) {
        LibraryState library = editor.library;
        boolean busy = editor.busy();
        float btnW = compact ? 74f : 86f;

        if (PanelWidgets.toggleButton("全部蓝图##lib_all", btnW, library.all, !busy)) {
            library.all = true;
            pendingOverwrite = null;
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("按文件夹##lib_folder", btnW, !library.all, !busy)) {
            library.all = false;
            pendingOverwrite = null;
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("刷新##lib_refresh", compact ? 52f : 60f, false, !busy)) {
            pendingOverwrite = null;
            library.refresh();
        }

        float remainW = ImGui.getWindowPosX() + ImGui.getWindowContentRegionMaxX() - ImGui.getItemRectMaxX() - 8f;
        if (remainW >= 140f) {
            ImGui.sameLine(0f, 8f);
        }
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            ImGui.inputTextWithHint("##lib_query", "搜索当前范围蓝图...", query);
        } finally {
            ImGui.popStyleVar();
        }
    }

    private void drawFolderBar(EditorState editor, boolean compact) {
        LibraryState library = editor.library;
        boolean atRoot = library.folder.isEmpty();

        if (PanelWidgets.toggleButton("根##lib_root", 40f, false, !atRoot)) {
            library.folder = "";
            pendingOverwrite = null;
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("上级##lib_up", 52f, false, !atRoot)) {
            library.folder = SchematicFiles.parent(library.folder);
            pendingOverwrite = null;
        }
        ImGui.sameLine(0f, 8f);
        ImGui.alignTextToFramePadding();
        String pathLabel = atRoot ? "路径: / (根目录)" : "路径: /" + library.folder;
        PanelWidgets.textColored(PanelWidgets.COL_ACCENT_TEXT, pathLabel);

        List<String> children = library.folders();
        if (!children.isEmpty()) {
            float availW = Math.max(80f, ImGui.getContentRegionAvailX());
            int rows = 1;
            float rowW = 0f;
            for (String child : children) {
                int slash = child.lastIndexOf('/');
                String name = slash < 0 ? child : child.substring(slash + 1);
                float chipW = ImGui.calcTextSizeX("[目录] " + name) + 18f;
                if (rowW > 0f && rowW + 4f + chipW > availW) {
                    rows++;
                    rowW = chipW;
                } else {
                    rowW = rowW == 0f ? chipW : rowW + 4f + chipW;
                }
            }
            float childH = Math.min(compact ? 64f : 96f, rows * ImGui.getFrameHeightWithSpacing() + 4f);
            try {
                if (ImGui.beginChild("##lib_folders", 0f, childH, false)) {
                    float maxX = ImGui.getWindowPosX() + ImGui.getWindowContentRegionMaxX();
                    for (int i = 0; i < children.size(); i++) {
                        String child = children.get(i);
                        int slash = child.lastIndexOf('/');
                        String name = slash < 0 ? child : child.substring(slash + 1);
                        String label = "[目录] " + name + "##dir_" + i;
                        float chipW = ImGui.calcTextSizeX("[目录] " + name) + 18f;
                        if (i > 0 && ImGui.getItemRectMaxX() + 4f + chipW <= maxX) {
                            ImGui.sameLine(0f, 4f);
                        }
                        if (ImGui.button(label)) {
                            library.folder = child;
                            pendingOverwrite = null;
                        }
                    }
                }
            } finally {
                ImGui.endChild();
            }
        }
    }

    private void drawCardGrid(EditorState editor, ImGuiRenderer renderer, float browserW, boolean compact) {
        LibraryState library = editor.library;
        List<SchematicFiles.Entry> entries = library.files(query.get());

        try {
            if (ImGui.beginChild("##lib_grid", 0f, 0f, false)) {
                if (entries.isEmpty()) {
                    String emptyMsg = editor.busy()
                            ? "正在扫描 WorldEdit 蓝图目录..."
                            : (PanelWidgets.isBlank(query.get()) ? "当前范围暂无蓝图文件" : "未找到匹配的蓝图文件");
                    PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, emptyMsg);
                    return;
                }

                int cols = browserW >= 860f ? 4 : (browserW >= 580f ? 3 : (browserW >= 340f ? 2 : 1));
                float previewH = compact ? 84f : 112f;
                float cardH = previewH + 46f;

                if (ImGui.beginTable("##lib_cards", cols, ImGuiTableFlags.SizingStretchSame)) {
                    try {
                        for (int i = 0; i < entries.size(); i++) {
                            ImGui.tableNextColumn();
                            float cardW = Math.max(80f, ImGui.getContentRegionAvailX());
                            if (!ImGui.isRectVisible(cardW, cardH)) {
                                ImGui.dummy(cardW, cardH);
                                continue;
                            }
                            drawCard(editor, renderer, entries.get(i), i, cardW, cardH, previewH);
                        }
                    } finally {
                        ImGui.endTable();
                    }
                }
            }
        } finally {
            ImGui.endChild();
        }
    }

    private void drawCard(
            EditorState editor,
            ImGuiRenderer renderer,
            SchematicFiles.Entry entry,
            int index,
            float cardW,
            float cardH,
            float previewH) {
        LibraryState library = editor.library;
        LibraryState.Tile tile = library.tile(entry);
        boolean selected = entry.equals(library.selected);

        float sx = ImGui.getCursorScreenPosX();
        float sy = ImGui.getCursorScreenPosY();
        ImDrawList dl = ImGui.getWindowDrawList();

        boolean clicked = ImGui.invisibleButton("##lib_card_" + index, cardW, cardH);
        boolean hovered = ImGui.isItemHovered();
        if (clicked) {
            library.choose(entry);
            pendingOverwrite = null;
        }

        int bg = selected ? PanelWidgets.COL_ACCENT_SOFT : (hovered ? PanelWidgets.COL_HOVER_BG : PanelWidgets.COL_RAISED_BG);
        int border = selected ? PanelWidgets.COL_ACCENT : PanelWidgets.COL_BORDER;
        dl.addRectFilled(sx, sy, sx + cardW, sy + cardH, bg, 4f);
        dl.addRect(sx, sy, sx + cardW, sy + cardH, border, 4f);

        float pad = 4f;
        float pvX = sx + pad;
        float pvY = sy + pad;
        float pvW = Math.max(16f, cardW - pad * 2f);
        dl.addRectFilled(pvX, pvY, pvX + pvW, pvY + previewH, PanelWidgets.COL_INPUT_BG, 3f);

        if (tile == null) {
            drawCenteredNote(pvX + 6f, pvY + previewH * 0.42f, pvW - 12f, PanelWidgets.COL_TEXT_MUTED, "加载中...");
        } else if (tile.mesh() != null) {
            ImGui.setCursorScreenPos(pvX, pvY);
            ImGui.image(renderer.model(tile.mesh(), 35f, 28f, 1f), pvW, previewH);
        } else {
            int msgCol = tile.model() == null ? PanelWidgets.COL_DANGER : PanelWidgets.COL_WARNING;
            String msg = PanelWidgets.isBlank(tile.message()) ? "无可绘制模型" : tile.message();
            drawCenteredNote(pvX + 6f, pvY + 12f, pvW - 12f, msgCol, msg);
        }

        float textX = sx + 6f;
        float textW = Math.max(20f, cardW - 12f);
        ImGui.setCursorScreenPos(textX, pvY + previewH + 4f);
        String cardTitle = library.all ? ellipsizePath(entry.path(), textW) : ellipsize(entry.name(), textW);
        PanelWidgets.textColored(PanelWidgets.COL_TEXT_PRIMARY, cardTitle);

        ImGui.setCursorScreenPos(textX, pvY + previewH + 22f);
        String meta = formatBadge(entry, tile) + " · " + formatBytes(entry.size());
        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, ellipsize(meta, textW));

        ImGui.setCursorScreenPos(sx, sy + cardH);
        ImGui.dummy(0f, 0f);

        if (hovered) {
            ImGui.beginTooltip();
            try {
                PanelWidgets.textColored(PanelWidgets.COL_TEXT_PRIMARY, entry.path());
                PanelWidgets.textColored(
                        PanelWidgets.COL_TEXT_SECONDARY,
                        formatBadge(entry, tile) + " · " + formatBytes(entry.size()));
                if (tile != null && !PanelWidgets.isBlank(tile.message())) {
                    int tipCol = tile.mesh() != null ? PanelWidgets.COL_WARNING : PanelWidgets.COL_DANGER;
                    PanelWidgets.textWrappedColored(tipCol, tile.message());
                }
            } finally {
                ImGui.endTooltip();
            }
        }
    }

    private static void drawCenteredNote(float x, float y, float wrapW, int color, String text) {
        ImGui.setCursorScreenPos(x, y);
        ImGui.pushStyleColor(ImGuiCol.Text, color);
        ImGui.pushTextWrapPos(ImGui.getCursorPosX() + Math.max(20f, wrapW));
        try {
            ImGui.textUnformatted(text);
        } finally {
            ImGui.popTextWrapPos();
            ImGui.popStyleColor();
        }
    }

    void drawInspector(EditorState editor, ImGuiRenderer renderer, boolean compact) {
        if (editor.file.active()) {
            placementPanel.draw(editor, compact);
            return;
        }
        drawSelectedSection(editor, renderer, compact);
        ImGui.separator();
        drawSaveConvertSection(editor, compact);
    }

    private void drawSelectedSection(EditorState editor, ImGuiRenderer renderer, boolean compact) {
        PanelWidgets.sectionHeader("蓝图详情");
        LibraryState library = editor.library;
        SchematicFiles.Entry selected = library.selected;
        if (selected == null) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "请在左侧蓝图库点击选择一份蓝图。");
            return;
        }

        PanelWidgets.textWrappedColored(PanelWidgets.COL_ACCENT_TEXT, selected.path());
        LibraryState.Tile tile = library.tile(selected);

        float btnW = Math.max(120f, ImGui.getContentRegionAvailX());
        boolean canPlace = !editor.busy() && tile != null && tile.mesh() != null;
        if (PanelWidgets.accentButton("在世界中放置##lib_place_world", btnW, canPlace)) {
            editor.file.start();
        }
        int poolCount = editor.scatter.pool.size();
        String addLabel = poolCount > 0
                ? "加入散布池 (" + poolCount + ")##lib_add_scatter"
                : "加入散布池##lib_add_scatter";
        boolean canAddScatter = !editor.busy()
                && tile != null
                && tile.model() != null
                && tile.model().blocks() > 0;
        if (PanelWidgets.toggleButton(addLabel, btnW, false, canAddScatter)) {
            editor.scatter.addSelected();
        }
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip("加入散布池并留在图库");
        }

        float pvW = Math.max(120f, ImGui.getContentRegionAvailX());
        float pvH = compact ? 136f : 184f;
        float sx = ImGui.getCursorScreenPosX();
        float sy = ImGui.getCursorScreenPosY();
        ImDrawList dl = ImGui.getWindowDrawList();
        dl.addRectFilled(sx, sy, sx + pvW, sy + pvH, PanelWidgets.COL_INPUT_BG, 4f);
        dl.addRect(sx, sy, sx + pvW, sy + pvH, PanelWidgets.COL_BORDER, 4f);

        if (tile == null) {
            drawCenteredNote(sx + 10f, sy + pvH * 0.42f, pvW - 20f, PanelWidgets.COL_TEXT_MUTED, "正在加载蓝图模型...");
            ImGui.setCursorScreenPos(sx, sy + pvH);
            ImGui.dummy(0f, 0f);
        } else if (tile.mesh() != null) {
            ImGui.setCursorScreenPos(sx, sy);
            ImGui.image(renderer.model(tile.mesh(), library.yaw, library.pitch, library.zoom), pvW, pvH);

            ImGui.setCursorScreenPos(sx, sy);
            ImGui.invisibleButton("##lib_preview_orbit", pvW, pvH);
            boolean active = ImGui.isItemActive();
            boolean activated = ImGui.isItemActivated();
            boolean hovered = ImGui.isItemHovered();
            ImGuiIO io = ImGui.getIO();
            if (active && !activated && !ImGui.isMouseClicked(ImGuiMouseButton.Left)) {
                float yaw = (library.yaw + io.getMouseDeltaX() * 0.65f) % 360f;
                library.yaw = yaw < 0f ? yaw + 360f : yaw;
                library.pitch = Mth.clamp(library.pitch + io.getMouseDeltaY() * 0.65f, -85f, 85f);
            }
            if (hovered) {
                float wheel = io.getMouseWheel();
                if (wheel != 0f) {
                    float factor = wheel > 0f ? 1.12f : (1f / 1.12f);
                    library.zoom = Mth.clamp(library.zoom * factor, 0.35f, 4.0f);
                }
            }

            float zoomBtnW = compact ? 28f : 32f;
            float resetW = Math.max(56f, pvW - zoomBtnW * 2f - 8f);
            if (PanelWidgets.toggleButton("-##lib_zoom_out", zoomBtnW, false, true)) {
                library.zoom = Mth.clamp(library.zoom / 1.15f, 0.35f, 4.0f);
            }
            if (ImGui.isItemHovered()) {
                ImGui.setTooltip("缩小预览");
            }
            ImGui.sameLine(0f, 4f);
            if (PanelWidgets.toggleButton("+##lib_zoom_in", zoomBtnW, false, true)) {
                library.zoom = Mth.clamp(library.zoom * 1.15f, 0.35f, 4.0f);
            }
            if (ImGui.isItemHovered()) {
                ImGui.setTooltip("放大预览");
            }
            ImGui.sameLine(0f, 4f);
            if (PanelWidgets.toggleButton("重置视角##lib_reset_view", resetW, false, true)) {
                library.reset();
            }
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "左键拖动旋转 · 滚轮/按钮缩放 · 仅静态方块模型");
            if (!PanelWidgets.isBlank(tile.message())) {
                PanelWidgets.textWrappedColored(PanelWidgets.COL_WARNING, "局部缺失: " + tile.message());
            }
        } else {
            int msgCol = tile.model() == null ? PanelWidgets.COL_DANGER : PanelWidgets.COL_WARNING;
            String msg = PanelWidgets.isBlank(tile.message()) ? "无法预览静态模型" : tile.message();
            drawCenteredNote(sx + 10f, sy + 14f, pvW - 20f, msgCol, msg);
            ImGui.setCursorScreenPos(sx, sy + pvH);
            ImGui.dummy(0f, 0f);
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "仅支持静态方块模型预览");
        }

        if (tile != null && tile.model() != null) {
            BlueprintLibrary.Model m = tile.model();
            PanelWidgets.keyValueRow("格式", m.format(), PanelWidgets.COL_TEXT_PRIMARY);
            PanelWidgets.keyValueRow("文件大小", formatBytes(selected.size()), PanelWidgets.COL_TEXT_PRIMARY);
            PanelWidgets.keyValueRow("文件尺寸", PanelWidgets.formatSize(m.bounds().size()), PanelWidgets.COL_TEXT_PRIMARY);
            PanelWidgets.keyValueRow("非空气方块", PanelWidgets.formatVolume(m.blocks()), PanelWidgets.COL_SELECTION);
            PanelWidgets.keyValueRow("文件原点", PanelWidgets.formatPoint(m.origin()), PanelWidgets.COL_TEXT_PRIMARY);
            PanelWidgets.keyValueRow("实体", m.blockEntities() + " 方块 / " + m.entities() + " 普通", PanelWidgets.COL_TEXT_SECONDARY);
            PanelWidgets.keyValueRow("群系", m.biomes() ? "包含" : "不含", PanelWidgets.COL_TEXT_SECONDARY);
            if (!PanelWidgets.isBlank(m.warning())) {
                PanelWidgets.textWrappedColored(PanelWidgets.COL_WARNING, "提示: " + m.warning());
            }
        } else {
            PanelWidgets.keyValueRow("文件大小", formatBytes(selected.size()), PanelWidgets.COL_TEXT_PRIMARY);
        }
    }

    private void drawSaveConvertSection(EditorState editor, boolean compact) {
        PanelWidgets.sectionHeader("保存与转换 (Sponge v2)");
        LibraryState library = editor.library;
        boolean busy = editor.busy();

        float availW = ImGui.getContentRegionAvailX();
        float halfW = Math.max(60f, (availW - 8f) * 0.5f);
        if (PanelWidgets.toggleButton("选区另存##lib_save_mode", halfW, !convertMode, !busy)) {
            convertMode = false;
            pendingOverwrite = null;
        }
        ImGui.sameLine(0f, 8f);
        if (PanelWidgets.toggleButton("选中项转换##lib_conv_mode", halfW, convertMode, !busy)) {
            convertMode = true;
            pendingOverwrite = null;
        }

        boolean hasSelection = editor.selection != null && editor.selection.bounds() != null;
        LibraryState.Tile selectedTile = library.selected == null ? null : library.tile(library.selected);
        boolean canConvertSource = library.selected != null && selectedTile != null && selectedTile.model() != null;

        if (!convertMode) {
            if (!hasSelection) {
                PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "当前无可用选区，请先框选区域。");
            }
            boolean hasAnchor = editor.anchor != null;
            if (!hasAnchor) {
                useAnchor = false;
                ImGui.beginDisabled(true);
            }
            try {
                if (ImGui.checkbox("使用参考点为原点##lib_use_anchor", useAnchor)) {
                    useAnchor = !useAnchor;
                }
            } finally {
                if (!hasAnchor) {
                    ImGui.endDisabled();
                }
            }
            if (busy) {
                ImGui.beginDisabled(true);
            }
            try {
                if (ImGui.checkbox("包含普通实体##lib_inc_ent", includeEntities)) {
                    includeEntities = !includeEntities;
                }
                if (ImGui.checkbox("包含群系##lib_inc_bio", includeBiomes)) {
                    includeBiomes = !includeBiomes;
                }
            } finally {
                if (busy) {
                    ImGui.endDisabled();
                }
            }
        } else {
            if (library.selected == null) {
                PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "请先选择一份蓝图用于转换。");
            } else if (!canConvertSource) {
                PanelWidgets.textWrappedColored(PanelWidgets.COL_WARNING, "当前选中蓝图尚未加载完成或无法读取。");
            } else {
                PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_SECONDARY, "源文件: " + library.selected.path());
            }
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "统一导出为 Sponge v2 (.schem)，保留旧文件。");
        }

        if (PanelWidgets.textInput("相对文件名", "##lib_export_name", "如 house 或 sub/house", exportName, !busy)) {
            pendingOverwrite = null;
        }

        String raw = exportName.get().strip().replace('\\', '/');
        String dest = targetPath(library, raw);
        PanelWidgets.textWrappedColored(
                PanelWidgets.COL_TEXT_SECONDARY,
                "保存位置: " + (dest.isEmpty() ? "(未输入)" : dest));

        SchematicFiles.Entry existing = raw.isEmpty() ? null : library.existing(raw);
        if (pendingOverwrite != null && !pendingOverwrite.equals(existing)) {
            pendingOverwrite = null;
        }
        boolean selfConvert = convertMode && existing != null && existing.equals(library.selected);
        if (selfConvert) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_DANGER, "不可对自身转换，请输入不同的文件名。");
        }

        boolean sourceReady = convertMode ? canConvertSource : hasSelection;
        boolean canSubmit = !busy && sourceReady && !raw.isEmpty() && !selfConvert;

        if (pendingOverwrite != null) {
            PanelWidgets.textWrappedColored(
                    PanelWidgets.COL_WARNING,
                    "目标文件已存在，确认覆盖: " + pendingOverwrite.path());
            String confirmLabel = compact ? "确认覆盖##lib_ow_ok" : "确认覆盖写入##lib_ow_ok";
            if (PanelWidgets.accentButton(confirmLabel, halfW, canSubmit)) {
                SchematicFiles.Entry overwriteTarget = pendingOverwrite;
                pendingOverwrite = null;
                library.export(raw, convertMode, useAnchor, includeEntities, includeBiomes, overwriteTarget);
            }
            ImGui.sameLine(0f, 8f);
            if (PanelWidgets.toggleButton("取消##lib_ow_cancel", halfW, false, !busy)) {
                pendingOverwrite = null;
            }
        } else {
            String actionLabel = convertMode ? "转换为 Sponge v2##lib_do_export" : "保存为 Sponge v2##lib_do_export";
            if (PanelWidgets.accentButton(actionLabel, availW, canSubmit)) {
                if (existing != null) {
                    pendingOverwrite = existing;
                } else {
                    library.export(raw, convertMode, useAnchor, includeEntities, includeBiomes, null);
                }
            }
        }
    }

    private static String targetPath(LibraryState library, String raw) {
        if (raw.isEmpty()) {
            return "";
        }
        String joined = (!library.all && !library.folder.isEmpty()) ? library.folder + "/" + raw : raw;
        return joined.toLowerCase(Locale.ROOT).endsWith(".schem") ? joined : joined + ".schem";
    }

    private static String formatBadge(SchematicFiles.Entry entry, LibraryState.Tile tile) {
        if (tile != null && tile.model() != null) {
            return tile.model().format();
        }
        String lower = entry.name().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".schematic")) {
            return ".schematic";
        }
        return ".schem";
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.1f KiB", bytes / 1024.0);
        }
        return String.format(Locale.ROOT, "%.2f MiB", bytes / (1024.0 * 1024.0));
    }

    private static String ellipsizePath(String path, float maxWidth) {
        if (path == null || path.isEmpty() || ImGui.calcTextSizeX(path) <= maxWidth) {
            return path == null ? "" : path;
        }
        int slash = path.lastIndexOf('/');
        if (slash < 0) {
            return ellipsize(path, maxWidth);
        }
        String dir = path.substring(0, slash);
        String file = path.substring(slash + 1);
        String tail = ".../" + file;
        if (ImGui.calcTextSizeX(tail) > maxWidth) {
            return ellipsize(file, maxWidth);
        }
        int keep = dir.length();
        while (keep > 0 && ImGui.calcTextSizeX(dir.substring(0, keep) + tail) > maxWidth) {
            keep--;
        }
        return keep > 0 ? dir.substring(0, keep) + tail : tail;
    }

    private static String ellipsize(String text, float maxWidth) {
        if (text == null || text.isEmpty() || ImGui.calcTextSizeX(text) <= maxWidth) {
            return text == null ? "" : text;
        }
        String ellipsis = "...";
        float ellW = ImGui.calcTextSizeX(ellipsis);
        int end = text.length();
        while (end > 1 && ImGui.calcTextSizeX(text.substring(0, end)) + ellW > maxWidth) {
            end--;
        }
        return text.substring(0, end) + ellipsis;
    }
}
