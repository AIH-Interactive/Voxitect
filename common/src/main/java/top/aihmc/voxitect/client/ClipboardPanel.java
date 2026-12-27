// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.Objects;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.ClipboardOps;

/** Inspector panel for F4 clipboard copy / cut / move / clone / paste operations. */
final class ClipboardPanel {
    private static final int[] TURN_STEPS = {0, 1, 2, 3};
    private static final String[] TURN_LABELS = {"0°", "90°", "180°", "270°"};

    private final ImInt originX = new ImInt(0);
    private final ImInt originY = new ImInt(64);
    private final ImInt originZ = new ImInt(0);

    private final ImInt landX = new ImInt(0);
    private final ImInt landY = new ImInt(64);
    private final ImInt landZ = new ImInt(0);

    private final BlockPicker picker = new BlockPicker();
    private final ImString backfillInput = new ImString("minecraft:air", 256);

    private boolean anyInputActive = false;
    private BlockVector3 syncedOrigin = null;
    private BlockVector3 syncedLanding = null;
    private String syncedBackfill = "minecraft:air";

    ClipboardPanel() {}

    void draw(EditorState editor, ImGuiRenderer renderer, boolean compact) {
        ClipDraft clip = editor.clip;
        syncFromDraft(clip);

        boolean busy = editor.busy();
        boolean hasSelection = editor.selection != null && editor.selection.bounds() != null;
        boolean[] activeNow = {false};

        drawClipboardInfo(clip, busy, hasSelection);
        ImGui.separator();
        drawModeSection(editor, clip, busy);
        ImGui.separator();
        drawOriginAndLanding(editor, clip, busy, activeNow);
        ImGui.separator();
        drawTransformAndOptions(editor, clip, renderer, busy, compact);
        ImGui.separator();
        drawRiskAndPreview(editor, clip, busy, hasSelection, compact);

        anyInputActive = activeNow[0];
    }

    private void syncFromDraft(ClipDraft clip) {
        if (anyInputActive) {
            return;
        }
        if (!Objects.equals(clip.origin, syncedOrigin)) {
            syncedOrigin = clip.origin;
            if (clip.origin != null) {
                setVec(clip.origin, originX, originY, originZ);
            }
        }
        if (!Objects.equals(clip.landing, syncedLanding)) {
            syncedLanding = clip.landing;
            if (clip.landing != null) {
                setVec(clip.landing, landX, landY, landZ);
            }
        }
        String backfill = clip.backfill == null ? "" : clip.backfill;
        if (!Objects.equals(backfill, syncedBackfill)) {
            syncedBackfill = backfill;
            backfillInput.set(backfill);
        }
    }

    private static void setVec(BlockVector3 v, ImInt x, ImInt y, ImInt z) {
        x.set(v.getX());
        y.set(v.getY());
        z.set(v.getZ());
    }

    private void drawClipboardInfo(ClipDraft clip, boolean busy, boolean hasSelection) {
        PanelWidgets.sectionHeader("WorldEdit 剪贴板");
        ClipboardOps.Info info = clip.info;
        if (info == null) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "剪贴板为空，可先读取或复制选区");
        } else {
            PanelWidgets.keyValueRow("尺寸", PanelWidgets.formatSize(info.bounds().size()), PanelWidgets.COL_TEXT_PRIMARY);
            PanelWidgets.keyValueRow("原点", PanelWidgets.formatPoint(info.origin()), PanelWidgets.COL_TEXT_PRIMARY);
            PanelWidgets.keyValueRow("实体", info.entities() + " 个", PanelWidgets.COL_TEXT_SECONDARY);
            PanelWidgets.keyValueRow("群系", info.biomes() ? "包含" : "不含",
                    info.biomes() ? PanelWidgets.COL_SUCCESS : PanelWidgets.COL_TEXT_MUTED);
        }

        float availW = ImGui.getContentRegionAvailX();
        float halfW = Math.max(60f, (availW - 8f) * 0.5f);
        if (PanelWidgets.toggleButton("读取##clip_read", halfW, false, !busy)) {
            clip.read();
        }
        ImGui.sameLine(0f, 8f);
        if (PanelWidgets.accentButton("复制选区##clip_copy", halfW, !busy && hasSelection)) {
            clip.copy();
        }
        PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED,
                "复制选区只读源区并写入 WE 剪贴板，不修改世界方块");
    }

    private void drawModeSection(EditorState editor, ClipDraft clip, boolean busy) {
        PanelWidgets.sectionHeader("世界写入模式");
        float availW = ImGui.getContentRegionAvailX();
        float halfW = Math.max(60f, (availW - 4f) * 0.5f);

        modeButton(editor, clip, ClipboardOps.Mode.PASTE, "粘贴##clip_m_paste", halfW, busy);
        ImGui.sameLine(0f, 4f);
        modeButton(editor, clip, ClipboardOps.Mode.CLONE, "选区副本##clip_m_clone", halfW, busy);

        modeButton(editor, clip, ClipboardOps.Mode.MOVE, "移动建筑##clip_m_move", halfW, busy);
        ImGui.sameLine(0f, 4f);
        modeButton(editor, clip, ClipboardOps.Mode.CUT, "剪切##clip_m_cut", halfW, busy);
    }

    private static void modeButton(
            EditorState editor, ClipDraft clip, ClipboardOps.Mode target, String label, float w, boolean busy) {
        if (PanelWidgets.toggleButton(label, w, clip.action == target, !busy)) {
            if (clip.action != target) {
                clip.action = target;
                editor.invalidateEdit();
            }
        }
    }

    private void drawOriginAndLanding(EditorState editor, ClipDraft clip, boolean busy, boolean[] activeNow) {
        PanelWidgets.sectionHeader("原点与落点");

        BlockVector3 autoOrigin = autoOrigin(editor, clip);
        boolean customOrigin = clip.origin != null;
        if (busy) {
            ImGui.beginDisabled(true);
        }
        try {
            if (ImGui.checkbox("自定义原点##clip_custom_origin", customOrigin)) {
                if (customOrigin) {
                    clip.origin = null;
                } else {
                    BlockVector3 seed = autoOrigin != null
                            ? autoOrigin
                            : (editor.anchor != null ? editor.anchor : BlockVector3.at(originX.get(), originY.get(), originZ.get()));
                    setVec(seed, originX, originY, originZ);
                    clip.origin = seed;
                    syncedOrigin = seed;
                }
                editor.invalidateEdit();
            }
        } finally {
            if (busy) {
                ImGui.endDisabled();
            }
        }

        if (clip.origin == null) {
            String autoLabel = clip.action == ClipboardOps.Mode.PASTE ? "自动 (剪贴板原点)" : "自动 (源区最小点)";
            PanelWidgets.keyValueRow(autoLabel, PanelWidgets.formatPoint(autoOrigin), PanelWidgets.COL_TEXT_SECONDARY);
        } else {
            if (PanelWidgets.vec3Row("clip_orig", originX, originY, originZ, !busy, activeNow)) {
                clip.origin = BlockVector3.at(originX.get(), originY.get(), originZ.get());
                syncedOrigin = clip.origin;
                editor.invalidateEdit();
            }
        }

        if (clip.action == ClipboardOps.Mode.CUT) {
            return;
        }

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "目标落点 (X / Y / Z)");
        if (PanelWidgets.vec3Row("clip_land", landX, landY, landZ, !busy, activeNow)) {
            clip.landing = BlockVector3.at(landX.get(), landY.get(), landZ.get());
            syncedLanding = clip.landing;
            editor.invalidateEdit();
        }

        float availW = ImGui.getContentRegionAvailX();
        if (PanelWidgets.toggleButton("使用当前参考点##clip_use_anchor", availW, false, !busy && editor.anchor != null)) {
            clip.landing = editor.anchor;
            setVec(editor.anchor, landX, landY, landZ);
            syncedLanding = editor.anchor;
            editor.invalidateEdit();
        }
        PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED,
                "左键点击世界方块顶面自动定落点，松开即计算精确预览");
    }

    private static BlockVector3 autoOrigin(EditorState editor, ClipDraft clip) {
        if (clip.action == ClipboardOps.Mode.PASTE) {
            return clip.info != null ? clip.info.origin() : null;
        }
        Box frame = editor.frame();
        return frame != null ? frame.min() : null;
    }

    private void drawTransformAndOptions(
            EditorState editor, ClipDraft clip, ImGuiRenderer renderer, boolean busy, boolean compact) {
        boolean isCut = clip.action == ClipboardOps.Mode.CUT;
        boolean changed = false;

        if (!isCut) {
            PanelWidgets.sectionHeader("变换 (90° 步进 / 镜像)");
            float availW = ImGui.getContentRegionAvailX();
            float stepW = Math.max(40f, (availW - 12f) / 4f);
            for (int i = 0; i < TURN_STEPS.length; i++) {
                if (i > 0) {
                    ImGui.sameLine(0f, 4f);
                }
                int step = TURN_STEPS[i];
                if (PanelWidgets.toggleButton(TURN_LABELS[i] + "##clip_rot_" + step, stepW, clip.turns == step, !busy)) {
                    if (clip.turns != step) {
                        clip.turns = step;
                        changed = true;
                    }
                }
            }

            float halfW = Math.max(60f, (availW - 4f) * 0.5f);
            if (PanelWidgets.toggleButton("X 镜像##clip_mx", halfW, clip.mirrorX, !busy)) {
                clip.mirrorX = !clip.mirrorX;
                changed = true;
            }
            ImGui.sameLine(0f, 4f);
            if (PanelWidgets.toggleButton("Z 镜像##clip_mz", halfW, clip.mirrorZ, !busy)) {
                clip.mirrorZ = !clip.mirrorZ;
                changed = true;
            }
        }

        PanelWidgets.sectionHeader("复制与粘贴选项");
        if (busy) {
            ImGui.beginDisabled(true);
        }
        try {
            if (!isCut && ImGui.checkbox("忽略空气##clip_ignore_air", clip.ignoreAir)) {
                clip.ignoreAir = !clip.ignoreAir;
                changed = true;
            }
            if (ImGui.checkbox("包含实体##clip_entities", clip.entities)) {
                clip.entities = !clip.entities;
                changed = true;
            }
            if (ImGui.checkbox("包含群系##clip_biomes", clip.biomes)) {
                clip.biomes = !clip.biomes;
                changed = true;
            }
        } finally {
            if (busy) {
                ImGui.endDisabled();
            }
        }

        if (isCut || clip.action == ClipboardOps.Mode.MOVE) {
            if (picker.field(
                    "源区回填 Pattern", "clip_backfill", "默认 minecraft:air", backfillInput, renderer, !busy, compact)) {
                clip.backfill = backfillInput.get();
                syncedBackfill = clip.backfill;
                changed = true;
            }
        }

        if (changed) {
            editor.invalidateEdit();
        }
    }

    private void drawRiskAndPreview(
            EditorState editor, ClipDraft clip, boolean busy, boolean hasSelection, boolean compact) {
        Box source = editor.frame();
        Box target = clip.bounds();

        if (target != null) {
            PanelWidgets.keyValueRow("目标范围", PanelWidgets.formatSize(target.size()), PanelWidgets.COL_SELECTION);
        }

        if (source != null && target != null
                && (clip.action == ClipboardOps.Mode.MOVE || clip.action == ClipboardOps.Mode.CLONE)
                && overlaps(source, target)) {
            String overlapMsg = clip.action == ClipboardOps.Mode.MOVE
                    ? "重叠提示: 源区与目标重叠，重叠处优先保留放置结果，其余源区将回填"
                    : "重叠提示: 目标区域与源区重叠，将覆盖源区部分方块";
            PanelWidgets.textWrappedColored(PanelWidgets.COL_WARNING, overlapMsg);
        }

        PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_SECONDARY, riskHint(clip.action));

        boolean canPreview = canPreview(clip, busy, hasSelection);
        if (PanelWidgets.accentButton("预览修改##clip_preview", ImGui.getContentRegionAvailX(), canPreview)) {
            clip.preview();
        }

        if (!canPreview && !busy) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, missingHint(clip, hasSelection));
        }

        if (editor.preview != null) {
            ImGui.separator();
            PanelWidgets.editPreviewSection(editor, compact);
        }
    }

    private static boolean canPreview(ClipDraft clip, boolean busy, boolean hasSelection) {
        if (busy) {
            return false;
        }
        return switch (clip.action) {
            case PASTE -> clip.info != null && clip.landing != null;
            case CUT -> hasSelection;
            case MOVE, CLONE -> hasSelection && clip.landing != null;
        };
    }

    private static String missingHint(ClipDraft clip, boolean hasSelection) {
        return switch (clip.action) {
            case PASTE -> clip.info == null ? "请先读取或复制内容到剪贴板" : "请先指定落点 (面板输入或点击世界方块顶面)";
            case CUT -> "请先建立完整选区";
            case MOVE, CLONE -> !hasSelection ? "请先建立完整选区" : "请先指定落点 (面板输入或点击世界方块顶面)";
        };
    }

    private static String riskHint(ClipboardOps.Mode mode) {
        return switch (mode) {
            case CUT -> "风险提示: 确认后将写入 WE 剪贴板并回填源区，会修改世界";
            case MOVE -> "风险提示: 确认后将搬迁建筑并回填源区，目标非空气方块将被覆盖";
            case CLONE -> "风险提示: 确认后将在落点生成选区副本，目标非空气方块将被覆盖";
            case PASTE -> "风险提示: 确认后将粘贴 WE 剪贴板内容，目标非空气方块将被覆盖";
        };
    }

    private static boolean overlaps(Box a, Box b) {
        BlockVector3 aMin = a.min();
        BlockVector3 aMax = a.max();
        BlockVector3 bMin = b.min();
        BlockVector3 bMax = b.max();
        return aMin.getX() <= bMax.getX() && aMax.getX() >= bMin.getX()
                && aMin.getY() <= bMax.getY() && aMax.getY() >= bMin.getY()
                && aMin.getZ() <= bMax.getZ() && aMax.getZ() >= bMin.getZ();
    }
}
