// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiColorEditFlags;
import imgui.type.ImString;
import net.minecraft.util.Mth;
import java.util.List;
import java.util.Locale;

/** Inspector panel for Ruler Measurement and local Scene Notes (annotations). */
final class ScenePanel {
    private static final SceneNotes.Kind[] NOTE_KINDS = {
        SceneNotes.Kind.PIN, SceneNotes.Kind.DRAW, SceneNotes.Kind.OUTLINE,
        SceneNotes.Kind.IMAGE, SceneNotes.Kind.MOVE, SceneNotes.Kind.ERASE
    };
    private static final int[] COLOR_PRESETS = {
        0xFFFFD78A, 0xFF67E8F9, 0xFF86EFAC, 0xFFFCA5A5, 0xFFC4B5FD, 0xFFF8FAFC
    };

    private final ImString textInput = new ImString(161);
    private final ImString tagInput = new ImString(41);
    private final ImString filterInput = new ImString(64);
    private final float[] colorBuf = new float[3];

    ScenePanel() {}

    void draw(EditorState editor, ImGuiRenderer renderer, boolean compact) {
        SceneNotes scene = editor.scene;
        boolean locked = editor.busy() || editor.gizmo.dragging();
        float availW = ImGui.getContentRegionAvailX();

        if (editor.tool == EditorState.Tool.RULER) {
            drawRuler(scene, locked, availW);
        } else {
            drawNotes(scene, renderer, locked, availW, compact);
        }
    }

    private void drawRuler(SceneNotes scene, boolean locked, float availW) {
        PanelWidgets.sectionHeader("标尺测量");
        float thirdW = Math.max(52f, (availW - 8f) / 3f);
        boolean hasPoints = !scene.points.isEmpty();
        SceneNotes.Note selected = scene.selected();
        List<BlockVector3> source = hasPoints
                ? scene.points
                : (selected != null && selected.kind() == SceneNotes.Kind.RULER ? selected.points() : List.of());

        if (PanelWidgets.toggleButton("撤点##ruler_pop", thirdW, false, !locked && hasPoints)) {
            scene.points.remove(scene.points.size() - 1);
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("清空##ruler_clr", thirdW, false, !locked && hasPoints)) {
            scene.clear();
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.accentButton("设为选区##ruler_box", thirdW, !locked && !source.isEmpty())) {
            scene.useBounds();
        }

        if (source.isEmpty()) {
            PanelWidgets.textWrappedColored(
                    PanelWidgets.COL_TEXT_MUTED,
                    "左键点击方块依次添加测量点，分段刻度实时绘制在世界中；Enter 保存为本地标尺。");
            return;
        }

        Measurement m = Measurement.of(source);
        PanelWidgets.keyValueRow("点数", source.size() + " 点", PanelWidgets.COL_ACCENT_TEXT);
        PanelWidgets.keyValueRow("起点", PanelWidgets.formatPoint(source.get(0)), PanelWidgets.COL_TEXT_PRIMARY);
        PanelWidgets.keyValueRow("终点", PanelWidgets.formatPoint(source.get(source.size() - 1)), PanelWidgets.COL_TEXT_PRIMARY);
        PanelWidgets.keyValueRow("坐标差", PanelWidgets.formatPoint(m.delta()), PanelWidgets.COL_TEXT_PRIMARY);
        PanelWidgets.keyValueRow("欧氏直线", String.format(Locale.ROOT, "%.2f 格", m.direct()), PanelWidgets.COL_SELECTION);
        PanelWidgets.keyValueRow("折线总长", String.format(Locale.ROOT, "%.2f 格", m.length()), PanelWidgets.COL_WARNING);
        PanelWidgets.keyValueRow("曼哈顿", String.format(Locale.ROOT, "%,d 格", m.manhattan()), PanelWidgets.COL_TEXT_PRIMARY);
        PanelWidgets.keyValueRow("选框范围", PanelWidgets.formatSize(m.bounds().size()), PanelWidgets.COL_TEXT_SECONDARY);
    }

    private void drawNotes(
            SceneNotes scene, ImGuiRenderer renderer, boolean locked, float availW, boolean compact) {
        syncString(textInput, scene.text);
        syncString(tagInput, scene.tag);
        syncString(filterInput, scene.filter);

        PanelWidgets.sectionHeader("场景标注 (仅本地)");
        if (ImGui.checkbox("在世界中显示标注##note_vis", scene.visible)) {
            scene.visible = !scene.visible;
        }

        float btnW = Math.max(52f, (availW - 8f) / 3f);
        for (int i = 0; i < NOTE_KINDS.length; i++) {
            if (i % 3 != 0) {
                ImGui.sameLine(0f, 4f);
            }
            SceneNotes.Kind k = NOTE_KINDS[i];
            if (PanelWidgets.toggleButton(k.label + "##nk_" + k.name(), btnW, scene.kind == k, !locked)) {
                scene.mode(k);
            }
        }

        if (PanelWidgets.textInput("文字 (至多 160 字)", "##note_text", "输入标注文字", textInput, !locked)) {
            scene.text = textInput.get();
        }
        if (PanelWidgets.textInput("标签 (至多 40 字)", "##note_tag", "用于分组筛选", tagInput, !locked)) {
            scene.tag = tagInput.get();
        }

        drawColorPicker(scene, locked, availW);

        SceneNotes.Note selected = scene.selected();
        if (scene.kind == SceneNotes.Kind.IMAGE || (selected != null && selected.kind() == SceneNotes.Kind.IMAGE)) {
            ImGui.separator();
            drawImageSection(scene, renderer, locked, availW);
        }

        if (selected != null) {
            ImGui.separator();
            PanelWidgets.keyValueRow("已选标注", selected.label(), PanelWidgets.COL_ACCENT_TEXT);
            float thirdW = Math.max(52f, (availW - 8f) / 3f);
            if (PanelWidgets.accentButton("保存属性##note_ren", thirdW, !locked)) {
                scene.rename();
            }
            ImGui.sameLine(0f, 4f);
            if (PanelWidgets.toggleButton("设为选区##note_box", thirdW, false, !locked)) {
                scene.useBounds();
            }
            ImGui.sameLine(0f, 4f);
            if (PanelWidgets.toggleButton("删除##note_del", thirdW, scene.erasing, !locked)) {
                scene.erase();
            }
        }

        ImGui.separator();
        if (PanelWidgets.textInput("按名称/标签筛选", "##note_filter", "输入关键词筛选", filterInput, true)) {
            scene.filter = filterInput.get();
        }

        PanelWidgets.sectionHeader("标注列表 (" + scene.notes.size() + ")");
        float listH = compact ? 100f : 148f;
        try {
            if (ImGui.beginChild("##note_list", 0f, listH, true)) {
                int shown = 0;
                for (SceneNotes.Note note : scene.notes) {
                    if (!scene.matches(note)) {
                        continue;
                    }
                    shown++;
                    String tagPart = PanelWidgets.isBlank(note.tag()) ? "" : " [" + note.tag() + "]";
                    String label = note.label() + tagPart + "##nitem_" + note.id();
                    if (ImGui.selectable(label, note.id() == scene.active)) {
                        scene.select(note.id(), true);
                    }
                }
                if (shown == 0) {
                    PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "无匹配的本地标注");
                }
            }
        } finally {
            ImGui.endChild();
        }
    }

    private void drawColorPicker(SceneNotes scene, boolean locked, float availW) {
        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "颜色");
        for (int i = 0; i < COLOR_PRESETS.length; i++) {
            if (i > 0) {
                ImGui.sameLine(0f, 4f);
            }
            int argb = COLOR_PRESETS[i];
            int imCol = SceneOverlay.argbToImGui(argb);
            ImGui.pushStyleColor(ImGuiCol.Button, imCol);
            ImGui.pushStyleColor(ImGuiCol.ButtonHovered, imCol);
            ImGui.pushStyleColor(ImGuiCol.ButtonActive, imCol);
            if (locked) {
                ImGui.beginDisabled(true);
            }
            try {
                if (ImGui.button("##nc_" + i, 22f, 22f) && !locked) {
                    scene.color = argb;
                }
            } finally {
                if (locked) {
                    ImGui.endDisabled();
                }
                ImGui.popStyleColor(3);
            }
        }

        colorBuf[0] = ((scene.color >>> 16) & 0xFF) / 255f;
        colorBuf[1] = ((scene.color >>> 8) & 0xFF) / 255f;
        colorBuf[2] = (scene.color & 0xFF) / 255f;
        if (locked) {
            ImGui.beginDisabled(true);
        }
        try {
            ImGui.setNextItemWidth(availW);
            if (ImGui.colorEdit3("##note_rgb", colorBuf, ImGuiColorEditFlags.NoInputs) && !locked) {
                int r = Mth.clamp(Math.round(colorBuf[0] * 255f), 0, 255);
                int g = Mth.clamp(Math.round(colorBuf[1] * 255f), 0, 255);
                int b = Mth.clamp(Math.round(colorBuf[2] * 255f), 0, 255);
                scene.color = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        } finally {
            if (locked) {
                ImGui.endDisabled();
            }
        }
    }

    private void drawImageSection(SceneNotes scene, ImGuiRenderer renderer, boolean locked, float availW) {
        PanelWidgets.sectionHeader("图片 (config/voxitect/images)");
        float halfW = Math.max(60f, (availW - 4f) * 0.5f);
        if (PanelWidgets.toggleButton("刷新图片##img_ref", halfW, false, !locked)) {
            scene.refreshImages();
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("重试加载##img_retry", halfW, false, !locked)) {
            renderer.retryPictures();
        }

        String previewLabel = PanelWidgets.isBlank(scene.image) ? "选择 PNG 图片..." : scene.image;
        if (locked) {
            ImGui.beginDisabled(true);
        }
        try {
            ImGui.setNextItemWidth(availW);
            if (ImGui.beginCombo("##img_combo", previewLabel)) {
                try {
                    if (scene.images.isEmpty()) {
                        PanelWidgets.textColored(PanelWidgets.COL_TEXT_MUTED, "目录中暂无 PNG");
                    } else {
                        for (String name : scene.images) {
                            boolean sel = name.equals(scene.image);
                            if (ImGui.selectable(name, sel)) {
                                scene.image = name;
                            }
                            if (sel) {
                                ImGui.setItemDefaultFocus();
                            }
                        }
                    }
                } finally {
                    ImGui.endCombo();
                }
            }
        } finally {
            if (locked) {
                ImGui.endDisabled();
            }
        }

        if (!PanelWidgets.isBlank(scene.image)) {
            ImGuiRenderer.Picture pic = renderer.picture(scene.pictures, scene.image);
            if (pic.id() != 0 && pic.width() > 0 && pic.height() > 0) {
                float maxW = Math.min(availW, 180f);
                float scale = Math.min(maxW / pic.width(), 100f / pic.height());
                ImGui.image(pic.id(), pic.width() * scale, pic.height() * scale);
            } else if (!PanelWidgets.isBlank(pic.error())) {
                PanelWidgets.textWrappedColored(PanelWidgets.COL_DANGER, pic.error());
            }
        }
    }

    private static void syncString(ImString target, String source) {
        String safe = source == null ? "" : source;
        if (!safe.equals(target.get())) {
            target.set(safe);
        }
    }
}
