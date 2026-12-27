// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import imgui.type.ImInt;
import java.util.Objects;
import top.aihmc.voxitect.world.BlueprintLibrary;
import top.aihmc.voxitect.world.Box;

/** Inspector panel for F6 in-world blueprint placement preview and commit. */
final class PlacementPanel {
    private static final int[] TURN_STEPS = {0, 1, 2, 3};
    private static final String[] TURN_LABELS = {"0°", "90°", "180°", "270°"};

    private final ImInt origX = new ImInt(0);
    private final ImInt origY = new ImInt(0);
    private final ImInt origZ = new ImInt(0);

    private final ImInt landX = new ImInt(0);
    private final ImInt landY = new ImInt(64);
    private final ImInt landZ = new ImInt(0);

    private boolean anyInputActive = false;
    private BlueprintLibrary.Model syncedModel = null;
    private BlockVector3 syncedOrigin = null;
    private BlockVector3 syncedLanding = null;

    PlacementPanel() {}

    void draw(EditorState editor, boolean compact) {
        FileDraft file = editor.file;
        if (!file.active()) {
            return;
        }
        BlueprintLibrary.Model model = file.model;
        syncFromDraft(editor, file, model);

        boolean busy = editor.busy();
        boolean[] activeNow = {false};

        drawHeader(editor, file, model, busy);
        ImGui.separator();
        drawTransformAndOptions(file, busy);
        ImGui.separator();
        drawOriginAndLanding(editor, file, model, busy, activeNow);
        ImGui.separator();
        drawNotes(editor, file, model);

        if (editor.preview != null) {
            ImGui.separator();
            PanelWidgets.editPreviewSection(editor, compact);
        }

        anyInputActive = activeNow[0];
    }

    private void syncFromDraft(EditorState editor, FileDraft file, BlueprintLibrary.Model model) {
        if (model != syncedModel) {
            syncedModel = model;
            syncedOrigin = file.origin;
            syncedLanding = file.landing;
            if (file.origin != null) {
                setVec(file.origin, origX, origY, origZ);
            }
            BlockVector3 seed = file.landing != null
                    ? file.landing
                    : (editor.anchor != null ? editor.anchor : BlockVector3.at(0, 64, 0));
            setVec(seed, landX, landY, landZ);
            anyInputActive = false;
            return;
        }
        if (anyInputActive) {
            return;
        }
        if (file.origin != null && !Objects.equals(file.origin, syncedOrigin)) {
            syncedOrigin = file.origin;
            setVec(file.origin, origX, origY, origZ);
        }
        if (file.landing != null && !Objects.equals(file.landing, syncedLanding)) {
            syncedLanding = file.landing;
            setVec(file.landing, landX, landY, landZ);
        }
    }

    private static void setVec(BlockVector3 v, ImInt x, ImInt y, ImInt z) {
        x.set(v.getX());
        y.set(v.getY());
        z.set(v.getZ());
    }

    private void drawHeader(EditorState editor, FileDraft file, BlueprintLibrary.Model model, boolean busy) {
        PanelWidgets.sectionHeader("世界预放置");
        PanelWidgets.textWrappedColored(PanelWidgets.COL_ACCENT_TEXT, model.revision().entry().path());

        if (PanelWidgets.toggleButton("返回图库 (Esc)##place_back", ImGui.getContentRegionAvailX(), false, !busy)) {
            editor.cancel();
            return;
        }

        PanelWidgets.textWrappedColored(
                PanelWidgets.COL_TEXT_MUTED,
                "左键点击地面或拖动定落点，松开自动预览；Enter 确认写入，Esc 返回图库。");

        PanelWidgets.keyValueRow("文件尺寸", PanelWidgets.formatSize(model.bounds().size()), PanelWidgets.COL_TEXT_PRIMARY);
        Box projected = file.bounds();
        if (projected != null) {
            PanelWidgets.keyValueRow("目标范围", PanelWidgets.formatSize(projected.size()), PanelWidgets.COL_SELECTION);
        }
        if (file.landing != null) {
            PanelWidgets.keyValueRow("已定落点", PanelWidgets.formatPoint(file.landing), PanelWidgets.COL_SELECTION);
        } else if (file.location() != null) {
            PanelWidgets.keyValueRow("悬停预放置", PanelWidgets.formatPoint(file.location()), PanelWidgets.COL_TEXT_SECONDARY);
        } else {
            PanelWidgets.keyValueRow("当前落点", "未定 (点击地面)", PanelWidgets.COL_TEXT_MUTED);
        }
    }

    private void drawTransformAndOptions(FileDraft file, boolean busy) {
        PanelWidgets.sectionHeader("变换 (90° 步进 / 翻转)");
        float availW = ImGui.getContentRegionAvailX();
        float stepW = Math.max(40f, (availW - 12f) / 4f);
        boolean changed = false;

        for (int i = 0; i < TURN_STEPS.length; i++) {
            if (i > 0) {
                ImGui.sameLine(0f, 4f);
            }
            int step = TURN_STEPS[i];
            if (PanelWidgets.toggleButton(TURN_LABELS[i] + "##place_rot_" + step, stepW, file.turns == step, !busy)) {
                if (file.turns != step) {
                    file.turns = step;
                    changed = true;
                }
            }
        }

        float halfW = Math.max(60f, (availW - 4f) * 0.5f);
        if (PanelWidgets.toggleButton("翻转 X##place_mx", halfW, file.mirrorX, !busy)) {
            file.mirrorX = !file.mirrorX;
            changed = true;
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("翻转 Z##place_mz", halfW, file.mirrorZ, !busy)) {
            file.mirrorZ = !file.mirrorZ;
            changed = true;
        }

        PanelWidgets.sectionHeader("放置选项");
        if (busy) {
            ImGui.beginDisabled(true);
        }
        try {
            if (ImGui.checkbox("忽略空气##place_ignore_air", file.ignoreAir)) {
                file.ignoreAir = !file.ignoreAir;
                changed = true;
            }
            if (ImGui.checkbox("包含实体##place_entities", file.entities)) {
                file.entities = !file.entities;
                changed = true;
            }
            if (ImGui.checkbox("包含群系##place_biomes", file.biomes)) {
                file.biomes = !file.biomes;
                changed = true;
            }
        } finally {
            if (busy) {
                ImGui.endDisabled();
            }
        }

        if (changed) {
            file.changed();
        }
    }

    private void drawOriginAndLanding(
            EditorState editor, FileDraft file, BlueprintLibrary.Model model, boolean busy, boolean[] activeNow) {
        PanelWidgets.sectionHeader("原点与落点");
        PanelWidgets.keyValueRow("文件原点", PanelWidgets.formatPoint(model.origin()), PanelWidgets.COL_TEXT_SECONDARY);

        float availW = ImGui.getContentRegionAvailX();
        float halfW = Math.max(60f, (availW - 4f) * 0.5f);

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "放置锚点 (X / Y / Z)");
        PanelWidgets.vec3Row("place_orig", origX, origY, origZ, !busy, activeNow);
        if (PanelWidgets.toggleButton("应用锚点##place_apply_orig", halfW, false, !busy)) {
            BlockVector3 nextOrigin = BlockVector3.at(origX.get(), origY.get(), origZ.get());
            file.origin = nextOrigin;
            syncedOrigin = nextOrigin;
            file.changed();
        }
        ImGui.sameLine(0f, 4f);
        boolean atFileOrigin = model.origin().equals(file.origin)
                && origX.get() == model.origin().getX()
                && origY.get() == model.origin().getY()
                && origZ.get() == model.origin().getZ();
        if (PanelWidgets.toggleButton("恢复文件原点##place_reset_orig", halfW, false, !busy && !atFileOrigin)) {
            file.origin = model.origin();
            setVec(model.origin(), origX, origY, origZ);
            syncedOrigin = model.origin();
            file.changed();
        }

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "目标落点 (X / Y / Z)");
        PanelWidgets.vec3Row("place_land", landX, landY, landZ, !busy, activeNow);
        if (PanelWidgets.accentButton("应用落点##place_apply_land", halfW, !busy)) {
            BlockVector3 nextLanding = BlockVector3.at(landX.get(), landY.get(), landZ.get());
            file.landing = nextLanding;
            syncedLanding = nextLanding;
            file.changed();
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("使用参考点##place_use_anchor", halfW, false, !busy && editor.anchor != null)) {
            file.landing = editor.anchor;
            setVec(editor.anchor, landX, landY, landZ);
            syncedLanding = editor.anchor;
            file.changed();
        }
    }

    private void drawNotes(EditorState editor, FileDraft file, BlueprintLibrary.Model model) {
        PanelWidgets.textWrappedColored(
                PanelWidgets.COL_TEXT_MUTED,
                "视口仅绘制静态方块模型，不绘制普通实体与动态效果。");
        PanelWidgets.textWrappedColored(
                file.ignoreAir ? PanelWidgets.COL_TEXT_MUTED : PanelWidgets.COL_WARNING,
                "红格表示空气清除（关闭忽略空气后将清除目标处原有方块）。");

        LibraryState.Tile tile = editor.library.tile(model.revision().entry());
        if (tile != null && !PanelWidgets.isBlank(tile.message())) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_WARNING, "局部缺失: " + tile.message());
        }
        if (!PanelWidgets.isBlank(model.warning())) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_WARNING, "提示: " + model.warning());
        }
    }
}
