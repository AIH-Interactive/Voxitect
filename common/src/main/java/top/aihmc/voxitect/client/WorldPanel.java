// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.client.EditorKeybindings.Action;
import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import imgui.ImGuiViewport;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImInt;
import java.util.Locale;
import top.aihmc.voxitect.world.EditContext;

final class WorldPanel {
    final KeybindingPanel shortcuts = new KeybindingPanel();
    private static final String TOOLBAR_ID = "##voxitect_toolbar";
    private static final String RAIL_ID = "##voxitect_tool_rail";
    private static final String INSPECTOR_ID = "属性检查器##voxitect_inspector";
    private static final String CONFIRM_ID = "##voxitect_confirm_bar";
    private static final String STATUS_ID = "##voxitect_status_bar";
    private static final String HELP_ID = "快捷键一览##voxitect_help";

    private static final int CHROME_FLAGS =
            ImGuiWindowFlags.NoTitleBar
                    | ImGuiWindowFlags.NoResize
                    | ImGuiWindowFlags.NoMove
                    | ImGuiWindowFlags.NoCollapse
                    | ImGuiWindowFlags.NoSavedSettings
                    | ImGuiWindowFlags.NoScrollbar
                    | ImGuiWindowFlags.NoScrollWithMouse;

    private static final int RAIL_FLAGS =
            ImGuiWindowFlags.NoTitleBar
                    | ImGuiWindowFlags.NoResize
                    | ImGuiWindowFlags.NoMove
                    | ImGuiWindowFlags.NoCollapse
                    | ImGuiWindowFlags.NoSavedSettings;

    private static final int INSPECTOR_FLAGS =
            ImGuiWindowFlags.NoTitleBar
                    | ImGuiWindowFlags.NoResize
                    | ImGuiWindowFlags.NoCollapse
                    | ImGuiWindowFlags.NoSavedSettings;

    private static final int CONFIRM_FLAGS =
            ImGuiWindowFlags.NoTitleBar
                    | ImGuiWindowFlags.NoResize
                    | ImGuiWindowFlags.NoMove
                    | ImGuiWindowFlags.NoCollapse
                    | ImGuiWindowFlags.NoSavedSettings
                    | ImGuiWindowFlags.AlwaysAutoResize;

    private static final int HELP_FLAGS =
            ImGuiWindowFlags.NoResize
                    | ImGuiWindowFlags.NoCollapse
                    | ImGuiWindowFlags.NoSavedSettings
                    | ImGuiWindowFlags.AlwaysAutoResize;

    private static final float TOOLBAR_H = 40f;
    private static final float RAIL_W = 48f;
    private static final float STATUS_H = 26f;

    private final PanelWidgets widgets = new PanelWidgets();
    private final SelectionPanel selectionPanel = new SelectionPanel();
    private final MaterialPanel materialPanel = new MaterialPanel();
    private final ClipboardPanel clipboardPanel = new ClipboardPanel();
    private final LibraryPanel libraryPanel = new LibraryPanel();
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

    private boolean inspectorVisible = true;
    private boolean compactInspector = false;
    private boolean helpOpen = false;
    private boolean layoutResetPending = true;
    private float lastVpW = -1f;
    private float lastVpH = -1f;
    private boolean anyCoordActive = false;

    WorldPanel() {}

    void draw(EditorState editor, ImGuiRenderer renderer) {
        ImGuiViewport vp = ImGui.getMainViewport();
        float vpX = vp.getPosX();
        float vpY = vp.getPosY();
        float vpW = vp.getSizeX();
        float vpH = vp.getSizeY();
        if (vpW <= 0f || vpH <= 0f) {
            return;
        }

        boolean compact = vpW < 960f || vpH < 540f;
        if (vpW != lastVpW || vpH != lastVpH) {
            lastVpW = vpW;
            lastVpH = vpH;
            layoutResetPending = true;
        }

        syncCoordinates(editor);

        PanelWidgets.pushBaseTheme(compact);
        try {
            float menuH = drawMainMenuBar(editor);
            float topY = vpY + menuH;
            drawToolbar(editor, renderer, vpX, topY, vpW, compact);

            float bodyY = topY + TOOLBAR_H;
            float bodyH = Math.max(80f, vpH - menuH - TOOLBAR_H - STATUS_H);
            drawToolRail(editor, renderer, vpX, bodyY, bodyH);

            float rightW = computeInspectorWidth(vpW, compact);
            if (inspectorVisible && !editor.camera.design.open) {
                drawInspector(editor, renderer, vpX + vpW - rightW, bodyY, rightW, bodyH, compact);
            }

            float centerLeft = vpX + RAIL_W;
            float centerRight = vpX + vpW - (inspectorVisible ? rightW : 0f);
            if (editor.tool == EditorState.Tool.LIBRARY && !editor.file.active()) {
                libraryPanel.drawBrowser(editor, renderer, centerLeft, bodyY, centerRight - centerLeft, bodyH, compact);
            }
            if (editor.hasDraft()) {
                drawConfirmBar(editor, renderer, centerLeft, centerRight, vpY + vpH - STATUS_H - 8f, compact);
            }

            drawStatusBar(editor, vpX, vpY + vpH - STATUS_H, vpW, compact);

            if (helpOpen) {
                drawHelpWindow(vpX + vpW * 0.5f, vpY + vpH * 0.5f);
            }
            shortcuts.draw();
            layoutResetPending = false;
        } finally {
            PanelWidgets.popBaseTheme();
        }
    }

    private float computeInspectorWidth(float vpW, boolean compact) {
        float preferred = compact ? 236f : (compactInspector || vpW <= 1366f ? 260f : 288f);
        float maxAllowed = Math.max(200f, vpW - RAIL_W - 120f);
        return Math.min(preferred, maxAllowed);
    }

    private void syncCoordinates(EditorState editor) {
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

    private float drawMainMenuBar(EditorState editor) {
        float height = 26f;
        boolean busy = editor.busy();
        if (ImGui.beginMainMenuBar()) {
            try {
                height = ImGui.getWindowHeight();
                if (ImGui.beginMenu("文件")) {
                    try {
                        if (ImGui.menuItem("刷新世界信息", "", false, !busy)) {
                            editor.refresh();
                        }
                        ImGui.separator();
                        if (ImGui.menuItem("返回游戏视口", "Esc", false, !busy)) {
                            editor.exitRequested = true;
                        }
                    } finally {
                        ImGui.endMenu();
                    }
                }
                if (ImGui.beginMenu("编辑")) {
                    try {
                        boolean previewHistory = editor.previewHistory();
                        if (ImGui.menuItem(previewHistory ? "预览撤销" : "撤销 (WorldEdit)",
                                Action.UNDO.key(), false, editor.canHistory(false))) {
                            editor.history(false);
                        }
                        if (ImGui.menuItem(previewHistory ? "预览重做" : "重做 (WorldEdit)",
                                Action.REDO.key(), false, editor.canHistory(true))) {
                            editor.history(true);
                        }
                        ImGui.separator();
                        String confirmTitle = editor.history.target >= 0
                                ? "确认历史定位"
                                : (editor.scene.pending()
                                ? "确认本地标注"
                                : (editor.shape.pending != null
                                ? (editor.shape.pending.cells().members().isEmpty() ? "确认清除选区" : "确认复合选区")
                                : (editor.preview != null
                                ? "确认写入 (" + editor.preview.name() + ")"
                                : (editor.frameDraft != null ? "确认选框" : "确认参考点"))));
                        if (ImGui.menuItem(confirmTitle, "Enter", false, editor.canConfirm())) {
                            editor.confirm();
                        }
                        String cancelTitle = editor.file.active()
                                ? "返回图库"
                                : (editor.preview != null ? "取消预览" : "取消草稿");
                        if (ImGui.menuItem(cancelTitle, "Esc", false, !busy && (editor.hasDraft() || editor.file.active()))) {
                            editor.cancel();
                        }
                    } finally {
                        ImGui.endMenu();
                    }
                }
                if (ImGui.beginMenu("选择")) {
                    try {
                        if (ImGui.menuItem("取消选择", Action.DESELECT.key(), false, editor.canDeselect())) {
                            editor.deselect();
                        }
                        ImGui.separator();
                        boolean canAnalyze = canAnalyzeSelection(editor);
                        if (ImGui.menuItem("框选工具", "", editor.tool == EditorState.Tool.SELECT, !busy)) {
                            editor.select(EditorState.Tool.SELECT);
                        }
                        if (ImGui.menuItem("平移选框工具", "", editor.tool == EditorState.Tool.SHIFT, !busy)) {
                            editor.select(EditorState.Tool.SHIFT);
                        }
                        if (ImGui.menuItem("复合选区工具", "", editor.tool == EditorState.Tool.SHAPE, !busy)) {
                            editor.select(EditorState.Tool.SHAPE);
                        }
                        if (ImGui.menuItem("分析选区方块", "", false, canAnalyze)) {
                            analyzeSelection(editor);
                        }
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
                    } finally {
                        ImGui.endMenu();
                    }
                }
                if (ImGui.beginMenu("视图")) {
                    try {
                        if (ImGui.menuItem("建筑设计", Action.DESIGN.key(), editor.camera.design.open, true)) {
                            editor.camera.design.open = !editor.camera.design.open;
                        }
                        if (ImGui.menuItem("俯视", Action.OVERHEAD.key(), false, true)) {
                            editor.overhead();
                        }
                        if (ImGui.menuItem("复位", Action.RESET_CAMERA.key(), false, true)) {
                            editor.resetCamera();
                        }
                        ImGui.separator();
                        if (ImGui.menuItem("显示方块辅助线", "", editor.showGuides, true)) {
                            editor.showGuides = !editor.showGuides;
                        }
                        if (ImGui.menuItem("隐藏自己", "", editor.hideSelf, true)) {
                            editor.hideSelf = !editor.hideSelf;
                        }
                        ImGui.separator();
                        if (ImGui.menuItem("紧凑检查器宽度", "", compactInspector, true)) {
                            compactInspector = !compactInspector;
                            layoutResetPending = true;
                        }
                    } finally {
                        ImGui.endMenu();
                    }
                }
                if (ImGui.beginMenu("工具")) {
                    try {
                        for (EditorState.Tool tool : EditorState.Tool.values()) {
                            if (ImGui.menuItem(tool.label, "", editor.tool == tool, !busy)) {
                                editor.select(tool);
                            }
                        }
                    } finally {
                        ImGui.endMenu();
                    }
                }
                if (ImGui.beginMenu("窗口")) {
                    try {
                        if (ImGui.menuItem("快捷键设置")) shortcuts.open();
                        if (ImGui.menuItem("右侧属性检查器", "", inspectorVisible, true)) {
                            inspectorVisible = !inspectorVisible;
                        }
                        if (ImGui.menuItem("快捷键一览", "", helpOpen, true)) {
                            helpOpen = !helpOpen;
                        }
                        ImGui.separator();
                        if (ImGui.menuItem("重置默认布局", "", false, true)) {
                            inspectorVisible = true;
                            layoutResetPending = true;
                        }
                    } finally {
                        ImGui.endMenu();
                    }
                }
                if (ImGui.beginMenu("帮助")) {
                    try {
                        if (ImGui.menuItem("快捷键一览", "", helpOpen, true)) {
                            helpOpen = true;
                        }
                    } finally {
                        ImGui.endMenu();
                    }
                }
            } finally {
                ImGui.endMainMenuBar();
            }
        }
        return height;
    }

    private void drawToolbar(EditorState editor, ImGuiRenderer renderer, float x, float y, float w, boolean compact) {
        ImGui.setNextWindowPos(x, y, ImGuiCond.Always);
        ImGui.setNextWindowSize(w, TOOLBAR_H, ImGuiCond.Always);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, PanelWidgets.COL_CHROME);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 8f, 4f);
        try {
            if (ImGui.begin(TOOLBAR_ID, CHROME_FLAGS)) {
                boolean busy = editor.busy();
                ImGui.alignTextToFramePadding();
                PanelWidgets.textColored(PanelWidgets.COL_ACCENT_TEXT, "Voxitect");
                if (!compact) {
                    ImGui.sameLine(0f, 8f);
                    PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "当前工具: " + editor.tool.label);
                }

                boolean previewHistory = editor.previewHistory();
                boolean canUndo = editor.canHistory(false);
                boolean canRedo = editor.canHistory(true);
                ImGui.sameLine(0f, compact ? 8f : 16f);
                if (widgets.iconButton("##tb_undo", renderer.icon("undo"), false, canUndo,
                        previewHistory
                                ? (canUndo ? "预览撤销 (" + Action.UNDO.key() + ")" : "暂无可撤销预览")
                                : (canUndo ? "撤销一笔 (WorldEdit, " + Action.UNDO.key() + ")" : "忙碌或存在草稿/预览时不可撤销"))) {
                    editor.history(false);
                }
                ImGui.sameLine(0f, 4f);
                if (widgets.iconButton("##tb_redo", renderer.icon("redo"), false, canRedo,
                        previewHistory
                                ? (canRedo ? "预览重做 (" + Action.REDO.key() + ")" : "暂无可重做预览")
                                : (canRedo ? "重做一笔 (WorldEdit, " + Action.REDO.key() + ")" : "忙碌或存在草稿/预览时不可重做"))) {
                    editor.history(true);
                }
                ImGui.sameLine(0f, 4f);
                if (widgets.iconButton("##tb_refresh", renderer.icon("refresh"), false, !busy,
                        busy ? "正在读取世界..." : "刷新世界与选区信息")) {
                    editor.refresh();
                }
                ImGui.sameLine(0f, 4f);
                if (widgets.iconButton("##tb_guides", renderer.icon("grid"), editor.showGuides, true,
                        editor.showGuides ? "隐藏方块辅助线" : "显示方块辅助线")) {
                    editor.showGuides = !editor.showGuides;
                }
                ImGui.sameLine(0f, 4f);
                if (widgets.iconButton("##tb_stats", renderer.icon("stats"), false, canAnalyzeSelection(editor),
                        "分析当前选区方块分布")) {
                    analyzeSelection(editor);
                }
                ImGui.sameLine(0f, 4f);
                if (widgets.iconButton("##tb_inspector", renderer.icon("expand"), inspectorVisible, true,
                        inspectorVisible ? "收起属性检查器" : "展开属性检查器")) {
                    inspectorVisible = !inspectorVisible;
                }
                ImGui.sameLine(0f, 4f);
                if (widgets.iconButton("##tb_help", renderer.icon("info"), helpOpen, true, "快捷键一览")) {
                    helpOpen = !helpOpen;
                }

                if (ImGui.getItemRectMaxX() - x + 76f <= w - 48f) {
                    ImGui.sameLine(0f, 4f);
                    if (widgets.iconButton("##tb_overhead", renderer.icon("frame"), false, true, "俯视 " + Action.OVERHEAD.key())) {
                        editor.overhead();
                    }
                    ImGui.sameLine(0f, 4f);
                    if (widgets.iconButton("##tb_reset_cam", renderer.icon("home"), false, true, "复位 " + Action.RESET_CAMERA.key())) {
                        editor.resetCamera();
                    }
                }

                float exitX = Math.max(ImGui.getCursorPosX() + 8f, w - 40f);
                ImGui.sameLine(exitX);
                if (widgets.iconButton("##tb_exit", renderer.icon("cancel"), false, !busy, "返回游戏视口 (Esc)")) {
                    editor.exitRequested = true;
                }
            }
        } finally {
            ImGui.end();
            ImGui.popStyleVar(2);
            ImGui.popStyleColor();
        }
    }

    private void drawToolRail(EditorState editor, ImGuiRenderer renderer, float x, float y, float h) {
        ImGui.setNextWindowPos(x, y, ImGuiCond.Always);
        ImGui.setNextWindowSize(RAIL_W, h, ImGuiCond.Always);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, PanelWidgets.COL_CHROME);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 8f, 8f);
        try {
            if (ImGui.begin(RAIL_ID, RAIL_FLAGS)) {
                boolean busy = editor.busy();
                for (EditorState.Tool tool : EditorState.Tool.values()) {
                    if (widgets.iconButton("##tool_" + tool.name(), renderer.icon(tool.icon),
                            editor.tool == tool, !busy, toolTooltip(tool))) {
                        editor.select(tool);
                    }
                }
            }
        } finally {
            ImGui.end();
            ImGui.popStyleVar(2);
            ImGui.popStyleColor();
        }
    }

    private void drawInspector(
            EditorState editor, ImGuiRenderer renderer, float x, float y, float w, float h, boolean compact) {
        int posCond = layoutResetPending ? ImGuiCond.Always : ImGuiCond.FirstUseEver;
        ImGui.setNextWindowPos(x, y, posCond);
        ImGui.setNextWindowSize(w, h, ImGuiCond.Always);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, compact ? 8f : 12f, compact ? 8f : 10f);
        try {
            if (ImGui.begin(INSPECTOR_ID, INSPECTOR_FLAGS)) {
                drawInspectorHeader();
                ImGui.separator();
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
                ImGui.separator();
                drawOptionsSection(editor);
            }
        } finally {
            ImGui.end();
            ImGui.popStyleVar();
        }
    }

    private void drawInspectorHeader() {
        float startX = ImGui.getCursorPosX();
        float availW = ImGui.getContentRegionAvailX();
        ImGui.alignTextToFramePadding();
        PanelWidgets.textColored(PanelWidgets.COL_TEXT_PRIMARY, "属性检查器");
        float btnW = 48f;
        ImGui.sameLine(startX + Math.max(0f, availW - btnW));
        if (ImGui.button("收起##hide_insp", btnW, 0f)) {
            inspectorVisible = false;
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

    private static void analyzeSelection(EditorState editor) {
        if (!canAnalyzeSelection(editor)) {
            return;
        }
        if (editor.tool != EditorState.Tool.SELECT && editor.tool != EditorState.Tool.SHIFT) {
            editor.select(EditorState.Tool.SELECT);
        }
        editor.analyze();
    }

    private static boolean canAnalyzeSelection(EditorState editor) {
        return !editor.busy()
                && !editor.hasDraft()
                && editor.selection != null
                && editor.selection.bounds() != null;
    }

    private static String toolTooltip(EditorState.Tool tool) {
        return switch (tool) {
            case INSPECT -> "取点: 左键点击或拖动吸附方块格";
            case HAND -> "查看: 左键拖动平移视角，右键拖动独立旋转视角";
            case SELECT -> "框选: 左键点击或拖动选择长方体两角点";
            case SHIFT -> "平移选框: 左键拖动仅平移选区边界";
            case SHAPE -> "复合选区: 魔棒、几何、多边形、手绘、套索与筛选";
            case BUILD -> "建造: 手绘、几何、围墙、堆叠、阵列、挤出、拖抹、擦除与镜像";
            case BRUSH -> "笔刷与地形: 18 种材质、地形、雕刻与群系笔刷，左键落笔松开预览";
            case PATH -> "路径与建模: 公路、管道、曲面、文字与旋转扭转建模";
            case SCATTER -> "蓝图散布: 从选区生成或左键拖画追加散布，点击预览选中微调";
            case MATERIAL -> "填充与换材: 预览并执行选区填充、替换或清空";
            case CLIPBOARD -> "剪贴板: 复制/剪切/移动/副本/粘贴，左键点击方块顶面定落点";
            case LIBRARY -> "蓝图库: 浏览、预览并保存/转换 WorldEdit 蓝图";
            case HISTORY -> "历史: 撤销/重做、共享历史时间线、里程碑与独立恢复";
            case EXPRESSION -> "表达式笔刷: 按公式对选区或落笔范围求值替换双材质";
            case FLUID -> "流体模拟: 有限步数水/熔岩扩散预览";
            case RULER -> "标尺测量: 多点测距、坐标差、欧氏/曼哈顿距离与选框范围";
            case NOTE -> "场景标注: 本地文字、画笔、轮廓、图片标注与管理";
            case DRAFTS -> "草稿箱: 切换工具时自动保存本地草稿，按当前世界恢复预览";
            default -> tool.label;
        };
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

    private void drawOptionsSection(EditorState editor) {
        PanelWidgets.sectionHeader("视图与操作");
        if (ImGui.checkbox("显示方块辅助线##opt_guides", editor.showGuides)) {
            editor.showGuides = !editor.showGuides;
        }
        float availW = ImGui.getContentRegionAvailX();
        float halfW = Math.max(60f, (availW - 8f) * 0.5f);
        boolean busy = editor.busy();
        if (busy) {
            ImGui.beginDisabled(true);
        }
        try {
            if (ImGui.button("刷新##opt_refresh", halfW, 0f)) {
                editor.refresh();
            }
        } finally {
            if (busy) {
                ImGui.endDisabled();
            }
        }
        ImGui.sameLine(0f, 8f);
        if (ImGui.button("快捷键设置##opt_help", halfW, 0f)) {
            shortcuts.open();
        }
    }

    private void drawConfirmBar(
            EditorState editor, ImGuiRenderer renderer, float left, float right, float bottomY, boolean compact) {
        float centerX = (left + right) * 0.5f;
        ImGui.setNextWindowPos(centerX, bottomY, ImGuiCond.Always, 0.5f, 1.0f);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, PanelWidgets.COL_CHROME);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 10f, 6f);
        try {
            if (ImGui.begin(CONFIRM_ID, CONFIRM_FLAGS)) {
                ImGui.alignTextToFramePadding();
                String suffix;
                String okTip;
                String cancelTip;
                int labelColor;
                if (editor.history.target >= 0) {
                    suffix = compact ? "" : " · 将依次修改世界";
                    okTip = "确认定位共享历史 (Enter)";
                    cancelTip = "取消定位 (Esc)";
                    labelColor = PanelWidgets.COL_WARNING;
                } else if (editor.scene.pending()) {
                    suffix = compact ? "" : " · 仅本地，不改世界";
                    okTip = "确认本地标注 (Enter)";
                    cancelTip = "取消标注草稿 (Esc)";
                    labelColor = PanelWidgets.COL_SELECTION;
                } else if (editor.shape.pending != null) {
                    boolean empty = editor.shape.pending.cells().members().isEmpty();
                    suffix = compact ? "" : (empty ? " · 确认将清除选区" : " · 仅更新选区，不改方块");
                    okTip = empty ? "确认清除当前选区 (Enter)" : "确认更新复合选区 (Enter)";
                    cancelTip = "取消预览 (Esc)";
                    labelColor = empty ? PanelWidgets.COL_WARNING : PanelWidgets.COL_SELECTION;
                } else if (editor.preview != null) {
                    suffix = compact ? "" : " · 将写入世界";
                    okTip = "确认写入世界 (Enter)";
                    cancelTip = "取消预览 (Esc)";
                    labelColor = PanelWidgets.COL_WARNING;
                } else if (editor.frameDraft != null) {
                    suffix = compact ? "" : " · 仅更新选区";
                    okTip = "确认更新选区 (Enter)";
                    cancelTip = "取消草稿 (Esc)";
                    labelColor = PanelWidgets.COL_SELECTION;
                } else {
                    suffix = compact ? "" : " · 仅本地参考点";
                    okTip = "确认参考点 (Enter)";
                    cancelTip = "取消草稿 (Esc)";
                    labelColor = PanelWidgets.COL_SELECTION;
                }
                PanelWidgets.textColored(labelColor, editor.draftLabel() + suffix);

                ImGui.sameLine(0f, 10f);
                if (widgets.iconButton("##cfm_ok", renderer.icon("confirm"), true, editor.canConfirm(), okTip)) {
                    editor.confirm();
                }
                ImGui.sameLine(0f, 4f);
                if (widgets.iconButton("##cfm_cancel", renderer.icon("cancel"), false,
                        !editor.busy() && editor.hasDraft(), cancelTip)) {
                    editor.cancel();
                }
            }
        } finally {
            ImGui.end();
            ImGui.popStyleVar();
            ImGui.popStyleColor();
        }
    }

    private void drawStatusBar(EditorState editor, float x, float y, float w, boolean compact) {
        ImGui.setNextWindowPos(x, y, ImGuiCond.Always);
        ImGui.setNextWindowSize(w, STATUS_H, ImGuiCond.Always);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, PanelWidgets.COL_MENU_BAR);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 10f, 3f);
        try {
            if (ImGui.begin(STATUS_ID, CHROME_FLAGS)) {
                if (editor.busy()) {
                    PanelWidgets.textColored(PanelWidgets.COL_WARNING, "处理中...");
                } else if (!PanelWidgets.isBlank(editor.error)) {
                    PanelWidgets.textColored(PanelWidgets.COL_DANGER, "错误: " + editor.error.trim());
                } else {
                    if (editor.conflicts.total() > 0) {
                        PanelWidgets.textColored(PanelWidgets.COL_DANGER, editor.conflicts.label()
                                + (editor.preview != null && editor.preview.inverse() ? " · 跳过冲突" : " · 请重新预览"));
                    } else {
                        String status = PanelWidgets.isBlank(editor.status) ? "就绪" : editor.status.trim();
                        PanelWidgets.textColored(PanelWidgets.COL_TEXT_PRIMARY, status);
                    }
                }

                String hint = compact
                        ? "滚轮缩放 · 中键平移 · 右键旋转 · " + Action.OVERHEAD.key() + " 俯视 · " + Action.RESET_CAMERA.key() + " 复位"
                        : "滚轮指向缩放 · 中键/查看左键平移 · 右键独立旋转 · " + Action.OVERHEAD.key() + " 俯视 · " + Action.RESET_CAMERA.key() + " 复位 · Esc 返回";
                float hintW = ImGui.calcTextSizeX(hint);
                float rightX = w - hintW - 12f;
                if (rightX > ImGui.getCursorPosX() + 16f) {
                    ImGui.sameLine(rightX);
                    PanelWidgets.textColored(PanelWidgets.COL_TEXT_MUTED, hint);
                }
            }
        } finally {
            ImGui.end();
            ImGui.popStyleVar(2);
            ImGui.popStyleColor();
        }
    }

    private void drawHelpWindow(float centerX, float centerY) {
        ImGui.setNextWindowPos(centerX, centerY, ImGuiCond.FirstUseEver, 0.5f, 0.5f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 14f, 10f);
        try {
            if (ImGui.begin(HELP_ID, HELP_FLAGS)) {
                PanelWidgets.keyValueRow("左键点击/拖动", "取点/框选，查看工具为平移", PanelWidgets.COL_TEXT_PRIMARY);
                PanelWidgets.keyValueRow("右键拖动", "独立旋转编辑器视角", PanelWidgets.COL_TEXT_PRIMARY);
                PanelWidgets.keyValueRow("中键拖动", "平移编辑器视角", PanelWidgets.COL_TEXT_PRIMARY);
                PanelWidgets.keyValueRow("滚轮", "指向位置缩放视角", PanelWidgets.COL_TEXT_PRIMARY);
                for (var action : Action.values()) {
                    PanelWidgets.keyValueRow(action.key(), action.title, PanelWidgets.COL_TEXT_PRIMARY);
                }
                PanelWidgets.keyValueRow("Enter", "确认参考点 / 选框 / 写入预览", PanelWidgets.COL_TEXT_PRIMARY);
                PanelWidgets.keyValueRow("Esc", "取消草稿或预览，或返回游戏", PanelWidgets.COL_TEXT_PRIMARY);
                ImGui.separator();
                if (ImGui.button("关闭##close_help", 80f, 0f)) {
                    helpOpen = false;
                }
            }
        } finally {
            ImGui.end();
            ImGui.popStyleVar();
        }
    }
}
