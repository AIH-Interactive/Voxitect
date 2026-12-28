// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiStyleVar;
import imgui.type.ImInt;
import java.util.Locale;
import top.aihmc.voxitect.world.EditContext;

final class LocalInspector {
    private final SelectionPanel selectionPanel = new SelectionPanel();
    private final MaterialPanel materialPanel = new MaterialPanel();
    private final ClipboardPanel clipboardPanel = new ClipboardPanel();
    final LibraryPanel libraryPanel = new LibraryPanel();
    private final ShapePanel shapePanel = new ShapePanel();
    private final BuildPanel buildPanel = new BuildPanel();
    private final BrushPanel brushPanel = new BrushPanel();
    private final PathPanel pathPanel = new PathPanel();
    private final ScatterPanel scatterPanel = new ScatterPanel();
    private final HistoryPanel historyPanel = new HistoryPanel();
    private final AdvancedPanel advancedPanel = new AdvancedPanel();
    private final ScenePanel scenePanel = new ScenePanel();
    private final ShelfPanel shelfPanel = new ShelfPanel();
    private final ImInt coordX = new ImInt(0);
    private final ImInt coordY = new ImInt(64);
    private final ImInt coordZ = new ImInt(0);

    private boolean anyCoordActive;

    void draw(EditorState editor, ImGuiRenderer renderer, boolean compact) {
        if (!PanelWidgets.isBlank(editor.error)) {
            PanelWidgets.errorBanner(editor.error);
            ImGui.separator();
        }
        if (editor.conflicts.total() > 0 && PanelWidgets.isBlank(editor.error)) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_DANGER, editor.conflicts.label());
            PanelWidgets.textWrappedColored(PanelWidgets.COL_WARNING,
                    editor.preview != null && editor.preview.inverse()
                            ? "红框内保留当前方块，确认时再次核对" : "红框内的方块已变化，请重新预览");
            ImGui.separator();
        }
        drawWorldSection(editor, renderer);
        ImGui.separator();
        drawToolInspector(editor, renderer, compact);
    }

    void selectionExtras(EditorState editor) {
        boolean busy = editor.busy();
        ImGui.separator();
        if (ImGui.menuItem("取悬停方块为草稿", "", false, !busy && editor.hover != null)) {
            editor.pick(editor.hover);
        }
        if (ImGui.menuItem("沿用当前参考点", "", false, !busy && editor.anchor != null)) {
            editor.pick(editor.anchor);
        }
        if (ImGui.menuItem("重置草稿至 (0, 64, 0)", "", false, !busy)) {
            editor.pick(BlockVector3.at(0, 64, 0));
        }
    }

    void syncCoordinates(EditorState editor) {
        if (anyCoordActive) {
            return;
        }
        BlockVector3 source = editor.draft != null ? editor.draft : editor.anchor;
        if (source != null) {
            coordX.set(source.getX());
            coordY.set(source.getY());
            coordZ.set(source.getZ());
        }
    }

    private void drawWorldSection(EditorState editor, ImGuiRenderer renderer) {
        PanelWidgets.sectionHeader("世界与会话");
        String backend = renderer.backend();
        PanelWidgets.keyValueRow("渲染后端", PanelWidgets.isBlank(backend) ? "未知" : backend.trim(),
                PanelWidgets.COL_ACCENT_TEXT);

        EditContext.Info info = editor.info;
        if (info == null) {
            PanelWidgets.textColored(PanelWidgets.COL_WARNING, "正在读取世界与选区...");
            return;
        }
        String dim = PanelWidgets.isBlank(info.dimension()) ? "未知维度" : info.dimension().trim();
        PanelWidgets.keyValueRow("当前维度", dim, PanelWidgets.COL_TEXT_PRIMARY);
        PanelWidgets.keyValueRow("WorldEdit", info.hasSession() ? "已连接" : "暂无会话",
                info.hasSession() ? PanelWidgets.COL_SUCCESS : PanelWidgets.COL_WARNING);

        long volume = info.selectedVolume();
        if (volume > 0L) {
            PanelWidgets.keyValueRow("当前选区", String.format(Locale.ROOT, "%,d 方块", volume),
                    PanelWidgets.COL_SELECTION);
        } else {
            PanelWidgets.keyValueRow("当前选区", "无选区", PanelWidgets.COL_TEXT_MUTED);
        }
    }

    private void drawToolInspector(EditorState editor, ImGuiRenderer renderer, boolean compact) {
        switch (editor.tool) {
            case SELECT, SHIFT -> selectionPanel.draw(editor, renderer, compact);
            case SHAPE -> shapePanel.draw(editor, renderer, compact);
            case BUILD -> buildPanel.draw(editor, renderer, compact);
            case BRUSH -> brushPanel.draw(editor, renderer, compact);
            case PATH -> pathPanel.draw(editor, renderer, compact);
            case SCATTER -> scatterPanel.draw(editor, renderer, compact);
            case MATERIAL -> materialPanel.draw(editor, renderer, compact);
            case CLIPBOARD -> clipboardPanel.draw(editor, renderer, compact);
            case LIBRARY -> libraryPanel.drawInspector(editor, renderer, compact);
            case HISTORY -> historyPanel.draw(editor, compact);
            case EXPRESSION, FLUID -> advancedPanel.draw(editor, renderer, compact);
            case RULER, NOTE -> scenePanel.draw(editor, renderer, compact);
            case DRAFTS -> shelfPanel.draw(editor, compact);
            default -> drawCoordinateSection(editor);
        }
    }

    static void analyzeSelection(EditorState editor) {
        if (!canAnalyzeSelection(editor)) {
            return;
        }
        if (editor.tool != EditorTool.SELECT && editor.tool != EditorTool.SHIFT) {
            editor.select(EditorTool.SELECT);
        }
        editor.analyze();
    }

    static boolean canAnalyzeSelection(EditorState editor) {
        return !editor.busy()
                && !editor.hasDraft()
                && editor.selection != null
                && editor.selection.bounds() != null;
    }

    private void drawCoordinateSection(EditorState editor) {
        PanelWidgets.sectionHeader("参考点与草稿");
        PanelWidgets.keyValueRow("悬停方块", PanelWidgets.formatPoint(editor.hover),
                editor.hover != null ? PanelWidgets.COL_TEXT_PRIMARY : PanelWidgets.COL_TEXT_MUTED);
        PanelWidgets.keyValueRow("当前参考点",
                editor.anchor != null ? PanelWidgets.formatPoint(editor.anchor) : "未设定",
                editor.anchor != null ? PanelWidgets.COL_WARNING : PanelWidgets.COL_TEXT_MUTED);

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_MUTED, "草稿坐标 (仅本地，不写入世界)");
        boolean busy = editor.busy();
        boolean edited = false;
        boolean activeNow = false;

        if (busy) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            float availW = ImGui.getContentRegionAvailX();
            float labelW = 20f;
            float inputW = Math.max(60f, availW - labelW - 4f);

            ImGui.alignTextToFramePadding();
            PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "X");
            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(inputW);
            edited |= ImGui.inputInt("##coord_x", coordX, 0, 0);
            activeNow |= ImGui.isItemActive();

            ImGui.alignTextToFramePadding();
            PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "Y");
            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(inputW);
            edited |= ImGui.inputInt("##coord_y", coordY, 0, 0);
            activeNow |= ImGui.isItemActive();

            ImGui.alignTextToFramePadding();
            PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "Z");
            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(inputW);
            edited |= ImGui.inputInt("##coord_z", coordZ, 0, 0);
            activeNow |= ImGui.isItemActive();
        } finally {
            ImGui.popStyleVar();
            if (busy) {
                ImGui.endDisabled();
            }
        }
        anyCoordActive = activeNow;
        if (edited && !busy) {
            editor.pick(BlockVector3.at(coordX.get(), coordY.get(), coordZ.get()));
        }

        float availW = ImGui.getContentRegionAvailX();
        float halfW = Math.max(60f, (availW - 8f) * 0.5f);
        boolean canConfirm = editor.canConfirm();
        if (!canConfirm) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleColor(ImGuiCol.Button, PanelWidgets.COL_ACCENT);
        try {
            if (ImGui.button("确认##insp_confirm", halfW, 0f)) {
                editor.confirm();
            }
        } finally {
            ImGui.popStyleColor();
            if (!canConfirm) {
                ImGui.endDisabled();
            }
        }

        ImGui.sameLine(0f, 8f);
        boolean canCancel = !busy && editor.draft != null;
        if (!canCancel) {
            ImGui.beginDisabled(true);
        }
        try {
            if (ImGui.button("取消##insp_cancel", halfW, 0f)) {
                editor.cancel();
            }
        } finally {
            if (!canCancel) {
                ImGui.endDisabled();
            }
        }
    }
}
