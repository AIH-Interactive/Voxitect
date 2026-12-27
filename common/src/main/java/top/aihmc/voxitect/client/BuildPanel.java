// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import imgui.flag.ImGuiStyleVar;
import imgui.type.ImInt;
import imgui.type.ImString;
import top.aihmc.voxitect.world.BuildOps;

/** Inspector panel for F8 basic building tools. */
final class BuildPanel {
    private static final BlockVector3[] AXES = {
            BlockVector3.at(1, 0, 0), BlockVector3.at(-1, 0, 0),
            BlockVector3.at(0, 1, 0), BlockVector3.at(0, -1, 0),
            BlockVector3.at(0, 0, 1), BlockVector3.at(0, 0, -1)
    };
    private static final String[] AXIS_LABELS = {"+X", "-X", "+Y", "-Y", "+Z", "-Z"};
    private static final int[] ROTATIONS = {1, 2, 4};

    private final BlockPicker blockPicker = new BlockPicker();
    private final ImString materialInput = new ImString(256);
    private final ImInt radius = new ImInt(0);
    private final ImInt count = new ImInt(3);
    private final ImInt step = new ImInt(5);
    private final ImInt grow = new ImInt(0);
    private final ImInt pivotX = new ImInt(0);
    private final ImInt pivotY = new ImInt(0);
    private final ImInt pivotZ = new ImInt(0);
    private boolean pivotEditing = false;

    BuildPanel() {}

    void draw(EditorState editor, ImGuiRenderer renderer, boolean compact) {
        BuildDraft build = editor.build;
        boolean busy = editor.busy();
        syncInputs(build);

        drawModeSection(build, busy);
        ImGui.separator();
        drawParamsSection(editor, build, renderer, busy, compact);
        if (build.mode != BuildOps.Mode.STACK && build.mode != BuildOps.Mode.ARRAY) {
            ImGui.separator();
            drawSymmetrySection(build, busy);
        }
        ImGui.separator();
        drawPreviewSection(editor, build, busy, compact);
    }

    private void syncInputs(BuildDraft build) {
        if (!materialInput.get().equals(build.material)) {
            materialInput.set(build.material);
        }
        radius.set(build.radius);
        count.set(build.count);
        step.set(build.step);
        grow.set(build.grow);
        if (!pivotEditing) {
            BlockVector3 p = build.pivot();
            pivotX.set(p.getX());
            pivotY.set(p.getY());
            pivotZ.set(p.getZ());
        }
    }

    private void drawModeSection(BuildDraft build, boolean busy) {
        PanelWidgets.sectionHeader("建造模式");
        if (busy) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
            if (ImGui.beginCombo("##build_mode", build.mode.label)) {
                try {
                    for (BuildOps.Mode m : BuildOps.Mode.values()) {
                        boolean selected = build.mode == m;
                        if (ImGui.selectable(m.label + "##bm_" + m.name(), selected)) {
                            build.mode(m);
                            build.release();
                        }
                        if (selected) {
                            ImGui.setItemDefaultFocus();
                        }
                    }
                } finally {
                    ImGui.endCombo();
                }
            }
        } finally {
            ImGui.popStyleVar();
            if (busy) {
                ImGui.endDisabled();
            }
        }
        PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_SECONDARY, modeHint(build.mode));
    }

    private void drawParamsSection(
            EditorState editor, BuildDraft build, ImGuiRenderer renderer, boolean busy, boolean compact) {
        BuildOps.Mode mode = build.mode;
        PanelWidgets.sectionHeader("参数设置");

        if (usesMaterial(mode)) {
            if (blockPicker.field("目标材料", "b_mat", "如 minecraft:stone_bricks",
                    materialInput, renderer, !busy, compact)) {
                build.material = materialInput.get();
                build.changed();
            }
        }

        if (usesRadius(mode)) {
            if (intField("半径 (0–31)", "##b_radius", radius, 1, 4, !busy, v -> {
                build.radius = clamp(v, 0, 31);
                build.changed();
            })) {
                build.release();
            }
        }

        String countLabel = countLabel(mode);
        if (countLabel != null) {
            if (intField(countLabel, "##b_count", count, 1, 8, !busy, v -> {
                build.count = clamp(v, 1, 256);
                build.changed();
            })) {
                build.release();
            }
        }

        if (mode == BuildOps.Mode.ARRAY) {
            if (intField("步长 (1–4096)", "##b_step", step, 1, 16, !busy, v -> {
                build.step = clamp(v, 1, 4096);
                build.changed();
            })) {
                build.release();
            }
        }

        if (mode == BuildOps.Mode.EXTRUDE) {
            if (intField("截面扩缩 (-8..8)", "##b_grow", grow, 1, 2, !busy, v -> {
                build.grow = clamp(v, -8, 8);
                build.changed();
            })) {
                build.release();
            }
        }

        if (usesDirection(mode)) {
            drawDirectionRow(build, busy);
        }

        if (busy) {
            ImGui.beginDisabled(true);
        }
        try {
            if (usesOnFace(mode) && ImGui.checkbox("落在命中面外侧##b_onface", build.onFace)) {
                build.onFace = !build.onFace;
                build.changed();
                build.release();
            }
            if (usesFollowFace(mode) && ImGui.checkbox("随命中面方向##b_follow", build.followFace)) {
                build.followFace = !build.followFace;
                build.changed();
                build.release();
            }
            if ((mode == BuildOps.Mode.BALL || mode == BuildOps.Mode.CYLINDER)
                    && ImGui.checkbox("空心##b_shell", build.shell)) {
                build.shell = !build.shell;
                build.changed();
                build.release();
            }
            if (mode == BuildOps.Mode.EXTRUDE && ImGui.checkbox("移动原面##b_moveface", build.moveFace)) {
                build.moveFace = !build.moveFace;
                build.changed();
                build.release();
            }
            if ((mode == BuildOps.Mode.SMEAR || (mode == BuildOps.Mode.EXTRUDE && !build.moveFace))
                    && ImGui.checkbox("仅可替换方块##b_replace", build.replaceable)) {
                build.replaceable = !build.replaceable;
                build.changed();
                build.release();
            }
            if (!mode.region() && ImGui.checkbox("仅限当前选区内##b_within", build.within)) {
                build.within = !build.within;
                build.changed();
                build.release();
            }
            if ((mode == BuildOps.Mode.STACK || mode == BuildOps.Mode.ARRAY || mode == BuildOps.Mode.MIRROR)
                    && ImGui.checkbox("跳过空气##b_skipair", build.skipAir)) {
                build.skipAir = !build.skipAir;
                build.changed();
                build.release();
            }
            if ((mode == BuildOps.Mode.STACK || mode == BuildOps.Mode.ARRAY)
                    && ImGui.checkbox("复制实体##b_entities", build.entities)) {
                build.entities = !build.entities;
                build.changed();
                build.release();
            }
            if (ImGui.checkbox("复用复合选区筛选条件##b_filter", build.useFilter)) {
                build.useFilter = !build.useFilter;
                build.changed();
                build.release();
            }
        } finally {
            if (busy) {
                ImGui.endDisabled();
            }
        }

        if (mode.region()) {
            if (editor.frame() == null) {
                PanelWidgets.textWrappedColored(PanelWidgets.COL_WARNING, "请先框选或创建选区");
            }
        } else {
            int need = mode == BuildOps.Mode.LINE ? 2 : 1;
            int got = build.points.size();
            PanelWidgets.keyValueRow("已取落点", got + " 个 (至少 " + need + ")",
                    got >= need ? PanelWidgets.COL_SUCCESS : PanelWidgets.COL_WARNING);
            if (got > 0 && PanelWidgets.toggleButton("清空落点##b_clear_pts",
                    ImGui.getContentRegionAvailX(), false, !busy)) {
                build.points.clear();
                build.changed();
            }
        }
    }

    private void drawDirectionRow(BuildDraft build, boolean busy) {
        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "方向轴");
        float availW = ImGui.getContentRegionAvailX();
        float cellW = Math.max(30f, (availW - 20f) / 6f);
        for (int i = 0; i < AXES.length; i++) {
            if (i > 0) {
                ImGui.sameLine(0f, 4f);
            }
            BlockVector3 axis = AXES[i];
            if (PanelWidgets.toggleButton(AXIS_LABELS[i] + "##b_ax_" + i, cellW,
                    axis.equals(build.direction), !busy)) {
                build.direction = axis;
                build.changed();
                build.release();
            }
        }
    }

    private void drawSymmetrySection(BuildDraft build, boolean busy) {
        boolean isMirror = build.mode == BuildOps.Mode.MIRROR;
        if (isMirror) {
            PanelWidgets.sectionHeader("镜像与旋转对称");
        } else if (!ImGui.collapsingHeader("对称设置 (可选)##b_sym")) {
            return;
        }

        float availW = ImGui.getContentRegionAvailX();
        float thirdW = Math.max(48f, (availW - 8f) / 3f);
        if (PanelWidgets.toggleButton("镜像 X##b_mx", thirdW, build.mirrorX, !busy)) {
            build.mirrorX = !build.mirrorX;
            build.changed();
            build.release();
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("镜像 Y##b_my", thirdW, build.mirrorY, !busy)) {
            build.mirrorY = !build.mirrorY;
            build.changed();
            build.release();
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("镜像 Z##b_mz", thirdW, build.mirrorZ, !busy)) {
            build.mirrorZ = !build.mirrorZ;
            build.changed();
            build.release();
        }

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "绕 Y 轴旋转份数");
        for (int i = 0; i < ROTATIONS.length; i++) {
            if (i > 0) {
                ImGui.sameLine(0f, 4f);
            }
            int rot = ROTATIONS[i];
            if (PanelWidgets.toggleButton(rot + " 份##b_rot_" + rot, thirdW, build.rotations == rot, !busy)) {
                if (build.rotations != rot) {
                    build.rotations = rot;
                    build.changed();
                    build.release();
                }
            }
        }

        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY,
                isMirror ? "对称枢轴 XYZ (点击视口可直接设定)" : "对称枢轴 XYZ");
        boolean[] active = {false};
        boolean deactivated = false;
        if (busy) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            float itemW = Math.max(44f, (availW - 8f) / 3f);
            boolean edited = false;

            ImGui.setNextItemWidth(itemW);
            edited |= ImGui.inputInt("##b_px", pivotX, 0, 0);
            active[0] |= ImGui.isItemActive();
            deactivated |= ImGui.isItemDeactivatedAfterEdit();

            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(itemW);
            edited |= ImGui.inputInt("##b_py", pivotY, 0, 0);
            active[0] |= ImGui.isItemActive();
            deactivated |= ImGui.isItemDeactivatedAfterEdit();

            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(itemW);
            edited |= ImGui.inputInt("##b_pz", pivotZ, 0, 0);
            active[0] |= ImGui.isItemActive();
            deactivated |= ImGui.isItemDeactivatedAfterEdit();

            if (edited && !busy) {
                build.pivot = BlockVector3.at(pivotX.get(), pivotY.get(), pivotZ.get());
                build.changed();
            }
        } finally {
            ImGui.popStyleVar();
            if (busy) {
                ImGui.endDisabled();
            }
        }
        pivotEditing = active[0];
        if (deactivated && !busy) {
            build.release();
        }
        if (build.pivot != null && PanelWidgets.toggleButton("重置为自动枢轴##b_p_reset", availW, false, !busy)) {
            build.pivot = null;
            build.changed();
            build.release();
        }
    }

    private void drawPreviewSection(EditorState editor, BuildDraft build, boolean busy, boolean compact) {
        PanelWidgets.sectionHeader("预览与确认");
        float availW = ImGui.getContentRegionAvailX();
        if (PanelWidgets.accentButton("计算预览##b_preview", availW, !busy && build.ready())) {
            build.preview();
        }
        if (editor.preview != null) {
            ImGui.separator();
            PanelWidgets.editPreviewSection(editor, compact);
        } else if (!build.mode.region()) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "视口取点松开后将自动生成预览");
        }
    }

    private static boolean intField(
            String label, String id, ImInt value, int step, int stepFast,
            boolean enabled, java.util.function.IntConsumer onEdit) {
        PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, label);
        boolean deactivated = false;
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
            if (ImGui.inputInt(id, value, step, stepFast) && enabled) {
                onEdit.accept(value.get());
            }
            deactivated = ImGui.isItemDeactivatedAfterEdit() && enabled;
        } finally {
            ImGui.popStyleVar();
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
        return deactivated;
    }

    private static boolean usesMaterial(BuildOps.Mode m) {
        return switch (m) {
            case DRAW, LINE, BALL, CYLINDER, WALLS, FACES -> true;
            default -> false;
        };
    }

    private static boolean usesRadius(BuildOps.Mode m) {
        return switch (m) {
            case DRAW, LINE, BALL, CYLINDER, ERASE -> true;
            default -> false;
        };
    }

    private static boolean usesOnFace(BuildOps.Mode m) {
        return switch (m) {
            case DRAW, LINE, BALL, CYLINDER -> true;
            default -> false;
        };
    }

    private static boolean usesDirection(BuildOps.Mode m) {
        return switch (m) {
            case CYLINDER, STACK, ARRAY, EXTRUDE, SMEAR -> true;
            default -> false;
        };
    }

    private static boolean usesFollowFace(BuildOps.Mode m) {
        return switch (m) {
            case CYLINDER, EXTRUDE, SMEAR -> true;
            default -> false;
        };
    }

    private static String countLabel(BuildOps.Mode m) {
        return switch (m) {
            case CYLINDER -> "高度 (1–256)";
            case HOLLOW -> "壁厚 (1–256)";
            case STACK, ARRAY -> "新增份数 (1–256)";
            case EXTRUDE -> "挤出长度 (1–256)";
            case SMEAR -> "拖抹距离 (1–256)";
            default -> null;
        };
    }

    private static String modeHint(BuildOps.Mode m) {
        return switch (m) {
            case DRAW -> "左键拖动绘制方块，默认落在命中面外侧，松开自动预览";
            case LINE -> "左键选取两个端点生成直线，松开自动预览";
            case BALL -> "左键点击定球心，松开自动预览";
            case CYLINDER -> "左键点击定底面中心，沿方向轴生成圆柱";
            case WALLS -> "沿当前选区四壁填充材料";
            case FACES -> "沿当前选区六面外壳填充材料";
            case HOLLOW -> "保留指定壁厚并掏空当前选区内部";
            case STACK -> "沿方向轴紧邻堆叠当前选区（保留源区）";
            case ARRAY -> "沿方向轴按固定步长阵列复制当前选区";
            case EXTRUDE -> "左键点选连通面，沿方向轴挤出或移动该面";
            case SMEAR -> "左键从非空气方块拖动，沿方向轴拖抹取样方块";
            case ERASE -> "左键拖动按半径擦除方块，松开自动预览";
            case CONNECTED_ERASE -> "左键点选非空气方块，擦除同类连通区域";
            case MIRROR -> "对当前选区生成镜像或旋转副本，点击视口可设枢轴";
        };
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
