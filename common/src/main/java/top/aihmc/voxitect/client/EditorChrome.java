// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.client.EditorKeybindings.Action;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiWindowFlags;

/** Shared rendering. Sessions bind only the commands available in this frame. */
final class EditorChrome {
    record Command(boolean enabled, Runnable action) {}

    record Session(String label, boolean busy, Command undo, Command redo, Runnable refresh,
                   boolean guides, Runnable toggleGuides, Command stats,
                   boolean inspector, Runnable toggleInspector, boolean help, Runnable showHelp,
                   Runnable overhead, Runnable reset, Runnable close) {}

    private final EditorWidgets widgets = new EditorWidgets();
    private static final String TOOLBAR_ID = "##voxitect_toolbar";
    private static final String RAIL_ID = "##voxitect_tool_rail";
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

    static final float TOOLBAR_H = 40f;
    static final float RAIL_W = 48f;

    static float inspectorWidth(float vpW, boolean compact, boolean narrow) {
        float preferred = compact ? 236f : (narrow || vpW <= 1366f ? 260f : 288f);
        return Math.min(preferred, Math.max(200f, vpW - RAIL_W - 120f));
    }

    private void command(ImGuiRenderer renderer, String icon, String description, Command command) {
        if (command == null) return;
        ImGui.sameLine(0f, 4f);
        if (widgets.iconButton("##tb_" + icon, renderer.icon(icon), false, command.enabled(), description)) {
            command.action().run();
        }
    }

    void drawToolbar(Session editor, ImGuiRenderer renderer, float x, float y, float w, boolean compact) {
        ImGui.setNextWindowPos(x, y, ImGuiCond.Always);
        ImGui.setNextWindowSize(w, TOOLBAR_H, ImGuiCond.Always);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, EditorWidgets.COL_CHROME);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 8f, 4f);
        try {
            if (ImGui.begin(TOOLBAR_ID, CHROME_FLAGS)) {
                boolean busy = editor.busy();
                ImGui.alignTextToFramePadding();
                EditorWidgets.textColored(EditorWidgets.COL_ACCENT_TEXT, "Voxitect");
                if (!compact) {
                    ImGui.sameLine(0f, 8f);
                    EditorWidgets.textColored(EditorWidgets.COL_TEXT_SECONDARY, "当前工具: " + editor.label);
                }

                command(renderer, "undo", "撤销 (" + Action.UNDO.key() + ")", editor.undo);
                command(renderer, "redo", "重做 (" + Action.REDO.key() + ")", editor.redo);
                ImGui.sameLine(0f, 4f);
                if (widgets.iconButton("##tb_refresh", renderer.icon("refresh"), false, !busy,
                        busy ? "正在读取世界..." : "刷新世界与选区信息")) {
                    editor.refresh.run();
                }
                if (editor.toggleGuides != null) {
                    ImGui.sameLine(0f, 4f);
                    if (widgets.iconButton("##tb_guides", renderer.icon("grid"), editor.guides, true,
                            editor.guides ? "隐藏方块辅助线" : "显示方块辅助线")) {
                        editor.toggleGuides.run();
                    }
                }
                command(renderer, "stats", "分析当前选区方块分布", editor.stats);
                ImGui.sameLine(0f, 4f);
                if (widgets.iconButton("##tb_inspector", renderer.icon("expand"), editor.inspector, true,
                        editor.inspector ? "收起属性检查器" : "展开属性检查器")) {
                    editor.toggleInspector.run();
                }
                ImGui.sameLine(0f, 4f);
                if (widgets.iconButton("##tb_help", renderer.icon("info"), editor.help, true, "快捷键一览")) {
                    editor.showHelp.run();
                }

                if (ImGui.getItemRectMaxX() - x + 76f <= w - 48f) {
                    ImGui.sameLine(0f, 4f);
                    if (widgets.iconButton("##tb_overhead", renderer.icon("frame"), false, true, "俯视 " + Action.OVERHEAD.key())) {
                        editor.overhead.run();
                    }
                    ImGui.sameLine(0f, 4f);
                    if (widgets.iconButton("##tb_reset_cam", renderer.icon("home"), false, true, "复位 " + Action.RESET_CAMERA.key())) {
                        editor.reset.run();
                    }
                }

                float exitX = Math.max(ImGui.getCursorPosX() + 8f, w - 40f);
                ImGui.sameLine(exitX);
                if (widgets.iconButton("##tb_exit", renderer.icon("cancel"), false, !busy, "返回游戏视口 (Esc)")) {
                    editor.close.run();
                }
            }
        } finally {
            ImGui.end();
            ImGui.popStyleVar(2);
            ImGui.popStyleColor();
        }
    }

    void drawToolRail(float x, float y, float h, Runnable drawButtons) {
        ImGui.setNextWindowPos(x, y, ImGuiCond.Always);
        ImGui.setNextWindowSize(RAIL_W, h, ImGuiCond.Always);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, EditorWidgets.COL_CHROME);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 8f, 8f);
        try {
            if (ImGui.begin(RAIL_ID, RAIL_FLAGS)) {
                drawButtons.run();
            }
        } finally {
            ImGui.end();
            ImGui.popStyleVar(2);
            ImGui.popStyleColor();
        }
    }

}
