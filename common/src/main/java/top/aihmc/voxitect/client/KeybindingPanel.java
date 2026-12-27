// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.InputConstants;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import java.io.IOException;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import top.aihmc.voxitect.client.EditorKeybindings.Action;

final class KeybindingPanel {
    private static final String TITLE = "快捷键设置###voxitectBindings";
    private final WorkspaceFiles files = WorkspaceFiles.preferences(
            Minecraft.getInstance().gameDirectory.toPath().resolve("config/voxitect"));
    private final ImString query = new ImString(96);
    private EditorKeybindings draft;
    private Action recording;
    private boolean opening;
    private boolean closing;
    private String error;
    private String loadError;

    KeybindingPanel() {
        try {
            EditorKeybindings.load(files);
        } catch (IOException e) {
            loadError = "读取失败 · " + e.getMessage() + "。已保留原绑定，保存将覆盖配置。";
        }
    }

    void open() {
        draft = EditorKeybindings.edit();
        query.set("");
        opening = true;
        closing = false;
        recording = null;
        error = loadError;
    }

    boolean visible() {
        return draft != null;
    }

    void lostFocus() {
        recording = null;
    }

    boolean capture(int key, int modifiers) {
        if (key == InputConstants.KEY_ESCAPE) {
            if (recording == null) closing = true;
            recording = null;
            error = null;
            return true;
        }
        if (recording == null) return false;
        switch (key) {
            case InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT, InputConstants.KEY_LALT,
                    InputConstants.KEY_RALT, InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL,
                    InputConstants.KEY_LWIN, InputConstants.KEY_RWIN -> {
                return true;
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER ->
                    error = "Enter 保留用于确认操作";
            default -> {
                error = draft.assign(recording, EditorKeybindings.chord(key, modifiers));
                if (error == null) recording = null;
            }
        }
        return true;
    }

    void draw() {
        if (!visible()) return;
        if (opening) {
            ImGui.openPopup(TITLE);
            opening = false;
        }
        var vp = ImGui.getMainViewport();
        float w = Math.min(556, vp.getSizeX() - 12);
        float h = Math.min(452, vp.getSizeY() - 12);
        ImGui.setNextWindowPos(vp.getPosX() + vp.getSizeX() / 2, vp.getPosY() + vp.getSizeY() / 2,
                ImGuiCond.Appearing, 0.5f, 0.5f);
        ImGui.setNextWindowSize(w, h, ImGuiCond.Always);
        if (!ImGui.beginPopupModal(TITLE, ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoResize)) {
            draft = null;
            return;
        }
        try {
            if (!closing) contents();
            if (closing) {
                ImGui.closeCurrentPopup();
                draft = null;
            }
        } finally {
            ImGui.endPopup();
        }
    }

    private void contents() {
        ImGui.setNextItemWidth(-1);
        ImGui.inputTextWithHint("##shortcutSearch", "搜索操作或快捷键", query);
        if (ImGui.isItemActive()) recording = null;
        String filter = query.get().trim().toLowerCase(Locale.ROOT);
        ImGui.spacing();
        ImGui.textDisabled("操作");
        ImGui.sameLine(150);
        ImGui.textDisabled("当前按键");
        ImGui.separator();
        float height = Math.max(50, ImGui.getContentRegionAvailY() - 102);
        if (ImGui.beginChild("##bindings", 0, height, false)) {
            boolean found = false;
            for (var action : Action.values()) {
                if (!action.title.contains(filter) && !draft.label(action).toLowerCase(Locale.ROOT).contains(filter)) {
                    continue;
                }
                found = true;
                row(action);
            }
            if (!found) ImGui.textDisabled("没有匹配的操作");
        }
        ImGui.endChild();
        ImGui.separator();
        if (error != null) {
            ImGui.textColored(0xff80baff, error);
        } else if (recording != null) {
            ImGui.textColored(0xffffc587, "正在录入「" + recording.title + "」 · 按 Esc 取消录入");
        } else {
            ImGui.textDisabled("点击按键录入组合键，保存后对单机与联机生效。");
        }
        ImGui.textDisabled("Enter 和 Esc 保留给确认与取消。编辑器入口按键可在游戏设置中修改。");
        ImGui.spacing();
        if (ImGui.button("全部恢复默认", 116, 28)) {
            draft = new EditorKeybindings();
            recording = null;
            error = null;
        }
        ImGui.sameLine(Math.max(132, ImGui.getWindowWidth() - 188));
        if (ImGui.button("取消", 80, 28)) closing = true;
        ImGui.sameLine();
        ImGui.beginDisabled(recording != null);
        ImGui.pushStyleColor(ImGuiCol.Button, 0xffce6525);
        if (ImGui.button("保存", 80, 28)) {
            try {
                draft.save(files);
                loadError = null;
                closing = true;
            } catch (IOException e) {
                error = "保存失败 · " + e.getMessage();
            }
        }
        ImGui.popStyleColor();
        ImGui.endDisabled();
    }

    private void row(Action action) {
        ImGui.pushID(action.ordinal());
        ImGui.alignTextToFramePadding();
        ImGui.text(action.title);
        ImGui.sameLine(142);
        float width = Math.max(90, ImGui.getContentRegionAvailX() - 126);
        boolean selected = recording == action;
        if (selected) ImGui.pushStyleColor(ImGuiCol.Button, 0xffa9501d);
        if (ImGui.button((selected ? "请按组合键…" : draft.label(action)) + "###bind", width, 28)) {
            recording = selected ? null : action;
            error = null;
        }
        if (selected) ImGui.popStyleColor();
        ImGui.sameLine();
        if (ImGui.button("清除", 52, 28)) {
            recording = null;
            error = draft.assign(action, "");
        }
        ImGui.sameLine();
        if (ImGui.button("默认", 52, 28)) {
            recording = null;
            error = draft.assign(action, action.initial);
        }
        ImGui.popID();
    }
}
