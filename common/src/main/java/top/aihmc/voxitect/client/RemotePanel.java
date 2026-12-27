// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.client.EditorKeybindings.Action;
import imgui.ImGui;
import imgui.ImGuiViewport;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message.Op;

/** Remote editor chrome, edit tools, and selection inspector. Independent of WorldEdit classes. */
final class RemotePanel {
    final KeybindingPanel shortcuts = new KeybindingPanel();
    private static final String TOOLS_ID = "远程编辑##voxitect_remote_tools";
    private static final String INSPECTOR_ID = "选区信息##voxitect_remote_inspector";
    private static final String STATUS_ID = "##voxitect_remote_status";

    private static final int CHROME_FLAGS =
            ImGuiWindowFlags.NoTitleBar
                    | ImGuiWindowFlags.NoResize
                    | ImGuiWindowFlags.NoMove
                    | ImGuiWindowFlags.NoCollapse
                    | ImGuiWindowFlags.NoSavedSettings
                    | ImGuiWindowFlags.NoScrollbar
                    | ImGuiWindowFlags.NoScrollWithMouse;

    private static final int SIDE_PANEL_FLAGS =
            ImGuiWindowFlags.NoTitleBar
                    | ImGuiWindowFlags.NoResize
                    | ImGuiWindowFlags.NoMove
                    | ImGuiWindowFlags.NoCollapse
                    | ImGuiWindowFlags.NoSavedSettings;

    private static final float STATUS_H = 26f;

    // D0 dark theme palette
    private static final int COL_MENU_BAR = rgba(0x14, 0x16, 0x1B, 0xF5);
    private static final int COL_PANEL_BG = rgba(0x1F, 0x22, 0x29, 0xEE);
    static final int COL_RAISED_BG = rgba(0x27, 0x2B, 0x33, 0xFF);
    private static final int COL_HOVER_BG = rgba(0x2F, 0x35, 0x41, 0xFF);
    private static final int COL_INPUT_BG = rgba(0x13, 0x15, 0x1A, 0xFF);
    private static final int COL_BORDER = rgba(0x32, 0x37, 0x42, 0xFF);
    private static final int COL_DIVIDER = rgba(0x2A, 0x2F, 0x3A, 0xFF);
    private static final int COL_POPUP_BG = rgba(0x18, 0x1A, 0x1F, 0xF8);

    static final int COL_TEXT_PRIMARY = rgba(0xE6, 0xE9, 0xEF, 0xFF);
    static final int COL_TEXT_SECONDARY = rgba(0x9B, 0xA3, 0xB4, 0xFF);
    static final int COL_TEXT_MUTED = rgba(0x6B, 0x72, 0x80, 0xFF);

    private static final int COL_ACCENT = rgba(0x3B, 0x82, 0xF6, 0xFF);
    static final int COL_ACCENT_SOFT = rgba(0x3B, 0x82, 0xF6, 0x38);
    static final int COL_ACCENT_TEXT = rgba(0x93, 0xC5, 0xFD, 0xFF);
    static final int COL_SUCCESS = rgba(0x22, 0xC5, 0x5E, 0xFF);
    static final int COL_WARNING = rgba(0xF5, 0x9E, 0x0B, 0xFF);
    static final int COL_DANGER = rgba(0xEF, 0x44, 0x44, 0xFF);

    private final RemoteToolPanel toolPanel = new RemoteToolPanel();
    private final RemoteLibraryPanel libraryPanel = new RemoteLibraryPanel();
    private final RemoteHistoryPanel historyPanel = new RemoteHistoryPanel();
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

    private boolean toolsVisible = true;
    private boolean inspectorVisible = true;

    RemotePanel() {}

    void draw(
            RemoteEditor editor,
            ImGuiRenderer renderer,
            Runnable onOverhead,
            Runnable onResetCamera,
            Runnable onClose) {
        ImGuiViewport vp = ImGui.getMainViewport();
        float vpX = vp.getPosX();
        float vpY = vp.getPosY();
        float vpW = vp.getSizeX();
        float vpH = vp.getSizeY();
        if (vpW <= 0f || vpH <= 0f) {
            return;
        }

        syncInputs(editor);

        boolean compact = vpW < 960f || vpH < 540f;
        pushTheme(compact);
        try {
            float menuH = drawMainMenuBar(editor, vpW, compact, onOverhead, onResetCamera, onClose);
            float bodyY = vpY + menuH;
            float bodyH = Math.max(80f, vpH - menuH - STATUS_H);

            if (editor.library.visible) {
                libraryPanel.draw(editor, renderer, vpX, bodyY, vpW, bodyH, compact);
            } else {
                float maxSide = Math.max(176f, (vpW - (compact ? 120f : 240f)) * 0.5f);
                float sideW = Math.min(compact ? 212f : (vpW <= 1366f ? 256f : 280f), maxSide);

                if (toolsVisible) {
                    drawToolsPanel(editor, renderer, vpX, bodyY, sideW, bodyH, compact, onOverhead, onResetCamera);
                }
                if (inspectorVisible && !editor.camera.design.open) {
                    drawInspectorPanel(editor, vpX + vpW - sideW, bodyY, sideW, bodyH, compact);
                }
                historyPanel.draw(editor, vpX, bodyY, vpW, bodyH, compact);
            }

            drawStatusBar(editor, vpX, vpY + vpH - STATUS_H, vpW, compact);
            shortcuts.draw();
        } finally {
            popTheme();
        }
    }

    private void syncInputs(RemoteEditor editor) {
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

    private float drawMainMenuBar(
            RemoteEditor editor,
            float vpW,
            boolean compact,
            Runnable onOverhead,
            Runnable onResetCamera,
            Runnable onClose) {
        float height = 26f;
        if (ImGui.beginMainMenuBar()) {
            try {
                height = ImGui.getWindowHeight();
                textColored(COL_ACCENT_TEXT, "Voxitect");
                ImGui.sameLine(0f, 12f);

                if (ImGui.beginMenu("视图")) {
                    try {
                        if (ImGui.menuItem("建筑设计", Action.DESIGN.key(), editor.camera.design.open, true)) {
                            editor.camera.design.open = !editor.camera.design.open;
                        }
                        if (ImGui.menuItem("俯视", Action.OVERHEAD.key(), false, true)) {
                            onOverhead.run();
                        }
                        if (ImGui.menuItem("复位", Action.RESET_CAMERA.key(), false, true)) {
                            onResetCamera.run();
                        }
                        ImGui.separator();
                        if (ImGui.menuItem("隐藏自己", "", editor.hideSelf, true)) {
                            editor.hideSelf = !editor.hideSelf;
                        }
                        ImGui.separator();
                        if (ImGui.menuItem("左侧编辑面板", "", toolsVisible, true)) {
                            toolsVisible = !toolsVisible;
                        }
                        if (ImGui.menuItem("右侧选区面板", "", inspectorVisible, true)) {
                            inspectorVisible = !inspectorVisible;
                        }
                    } finally {
                        ImGui.endMenu();
                    }
                }

                if (ImGui.beginMenu("窗口")) {
                    try {
                        if (ImGui.menuItem("快捷键设置")) shortcuts.open();
                    } finally {
                        ImGui.endMenu();
                    }
                }

                if (editor.library.visible) {
                    if (ImGui.menuItem("返回编辑", "Esc", false, !editor.busy)) {
                        editor.library.visible = false;
                    }
                } else {
                    if (ImGui.menuItem("蓝图库", "", false, editor.library.ready())) {
                        openLibrary(editor);
                    }
                }

                if (ImGui.menuItem("退出")) {
                    onClose.run();
                }

                String serverInfo = compact
                        ? safe(editor.server) + " · " + safe(editor.engine)
                        : "服务端: " + safe(editor.server) + " · 引擎: " + safe(editor.engine);
                float infoW = ImGui.calcTextSizeX(serverInfo);
                float rightX = vpW - infoW - 12f;
                if (rightX > ImGui.getCursorPosX() + 12f) {
                    ImGui.sameLine(rightX);
                    textColored(COL_TEXT_SECONDARY, serverInfo);
                }
            } finally {
                ImGui.endMainMenuBar();
            }
        }
        return height;
    }

    private void drawToolsPanel(
            RemoteEditor editor,
            ImGuiRenderer renderer,
            float x,
            float y,
            float w,
            float h,
            boolean compact,
            Runnable onOverhead,
            Runnable onResetCamera) {
        ImGui.setNextWindowPos(x, y, ImGuiCond.Always);
        ImGui.setNextWindowSize(w, h, ImGuiCond.Always);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, compact ? 8f : 10f, compact ? 6f : 8f);
        try {
            if (ImGui.begin(TOOLS_ID, SIDE_PANEL_FLAGS)) {
                boolean hasSection = false;
                boolean hasTools = toolPanel.drawSelector(editor, compact);
                if (hasTools) {
                    hasSection = true;
                }

                if (editor.busy) {
                    if (hasSection) {
                        ImGui.separator();
                    }
                    textWrappedColored(COL_WARNING, statusText(editor));
                    hasSection = true;
                }

                if (editor.hasDraft()) {
                    if (hasSection) {
                        ImGui.separator();
                    }
                    drawPreviewSection(editor, compact);
                    hasSection = true;
                }

                boolean localHistory = editor.steps > 0
                        || !editor.tools.points.isEmpty()
                        || editor.tools.canStep(true);
                boolean showUndo = localHistory || editor.allowed("undo");
                boolean showRedo = localHistory || editor.allowed("redo");
                if (showUndo || showRedo) {
                    if (hasSection) {
                        ImGui.separator();
                    }
                    drawHistorySection(editor, compact, showUndo, showRedo);
                    hasSection = true;
                }

                boolean activeTool = hasTools && editor.tools.allowed(editor.tools.tool);
                boolean needPrimary = activeTool && toolPanel.needsPrimaryBlock(editor);
                boolean needSecondary = activeTool && toolPanel.needsSecondaryBlock(editor);
                if (needPrimary || needSecondary) {
                    if (hasSection) {
                        ImGui.separator();
                    }
                    drawEditSection(editor, renderer, needPrimary, needSecondary, compact);
                    hasSection = true;
                }

                if (activeTool) {
                    if (hasSection) {
                        ImGui.separator();
                    }
                    toolPanel.drawParams(editor, compact);
                    toolPanel.drawActions(editor, compact);
                    toolPanel.drawGuide(editor);
                    hasSection = true;
                }

                if (hasSection) {
                    ImGui.separator();
                }
                if (actionButton("蓝图库##rm_open_lib", ImGui.getContentRegionAvailX(), editor.library.ready())) {
                    openLibrary(editor);
                }
                ImGui.separator();
                drawViewSection(editor, compact, onOverhead, onResetCamera);
            }
        } finally {
            ImGui.end();
            ImGui.popStyleVar(2);
        }
    }

    private void drawEditSection(
            RemoteEditor editor,
            ImGuiRenderer renderer,
            boolean needPrimary,
            boolean needSecondary,
            boolean compact) {
        textColored(COL_TEXT_SECONDARY, editor.tools.standardBox() ? "区域编辑" : "材质");
        boolean inputsEnabled = !editor.busy && (!editor.hasDraft() || editor.steps > 0 && editor.tools.tool.stroke());
        if (needPrimary && blockPicker.field(
                toolPanel.primaryBlockLabel(editor.tools.tool),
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
                toolPanel.secondaryBlockLabel(editor.tools.tool),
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

        if (!editor.tools.standardBox()) {
            return;
        }

        boolean canSet = editor.allowed("region.set");
        boolean canReplace = editor.allowed("region.replace");
        boolean canRun = !editor.busy && editor.box != null && editor.materialsReady && !editor.hasDraft();
        float availW = ImGui.getContentRegionAvailX();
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

    private void drawHistorySection(RemoteEditor editor, boolean compact, boolean showUndo, boolean showRedo) {
        String title = editor.steps > 0
                ? "笔迹历史"
                : (!editor.tools.points.isEmpty() || editor.tools.canStep(true)) ? "控制点历史" : "历史记录";
        textColored(COL_TEXT_SECONDARY, title);
        float availW = ImGui.getContentRegionAvailX();
        if (showUndo && showRedo) {
            float halfW = Math.max(60f, (availW - 4f) * 0.5f);
            if (actionButton(compact ? "撤销##rm_undo" : "撤销 (" + Action.UNDO.key() + ")##rm_undo", halfW, editor.canHistory(false))) {
                editor.history(false);
            }
            ImGui.sameLine(0f, 4f);
            if (actionButton(compact ? "重做##rm_redo" : "重做 (" + Action.REDO.key() + ")##rm_redo", halfW, editor.canHistory(true))) {
                editor.history(true);
            }
        } else if (showUndo) {
            if (actionButton(compact ? "撤销##rm_undo" : "撤销 (" + Action.UNDO.key() + ")##rm_undo", availW, editor.canHistory(false))) {
                editor.history(false);
            }
        } else if (showRedo) {
            if (actionButton(compact ? "重做##rm_redo" : "重做 (" + Action.REDO.key() + ")##rm_redo", availW, editor.canHistory(true))) {
                editor.history(true);
            }
        }
        if (editor.timeline.available()) {
            if (actionButton("历史列表##rm_hist_list", availW, editor.timeline.ready())) {
                editor.timeline.refresh();
            }
            if (editor.timeline.error != null && !editor.timeline.error.isBlank()) {
                textWrappedColored(COL_DANGER, editor.timeline.error.trim());
            }
        }
    }

    private void drawViewSection(
            RemoteEditor editor, boolean compact, Runnable onOverhead, Runnable onResetCamera) {
        textColored(COL_TEXT_SECONDARY, "视图");
        float availW = ImGui.getContentRegionAvailX();
        float halfW = Math.max(60f, (availW - 4f) * 0.5f);
        if (ImGui.button(compact ? "俯视##rm_over" : "俯视 (" + Action.OVERHEAD.key() + ")##rm_over", halfW, 32f)) {
            onOverhead.run();
        }
        ImGui.sameLine(0f, 4f);
        if (ImGui.button(compact ? "复位##rm_reset" : "复位 (" + Action.RESET_CAMERA.key() + ")##rm_reset", halfW, 32f)) {
            onResetCamera.run();
        }
        if (toggleButton("隐藏自己##rm_hide", availW, editor.hideSelf)) {
            editor.hideSelf = !editor.hideSelf;
        }
    }

    private void drawInspectorPanel(
            RemoteEditor editor, float x, float y, float w, float h, boolean compact) {
        ImGui.setNextWindowPos(x, y, ImGuiCond.Always);
        ImGui.setNextWindowSize(w, h, ImGuiCond.Always);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, compact ? 8f : 10f, compact ? 6f : 8f);
        try {
            if (ImGui.begin(INSPECTOR_ID, SIDE_PANEL_FLAGS)) {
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
        } finally {
            ImGui.end();
            ImGui.popStyleVar(2);
        }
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
        if (actionButton("统计方块分布##rm_distr", availW, canAnalyze)) {
            editor.analyze();
        }
        if (editor.distribution != null && !editor.distribution.isBlank()) {
            float listH = Math.min(140f, Math.max(60f, ImGui.getContentRegionAvailY() - 96f));
            if (ImGui.beginChild("##rm_distr_list", 0f, listH, true)) {
                try {
                    textWrappedColored(COL_TEXT_PRIMARY, editor.distribution.trim());
                } finally {
                    ImGui.endChild();
                }
            } else {
                ImGui.endChild();
            }
        }
    }

    private void drawStatusBar(RemoteEditor editor, float x, float y, float w, boolean compact) {
        ImGui.setNextWindowPos(x, y, ImGuiCond.Always);
        ImGui.setNextWindowSize(w, STATUS_H, ImGuiCond.Always);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, COL_MENU_BAR);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 10f, 3f);
        try {
            if (ImGui.begin(STATUS_ID, CHROME_FLAGS)) {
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

                String hint = editor.library.visible
                        ? "Esc 返回编辑 · 点击条目加载预览"
                        : reversePreview
                                ? "核对跳过与预览后按 Enter 确认"
                                : compact
                                        ? "左键拖选 · Alt取样 · " + Action.OVERHEAD.key() + " 俯视 · Esc取消"
                                        : "左键拖选 · Alt取样 · 中键平移 · 右键环视 · " + Action.UNDO.key() + "/" + Action.REDO.key() + " 撤销重做 · Esc取消/退出";
                float hintW = ImGui.calcTextSizeX(hint);
                float rightX = w - hintW - 12f;
                if (rightX > ImGui.getCursorPosX() + 16f) {
                    ImGui.sameLine(rightX);
                    textColored(COL_TEXT_MUTED, hint);
                }
            }
        } finally {
            ImGui.end();
            ImGui.popStyleVar(2);
            ImGui.popStyleColor();
        }
    }

    static boolean accentButton(String label, float width, boolean enabled) {
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleColor(ImGuiCol.Button, COL_ACCENT);
        try {
            return ImGui.button(label, width, 32f) && enabled;
        } finally {
            ImGui.popStyleColor();
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
    }

    static boolean actionButton(String label, float width, boolean enabled) {
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        try {
            return ImGui.button(label, width, 32f) && enabled;
        } finally {
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
    }

    private static boolean toggleButton(String label, float width, boolean selected) {
        ImGui.pushStyleColor(ImGuiCol.Button, selected ? COL_ACCENT_SOFT : COL_RAISED_BG);
        try {
            return ImGui.button(label, width, 32f);
        } finally {
            ImGui.popStyleColor();
        }
    }

    private static void vec3Row(String idPrefix, ImInt x, ImInt y, ImInt z, boolean enabled, boolean[] activeOut) {
        boolean active = false;
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            float availW = ImGui.getContentRegionAvailX();
            float itemW = Math.max(44f, (availW - 8f) / 3f);

            ImGui.setNextItemWidth(itemW);
            ImGui.inputInt("##" + idPrefix + "_x", x, 0, 0);
            active |= ImGui.isItemActive();

            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(itemW);
            ImGui.inputInt("##" + idPrefix + "_y", y, 0, 0);
            active |= ImGui.isItemActive();

            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(itemW);
            ImGui.inputInt("##" + idPrefix + "_z", z, 0, 0);
            active |= ImGui.isItemActive();
        } finally {
            ImGui.popStyleVar();
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
        activeOut[0] |= active;
    }

    static void keyValueRow(String label, String value, int valueColor) {
        float startX = ImGui.getCursorPosX();
        float availW = ImGui.getContentRegionAvailX();
        float labelW = ImGui.calcTextSizeX(label);
        float valueW = ImGui.calcTextSizeX(value);

        textColored(COL_TEXT_SECONDARY, label);
        if (labelW + 8f + valueW <= availW) {
            ImGui.sameLine(startX + availW - valueW);
            textColored(valueColor, value);
        } else {
            textWrappedColored(valueColor, value);
        }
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

    private static void pushTheme(boolean compact) {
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
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 4f, compact ? 4f : 6f);
        ImGui.pushStyleVar(ImGuiStyleVar.PopupRounding, 6f);
    }

    private static void popTheme() {
        ImGui.popStyleVar(6);
        ImGui.popStyleColor(17);
    }

    private static void openLibrary(RemoteEditor editor) {
        String source = editor.library.canBrowse(editor.library.scope) ? editor.library.scope : "local";
        editor.library.open(source);
    }

    static int rgba(int r, int g, int b, int a) {
        return ((a & 0xFF) << 24) | ((b & 0xFF) << 16) | ((g & 0xFF) << 8) | (r & 0xFF);
    }
}
