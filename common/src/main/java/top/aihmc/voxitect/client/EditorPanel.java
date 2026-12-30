// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.ImGuiViewport;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiWindowFlags;
import top.aihmc.voxitect.client.EditorKeybindings.Action;

/** The single window tree for both integrated and network sessions. */
final class EditorPanel {
    record Prompt(String label, String confirm, String cancel, int color) {}

    private final EditorSession editor;
    private final EditorWidgets widgets = new EditorWidgets();
    final KeybindingPanel shortcuts = new KeybindingPanel();
    private final EditorChrome chrome = new EditorChrome();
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

    private static final float STATUS_H = 26f;

    private boolean inspectorVisible = true;
    private boolean compactInspector = false;
    private boolean helpOpen = false;
    private boolean layoutResetPending = true;
    private float lastVpW = -1f;
    private float lastVpH = -1f;

    EditorPanel(EditorSession editor) {
        this.editor = editor;
    }

    void draw(ImGuiRenderer renderer) {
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

        EditorWidgets.pushBaseTheme(compact);
        try {
            float menuH = drawMainMenuBar(vpW, compact);
            float topY = vpY + menuH;
            drawToolbar(renderer, vpX, topY, vpW, compact);

            float bodyY = topY + EditorChrome.TOOLBAR_H;
            float bodyH = Math.max(80f, vpH - menuH - EditorChrome.TOOLBAR_H - STATUS_H);
            drawToolRail(renderer, vpX, bodyY, bodyH);

            float rightW = EditorChrome.inspectorWidth(vpW, compact, compactInspector);
            boolean showInspector = inspectorVisible && !editor.camera.design.open && !editor.modalLibrary();
            if (showInspector) {
                drawInspector(renderer, vpX + vpW - rightW, bodyY, rightW, bodyH, compact);
            }

            float centerLeft = vpX + EditorChrome.RAIL_W;
            float centerRight = vpX + vpW - (showInspector ? rightW : 0f);
            if (editor.extensions.selected == null) {
                editor.center(renderer, centerLeft, bodyY, centerRight - centerLeft, bodyH, compact);
            }
            if (editor.hasDraft()) {
                drawConfirmBar(renderer, centerLeft, centerRight, vpY + vpH - STATUS_H - 8f, compact);
            }

            drawStatusBar(vpX, vpY + vpH - STATUS_H, vpW, compact);

            if (helpOpen) {
                drawHelpWindow(vpX + vpW * 0.5f, vpY + vpH * 0.5f);
            }
            shortcuts.draw();
            layoutResetPending = false;
        } finally {
            EditorWidgets.popBaseTheme();
        }
    }

    private float drawMainMenuBar(float width, boolean compact) {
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
                            editor.requestExit();
                        }
                    } finally {
                        ImGui.endMenu();
                    }
                }
                if (editor.extensions.selected == null && ImGui.beginMenu("编辑")) {
                    try {
                        if (!editor.modalLibrary()) {
                            historyItem(false);
                            historyItem(true);
                            ImGui.separator();
                            String title = editor.hasDraft() ? editor.prompt(compact).confirm() : "确认当前操作";
                            if (ImGui.menuItem(title, "Enter", false, editor.canConfirm())) editor.confirm();
                        }
                        if (ImGui.menuItem(editor.modalLibrary() ? "返回编辑" : "取消当前操作",
                                "Esc", false, !busy && editor.canCancel())) editor.cancel();
                    } finally {
                        ImGui.endMenu();
                    }
                }
                if (editor.extensions.selected == null && !editor.modalLibrary() && ImGui.beginMenu("选择")) {
                    try {
                        if (ImGui.menuItem("取消选择", Action.DESELECT.key(), false, editor.canDeselect())) {
                            editor.deselect();
                        }
                        ImGui.separator();
                        toolItem(EditorTool.SELECT);
                        toolItem(EditorTool.SHIFT);
                        toolItem(EditorTool.SHAPE);
                        var analyze = editor.analysis();
                        if (analyze != null && ImGui.menuItem("分析选区方块", "", false, analyze.enabled())) {
                            analyze.action().run();
                        }
                        editor.selectionExtras();
                    } finally {
                        ImGui.endMenu();
                    }
                }
                if (ImGui.beginMenu("视图")) {
                    try {
                        if (ImGui.menuItem("建筑设计", Action.DESIGN.key(), editor.camera.design.open,
                                editor.extensions.selected == null)) {
                            editor.camera.design.open = !editor.camera.design.open;
                        }
                        if (ImGui.menuItem("俯视", Action.OVERHEAD.key(), false, true)) {
                            editor.overhead();
                        }
                        if (ImGui.menuItem("复位", Action.RESET_CAMERA.key(), false, true)) {
                            editor.resetCamera();
                        }
                        ImGui.separator();
                        if (ImGui.menuItem("显示方块辅助线", "", editor.guides(), true)) {
                            editor.toggleGuides();
                        }
                        if (ImGui.menuItem("隐藏自己", "", editor.hideSelf(), true)) {
                            editor.toggleSelf();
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
                        for (EditorTool tool : EditorTool.values()) toolItem(tool);
                        extensionItems(null);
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
                editor.menuExtras(width, compact);
            } finally {
                ImGui.endMainMenuBar();
            }
        }
        return height;
    }


    private void historyItem(boolean redo) {
        var command = editor.history(redo);
        if (command == null) return;
        String label = (editor.previewHistory() ? "预览" : "") + (redo ? "重做" : "撤销");
        if (ImGui.menuItem(label, (redo ? Action.REDO : Action.UNDO).key(), false, command.enabled())) {
            command.action().run();
        }
    }

    private void toolItem(EditorTool tool) {
        if (editor.visible(tool) && ImGui.menuItem(tool.label, "",
                editor.extensions.selected == null && editor.tool() == tool, editor.canSelect(tool))) {
            activate(tool);
        }
    }

    private void activate(EditorTool tool) {
        if (!editor.canSelect(tool)) return;
        editor.extensions.cancel();
        editor.select(tool);
        inspectorVisible = true;
    }

    private void drawToolbar(ImGuiRenderer renderer, float x, float y, float w, boolean compact) {
        var active = editor.extensions.selected;
        boolean library = editor.modalLibrary() || active != null;
        String label = active == null ? editor.tool().label : active.spec().label();
        var session = new EditorChrome.Session(label, editor.busy(),
                library ? null : editor.history(false), library ? null : editor.history(true),
                editor::refresh, editor.guides(), editor::toggleGuides, library ? null : editor.analysis(),
                inspectorVisible, () -> inspectorVisible = !inspectorVisible,
                helpOpen, () -> helpOpen = !helpOpen, editor::overhead, editor::resetCamera, editor::requestExit);
        chrome.drawToolbar(session, renderer, x, y, w, compact);
    }

    private void drawToolRail(ImGuiRenderer renderer, float x, float y, float h) {
        chrome.drawToolRail(x, y, h, () -> {
            extensionItems(renderer);
            for (EditorTool tool : EditorTool.values()) {
                if (!editor.visible(tool)) continue;
                if (widgets.iconButton("##tool_" + tool.name(), renderer.icon(tool.icon),
                        editor.extensions.selected == null && editor.tool() == tool, editor.canSelect(tool), editor.tooltip(tool))) {
                    activate(tool);
                }
            }
        });
    }

    private void extensionItems(ImGuiRenderer renderer) {
        var palette = editor.extensions;
        if (palette.entries.isEmpty()) return;
        if (renderer == null) ImGui.separator();
        for (var entry : palette.entries) {
            var spec = entry.spec();
            String label = spec.category() + " · " + spec.label();
            String reason = entry.disabledReason(palette.context);
            if (!editor.selectionReady() || editor.busy() || editor.hasDraft() || editor.modalLibrary()
                    || editor.camera.design.drawing()) {
                reason = "请先完成或取消当前操作";
            }
            boolean enabled = reason.isEmpty();
            boolean active = entry == palette.selected;
            boolean clicked = renderer == null
                    ? ImGui.menuItem(label + "##" + spec.id(), reason, active, enabled)
                    : widgets.iconButton("##ext_" + spec.id(), renderer.icon("note"), active, enabled,
                            enabled ? label : label + " · " + reason);
            if (clicked && enabled && !active) {
                editor.camera.design.open = false;
                var snapshot = editor.snapshot();
                editor.viewport.cancelGesture();
                palette.select(spec.id());
                palette.capture(snapshot, editor.camera);
                inspectorVisible = true;
            }
        }
        if (renderer != null) ImGui.separator();
    }

    private void drawInspector(
            ImGuiRenderer renderer, float x, float y, float w, float h, boolean compact) {
        int posCond = layoutResetPending ? ImGuiCond.Always : ImGuiCond.FirstUseEver;
        ImGui.setNextWindowPos(x, y, posCond);
        ImGui.setNextWindowSize(w, h, ImGuiCond.Always);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, compact ? 8f : 12f, compact ? 8f : 10f);
        try {
            if (ImGui.begin(INSPECTOR_ID, INSPECTOR_FLAGS)) {
                drawInspectorHeader();
                ImGui.separator();
                if (editor.extensions.selected != null) editor.extensions.inspector(editor);
                else editor.inspector(renderer, compact);
                ImGui.separator();
                drawOptionsSection();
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
        EditorWidgets.textColored(EditorWidgets.COL_TEXT_PRIMARY, "属性检查器");
        float btnW = 48f;
        ImGui.sameLine(startX + Math.max(0f, availW - btnW));
        if (ImGui.button("收起##hide_insp", btnW, 0f)) {
            inspectorVisible = false;
        }
    }

    private void drawOptionsSection() {
        EditorWidgets.sectionHeader("视图与操作");
        if (ImGui.checkbox("显示方块辅助线##opt_guides", editor.guides())) {
            editor.toggleGuides();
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
            ImGuiRenderer renderer, float left, float right, float bottomY, boolean compact) {
        float centerX = (left + right) * 0.5f;
        ImGui.setNextWindowPos(centerX, bottomY, ImGuiCond.Always, 0.5f, 1.0f);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, EditorWidgets.COL_CHROME);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 10f, 6f);
        try {
            if (ImGui.begin(CONFIRM_ID, CONFIRM_FLAGS)) {
                ImGui.alignTextToFramePadding();
                Prompt prompt = editor.prompt(compact);
                EditorWidgets.textColored(prompt.color(), prompt.label());
                ImGui.sameLine(0f, 10f);
                if (widgets.iconButton("##cfm_ok", renderer.icon("confirm"), true, editor.canConfirm(), prompt.confirm())) {
                    editor.confirm();
                }
                ImGui.sameLine(0f, 4f);
                if (widgets.iconButton("##cfm_cancel", renderer.icon("cancel"), false,
                        !editor.busy() && editor.hasDraft(), prompt.cancel())) {
                    editor.cancel();
                }
            }
        } finally {
            ImGui.end();
            ImGui.popStyleVar();
            ImGui.popStyleColor();
        }
    }

    private void drawStatusBar(float x, float y, float w, boolean compact) {
        ImGui.setNextWindowPos(x, y, ImGuiCond.Always);
        ImGui.setNextWindowSize(w, STATUS_H, ImGuiCond.Always);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, EditorWidgets.COL_MENU_BAR);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 10f, 3f);
        try {
            if (ImGui.begin(STATUS_ID, CHROME_FLAGS)) {
                editor.status();
                String hint = editor.modalLibrary() ? "Esc 返回编辑 · 点击条目加载预览" : compact
                        ? "滚轮缩放 · 中键平移 · 右键旋转 · " + Action.OVERHEAD.key() + " 俯视 · " + Action.RESET_CAMERA.key() + " 复位"
                        : "滚轮指向缩放 · 中键/查看左键平移 · 右键独立旋转 · " + Action.OVERHEAD.key() + " 俯视 · " + Action.RESET_CAMERA.key() + " 复位 · Esc 返回";
                float hintW = ImGui.calcTextSizeX(hint);
                float rightX = w - hintW - 12f;
                if (rightX > ImGui.getCursorPosX() + 16f) {
                    ImGui.sameLine(rightX);
                    EditorWidgets.textColored(EditorWidgets.COL_TEXT_MUTED, hint);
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
                EditorWidgets.keyValueRow("左键点击/拖动", "取点/框选，查看工具为平移", EditorWidgets.COL_TEXT_PRIMARY);
                EditorWidgets.keyValueRow("右键拖动", "独立旋转编辑器视角", EditorWidgets.COL_TEXT_PRIMARY);
                EditorWidgets.keyValueRow("中键拖动", "平移编辑器视角", EditorWidgets.COL_TEXT_PRIMARY);
                EditorWidgets.keyValueRow("滚轮", "指向位置缩放视角", EditorWidgets.COL_TEXT_PRIMARY);
                for (var action : Action.values()) {
                    if (action == Action.PIN && !editor.visible(EditorTool.NOTE)) continue;
                    if (action == Action.UNDO && editor.history(false) == null) continue;
                    if (action == Action.REDO && editor.history(true) == null) continue;
                    EditorWidgets.keyValueRow(action.key(), action.title, EditorWidgets.COL_TEXT_PRIMARY);
                }
                EditorWidgets.keyValueRow("Enter", "确认参考点 / 选框 / 写入预览", EditorWidgets.COL_TEXT_PRIMARY);
                EditorWidgets.keyValueRow("Esc", "取消草稿或预览，或返回游戏", EditorWidgets.COL_TEXT_PRIMARY);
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
