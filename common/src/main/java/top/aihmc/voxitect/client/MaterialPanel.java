// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.type.ImString;
import top.aihmc.voxitect.world.Materials;

/** Inspector panel for F3 fill / replace / clear material operations. */
final class MaterialPanel {
    private final BlockPicker picker = new BlockPicker();
    private final ImString sourceInput = new ImString(256);
    private final ImString targetInput = new ImString("minecraft:stone", 256);
    private final ImString maskInput = new ImString(256);

    private Materials.Mode mode = Materials.Mode.FILL;
    private boolean preserve = false;

    MaterialPanel() {}

    void draw(EditorState editor, ImGuiRenderer renderer, boolean compact) {
        if (editor.restoredMaterial != null) {
            Materials.Request restored = editor.restoredMaterial;
            editor.restoredMaterial = null;
            mode = restored.mode();
            sourceInput.set(restored.source() == null ? "" : restored.source());
            targetInput.set(restored.target() == null ? "" : restored.target());
            maskInput.set(restored.mask() == null ? "" : restored.mask());
            preserve = restored.preserve();
        }
        if (editor.pickedSource != null) {
            sourceInput.set(editor.pickedSource);
            editor.pickedSource = null;
            mode = Materials.Mode.REPLACE;
            editor.invalidateEdit();
        }

        boolean busy = editor.busy();
        boolean hasSelection = editor.selection != null && editor.selection.bounds() != null;
        float availW = ImGui.getContentRegionAvailX();

        PanelWidgets.sectionHeader("填充与换材");
        float modeW = Math.max(48f, (availW - 8f) / 3f);
        if (PanelWidgets.toggleButton("填充##mat_fill", modeW, mode == Materials.Mode.FILL, !busy)) {
            if (mode != Materials.Mode.FILL) {
                mode = Materials.Mode.FILL;
                editor.invalidateEdit();
            }
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("替换##mat_replace", modeW, mode == Materials.Mode.REPLACE, !busy)) {
            if (mode != Materials.Mode.REPLACE) {
                mode = Materials.Mode.REPLACE;
                editor.invalidateEdit();
            }
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("清空##mat_clear", modeW, mode == Materials.Mode.CLEAR, !busy)) {
            if (mode != Materials.Mode.CLEAR) {
                mode = Materials.Mode.CLEAR;
                editor.invalidateEdit();
            }
        }

        boolean changed = false;
        if (mode == Materials.Mode.REPLACE) {
            changed |= picker.field(
                    "来源方块 / 遮罩", "mat_source", "如 minecraft:oak_planks 或 #planks", sourceInput, renderer, !busy, compact);
        }

        if (mode == Materials.Mode.CLEAR) {
            PanelWidgets.keyValueRow("目标材质", "minecraft:air", PanelWidgets.COL_TEXT_MUTED);
        } else {
            changed |= picker.field(
                    "目标 Pattern", "mat_target", "如 stone 或 50%stone,50%cobblestone", targetInput, renderer, !busy, compact);
        }

        changed |= PanelWidgets.textInput(
                "局部 Mask (可选)", "##mat_mask", "留空表示不额外过滤", maskInput, !busy);

        if (mode == Materials.Mode.REPLACE) {
            if (busy) {
                ImGui.beginDisabled(true);
            }
            try {
                if (ImGui.checkbox("保留方块属性 (方向/半砖等)##mat_preserve", preserve)) {
                    preserve = !preserve;
                    changed = true;
                }
            } finally {
                if (busy) {
                    ImGui.endDisabled();
                }
            }
        }

        if (changed) {
            editor.invalidateEdit();
        }

        if (PanelWidgets.accentButton("预览修改##mat_preview", availW, !busy && hasSelection)) {
            editor.previewMaterial(mode, sourceInput.get(), targetInput.get(), maskInput.get(), preserve);
        }

        if (!hasSelection) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "请先建立完整选区后再预览修改");
        }

        if (editor.preview != null) {
            ImGui.separator();
            PanelWidgets.editPreviewSection(editor, compact);
        }
    }
}
