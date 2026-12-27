// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import imgui.flag.ImGuiStyleVar;
import imgui.type.ImInt;
import imgui.type.ImString;
import net.minecraft.util.Mth;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import top.aihmc.voxitect.world.Placement;
import top.aihmc.voxitect.world.ScatterOps;

/** Inspector panel for Tool.SCATTER (F11). */
final class ScatterPanel {
    private static final int[] TURN_OPTIONS = {-1, 0, 1, 2, 3};
    private static final String[] TURN_OPT_LABELS = {"随机", "0°", "90°", "180°", "270°"};
    private static final String[] ROT_LABELS = {"0°", "90°", "180°", "270°"};

    private final BlockPicker foundationPicker = new BlockPicker();
    private final ImInt[] weightInputs = new ImInt[ScatterOps.MAX_POOL];
    private final boolean[] weightActive = new boolean[ScatterOps.MAX_POOL];

    private final ImInt candX = new ImInt(0);
    private final ImInt candY = new ImInt(64);
    private final ImInt candZ = new ImInt(0);
    private boolean candInputActive = false;
    private int syncedActive = -1;
    private BlockVector3 syncedTarget = null;

    private final ImInt seedIn = new ImInt(1);
    private final ImInt chanceIn = new ImInt(100);
    private final ImInt gapIn = new ImInt(1);
    private final ImInt percentIn = new ImInt(0);
    private final ImInt limitIn = new ImInt(32);
    private final ImInt depthIn = new ImInt(64);
    private final ImInt liftIn = new ImInt(0);
    private final ImInt fallIn = new ImInt(0);
    private final ImInt supportIn = new ImInt(0);
    private final ImString foundationIn = new ImString("minecraft:stone", 256);
    private boolean optInputActive = false;

    ScatterPanel() {
        for (int i = 0; i < weightInputs.length; i++) {
            weightInputs[i] = new ImInt(1);
        }
    }

    void draw(EditorState editor, ImGuiRenderer renderer, boolean compact) {
        ScatterDraft scatter = editor.scatter;
        boolean busy = editor.busy() || editor.gizmo.dragging();

        drawTopActions(editor, scatter, busy, compact);
        ImGui.separator();
        drawPoolSection(scatter, busy, compact);
        ImGui.separator();
        drawCandidateSection(scatter, busy, compact);

        if (editor.preview != null) {
            ImGui.separator();
            PanelWidgets.editPreviewSection(editor, compact);
        }

        ImGui.separator();
        drawGlobalOptions(scatter, renderer, busy, compact);
    }

    private void drawTopActions(EditorState editor, ScatterDraft scatter, boolean busy, boolean compact) {
        PanelWidgets.sectionHeader("蓝图散布");
        float availW = ImGui.getContentRegionAvailX();
        float halfW = Math.max(60f, (availW - 4f) * 0.5f);

        boolean hasSelection = editor.selection != null && editor.selection.bounds() != null;
        boolean canGen = !busy && !scatter.pool.isEmpty() && hasSelection;
        if (PanelWidgets.accentButton("从选区生成##sc_gen", halfW, canGen)) {
            scatter.generate();
        }
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip("按选区与参数重新生成候选");
        }
        ImGui.sameLine(0f, 4f);
        boolean canPreview = !busy && !scatter.stamps.isEmpty();
        if (PanelWidgets.toggleButton("核对清单##sc_prev", halfW, false, canPreview)) {
            scatter.preview();
        }
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip("按当前清单重算占地与地基");
        }

        boolean hasLibSel = editor.library.selected != null;
        if (PanelWidgets.toggleButton("加入已选蓝图##sc_add_sel", halfW, false, !busy && hasLibSel)) {
            scatter.addSelected();
        }
        if (ImGui.isItemHovered()) {
            String tip = hasLibSel
                    ? "加入: " + editor.library.selected.path()
                    : "请先在图库选择蓝图";
            ImGui.setTooltip(tip);
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("去图库选图##sc_to_lib", halfW, false, !busy)) {
            editor.select(EditorState.Tool.LIBRARY);
        }

        PanelWidgets.textWrappedColored(
                PanelWidgets.COL_TEXT_MUTED,
                compact ? "拖画追加 · 点预览选中 · 忽略空气/空位/实体/群系"
                        : "视口左键拖画追加 · 点击预览选中微调 · 忽略空气/结构空位/实体/群系");
    }

    private void drawPoolSection(ScatterDraft scatter, boolean busy, boolean compact) {
        PanelWidgets.sectionHeader("蓝图池 (" + scatter.pool.size() + "/" + ScatterOps.MAX_POOL + ")");
        if (scatter.pool.isEmpty()) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "池为空，请从蓝图库加入蓝图。");
            return;
        }

        Map<String, Integer> nameCounts = new HashMap<>();
        int totalWeight = 0;
        for (ScatterOps.Source src : scatter.pool) {
            String name = src.file().entry().name();
            nameCounts.merge(name, 1, Integer::sum);
            totalWeight += Math.max(0, src.weight());
        }

        float rowH = ImGui.getFrameHeightWithSpacing();
        float listH = Math.min(compact ? 72f : 92f, scatter.pool.size() * rowH + 6f);
        int removeIndex = -1;

        try {
            if (ImGui.beginChild("##sc_pool_list", 0f, listH, true)) {
                float availW = ImGui.getContentRegionAvailX();
                float rmW = 24f;
                float pctW = 34f;
                float weightW = 48f;
                float nameW = Math.max(48f, availW - rmW - pctW - weightW - 12f);

                for (int i = 0; i < scatter.pool.size(); i++) {
                    ScatterOps.Source src = scatter.pool.get(i);
                    String name = src.file().entry().name();
                    String path = src.file().entry().path();
                    String label = nameCounts.getOrDefault(name, 0) > 1 ? path : name;

                    if (!weightActive[i]) {
                        weightInputs[i].set(src.weight());
                    }

                    ImGui.alignTextToFramePadding();
                    PanelWidgets.textColored(PanelWidgets.COL_TEXT_PRIMARY, ellipsize(label, nameW));
                    if (ImGui.isItemHovered()) {
                        ImGui.setTooltip(path + "\n移除会清空候选");
                    }

                    ImGui.sameLine(ImGui.getWindowContentRegionMaxX() - rmW - pctW - weightW - 8f);
                    if (busy) {
                        ImGui.beginDisabled(true);
                    }
                    ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
                    try {
                        ImGui.setNextItemWidth(weightW);
                        boolean edited = ImGui.inputInt("##sc_w_" + i, weightInputs[i], 0, 0);
                        weightActive[i] = ImGui.isItemActive();
                        if (ImGui.isItemHovered()) {
                            ImGui.setTooltip("权重 (0-1000)");
                        }
                        if (edited && !busy) {
                            int clamped = Mth.clamp(weightInputs[i].get(), 0, 1000);
                            if (clamped != src.weight()) {
                                scatter.weight(i, clamped);
                                scatter.changed();
                            }
                        }
                    } finally {
                        ImGui.popStyleVar();
                        if (busy) {
                            ImGui.endDisabled();
                        }
                    }

                    ImGui.sameLine(0f, 4f);
                    double pct = totalWeight > 0 ? (src.weight() * 100.0 / totalWeight) : 0.0;
                    PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY,
                            String.format(Locale.ROOT, "%3.0f%%", pct));

                    ImGui.sameLine(0f, 4f);
                    if (PanelWidgets.toggleButton("×##sc_rm_src_" + i, rmW, false, !busy)) {
                        removeIndex = i;
                    }
                    if (ImGui.isItemHovered()) {
                        ImGui.setTooltip("移除并清空候选");
                    }
                }
            }
        } finally {
            ImGui.endChild();
        }

        if (removeIndex >= 0) {
            scatter.removeSource(removeIndex);
        }
    }

    private void drawCandidateSection(ScatterDraft scatter, boolean busy, boolean compact) {
        float startX = ImGui.getCursorPosX();
        float availW = ImGui.getContentRegionAvailX();
        ImGui.alignTextToFramePadding();
        PanelWidgets.sectionHeader("候选清单 (" + scatter.stamps.size() + "/" + scatter.limit + ")");
        if (!scatter.stamps.isEmpty()) {
            float clrW = 48f;
            ImGui.sameLine(startX + Math.max(0f, availW - clrW));
            if (PanelWidgets.toggleButton("清空##sc_clear", clrW, false, !busy)) {
                scatter.clear();
            }
        }

        if (scatter.stamps.isEmpty()) {
            PanelWidgets.textWrappedColored(PanelWidgets.COL_TEXT_MUTED, "暂无候选；请点击“从选区生成”或在视口左键拖画。");
            syncedActive = -1;
            syncedTarget = null;
            candInputActive = false;
            return;
        }

        float rowH = ImGui.getTextLineHeight() * 2f + ImGui.getStyle().getItemSpacingY();
        float listH = Math.min(compact ? 104f : 136f, scatter.stamps.size() * rowH + 12f);
        boolean scrollToActive = scatter.active >= 0 && scatter.active != syncedActive;
        try {
            if (ImGui.beginChild("##sc_cand_list", 0f, listH, true)) {
                float rowW = Math.max(60f, ImGui.getContentRegionAvailX());
                for (int i = 0; i < scatter.stamps.size(); i++) {
                    ScatterOps.Stamp st = scatter.stamps.get(i);
                    ScatterOps.Source src = (st.source() >= 0 && st.source() < scatter.pool.size())
                            ? scatter.pool.get(st.source())
                            : null;
                    String name = src != null ? src.file().entry().name() : ("#" + st.source());
                    String path = src != null ? src.file().entry().path() : name;
                    Placement p = st.placement();
                    BlockVector3 t = p.target();
                    String mirror = (p.mirrorX() ? " X" : "") + (p.mirrorZ() ? " Z" : "");
                    String line1 = ellipsize("#" + (i + 1) + " " + name, rowW);
                    String line2 = "  (" + t.getX() + "," + t.getY() + "," + t.getZ() + ") " + (p.turns() * 90) + "°" + mirror;
                    if (ImGui.selectable(line1 + "\n" + line2 + "##sc_st_" + i, i == scatter.active) && !busy) {
                        scatter.active = i;
                    }
                    if (scrollToActive && i == scatter.active) {
                        ImGui.setScrollHereY(0.5f);
                    }
                    if (ImGui.isItemHovered()) {
                        String mirrorText = p.mirrorX() && p.mirrorZ() ? "X+Z"
                                : (p.mirrorX() ? "X" : (p.mirrorZ() ? "Z" : "无"));
                        ImGui.setTooltip(path + "\n坐标: " + t.getX() + ", " + t.getY() + ", " + t.getZ()
                                + "\n转向: " + (p.turns() * 90) + "° · 镜像: " + mirrorText);
                    }
                }
            }
        } finally {
            ImGui.endChild();
        }

        drawActiveCandidateEditor(scatter, busy);
    }

    private void drawActiveCandidateEditor(ScatterDraft scatter, boolean busy) {
        ScatterOps.Stamp current = scatter.current();
        if (current == null) {
            syncedActive = -1;
            syncedTarget = null;
            candInputActive = false;
            return;
        }

        Placement p = current.placement();
        BlockVector3 target = p.target();
        if (scatter.active != syncedActive) {
            syncedActive = scatter.active;
            syncedTarget = target;
            candX.set(target.getX());
            candY.set(target.getY());
            candZ.set(target.getZ());
            candInputActive = false;
        } else if (!candInputActive && !Objects.equals(target, syncedTarget)) {
            syncedTarget = target;
            candX.set(target.getX());
            candY.set(target.getY());
            candZ.set(target.getZ());
        }

        PanelWidgets.textColored(PanelWidgets.COL_ACCENT_TEXT, "微调 #" + (scatter.active + 1) + " (XYZ / 旋转 / 镜像)");
        boolean committed = false;
        boolean activeNow = false;
        if (busy) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            float availW = ImGui.getContentRegionAvailX();
            float itemW = Math.max(44f, (availW - 8f) / 3f);

            ImGui.setNextItemWidth(itemW);
            ImGui.inputInt("##sc_cx", candX, 0, 0);
            activeNow |= ImGui.isItemActive();
            committed |= ImGui.isItemDeactivatedAfterEdit();

            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(itemW);
            ImGui.inputInt("##sc_cy", candY, 0, 0);
            activeNow |= ImGui.isItemActive();
            committed |= ImGui.isItemDeactivatedAfterEdit();

            ImGui.sameLine(0f, 4f);
            ImGui.setNextItemWidth(itemW);
            ImGui.inputInt("##sc_cz", candZ, 0, 0);
            activeNow |= ImGui.isItemActive();
            committed |= ImGui.isItemDeactivatedAfterEdit();
        } finally {
            ImGui.popStyleVar();
            if (busy) {
                ImGui.endDisabled();
            }
        }
        candInputActive = activeNow;

        if (committed && !busy) {
            BlockVector3 next = BlockVector3.at(candX.get(), candY.get(), candZ.get());
            if (!next.equals(target)) {
                syncedTarget = next;
                scatter.adjust(next, p.turns(), p.mirrorX(), p.mirrorZ());
                return;
            }
        }

        float availW = ImGui.getContentRegionAvailX();
        float rotW = Math.max(36f, (availW - 12f) / 4f);
        for (int t = 0; t < 4; t++) {
            if (t > 0) {
                ImGui.sameLine(0f, 4f);
            }
            if (PanelWidgets.toggleButton(ROT_LABELS[t] + "##sc_crot_" + t, rotW, p.turns() == t, !busy)) {
                if (p.turns() != t) {
                    scatter.adjust(target, t, p.mirrorX(), p.mirrorZ());
                    return;
                }
            }
        }

        float thirdW = Math.max(48f, (availW - 8f) / 3f);
        if (PanelWidgets.toggleButton("镜像 X##sc_cmx", thirdW, p.mirrorX(), !busy)) {
            scatter.adjust(target, p.turns(), !p.mirrorX(), p.mirrorZ());
            return;
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("镜像 Z##sc_cmz", thirdW, p.mirrorZ(), !busy)) {
            scatter.adjust(target, p.turns(), p.mirrorX(), !p.mirrorZ());
            return;
        }
        ImGui.sameLine(0f, 4f);
        if (PanelWidgets.toggleButton("移除##sc_crm", thirdW, false, !busy)) {
            scatter.remove();
        }
    }

    private void drawGlobalOptions(ScatterDraft scatter, ImGuiRenderer renderer, boolean busy, boolean compact) {
        if (!optInputActive) {
            seedIn.set(scatter.seed);
            chanceIn.set(scatter.chance);
            gapIn.set(scatter.gap);
            percentIn.set(scatter.percent);
            limitIn.set(scatter.limit);
            depthIn.set(scatter.depth);
            liftIn.set(scatter.lift);
            fallIn.set(scatter.fall);
            supportIn.set(scatter.support);
            if (!Objects.equals(foundationIn.get(), scatter.foundation)) {
                foundationIn.set(scatter.foundation == null ? "" : scatter.foundation);
            }
        }

        boolean[] activeNow = {false};
        boolean changed = false;

        if (ImGui.collapsingHeader("散布与间距参数##sc_opt_dist")) {
            PanelWidgets.textWrappedColored(
                    PanelWidgets.COL_TEXT_MUTED,
                    "净距取“固定格数”与“平均旋转尺寸×百分比”较大值；改参数后需重新生成才重抽。");

            changed |= intField("随机种子", "##sc_seed", seedIn, Integer.MIN_VALUE, Integer.MAX_VALUE, !busy, activeNow,
                    v -> scatter.seed = v);
            changed |= intField("出现率 (%)", "##sc_chance", chanceIn, 0, 100, !busy, activeNow,
                    v -> scatter.chance = v);
            changed |= intField("固定净距 (0–256格)", "##sc_gap", gapIn, 0, 256, !busy, activeNow,
                    v -> scatter.gap = v);
            changed |= intField("尺寸净距 (0–800%)", "##sc_pct", percentIn, 0, 800, !busy, activeNow,
                    v -> scatter.percent = v);
            changed |= intField("本批上限 (1–256项)", "##sc_limit", limitIn, 1, ScatterOps.MAX_STAMPS, !busy, activeNow,
                    v -> scatter.limit = v);

            PanelWidgets.textColored(PanelWidgets.COL_TEXT_SECONDARY, "朝向旋转");
            float availW = ImGui.getContentRegionAvailX();
            float btnW = Math.max(32f, (availW - 16f) / 5f);
            for (int i = 0; i < TURN_OPTIONS.length; i++) {
                if (i > 0) {
                    ImGui.sameLine(0f, 4f);
                }
                int opt = TURN_OPTIONS[i];
                if (PanelWidgets.toggleButton(TURN_OPT_LABELS[i] + "##sc_turn_" + i, btnW, scatter.turns == opt, !busy)) {
                    if (scatter.turns != opt) {
                        scatter.turns = opt;
                        changed = true;
                    }
                }
            }

            if (busy) {
                ImGui.beginDisabled(true);
            }
            try {
                if (ImGui.checkbox("使用复合选区筛选##sc_filter", scatter.useFilter)) {
                    scatter.useFilter = !scatter.useFilter;
                    changed = true;
                }
            } finally {
                if (busy) {
                    ImGui.endDisabled();
                }
            }
        }

        if (ImGui.collapsingHeader("贴地、下落与地基##sc_opt_ground")) {
            PanelWidgets.textWrappedColored(
                    PanelWidgets.COL_TEXT_MUTED,
                    "贴地从落点向下探测，高度偏移独立；重力下落与地基填0关闭，未命中地面跳过。");

            if (busy) {
                ImGui.beginDisabled(true);
            }
            try {
                if (ImGui.checkbox("从落点向下贴地探测##sc_ground", scatter.ground)) {
                    scatter.ground = !scatter.ground;
                    changed = true;
                }
            } finally {
                if (busy) {
                    ImGui.endDisabled();
                }
            }

            changed |= intField("探测深度 (1–256格)", "##sc_depth", depthIn, 1, 256, !busy && scatter.ground, activeNow,
                    v -> scatter.depth = v);
            changed |= intField("高度偏移 (±128格)", "##sc_lift", liftIn, -128, 128, !busy, activeNow,
                    v -> scatter.lift = v);
            changed |= intField("重力下落 (0=关, 0–128)", "##sc_fall", fallIn, 0, 128, !busy, activeNow,
                    v -> scatter.fall = v);
            changed |= intField("地基填充 (0=关, 0–128)", "##sc_supp", supportIn, 0, 128, !busy, activeNow,
                    v -> scatter.support = v);

            if (foundationPicker.field("地基方块", "sc_foundation", "如 minecraft:stone",
                    foundationIn, renderer, !busy && scatter.support > 0, compact)) {
                scatter.foundation = foundationIn.get().trim();
                changed = true;
            }
            activeNow[0] |= ImGui.isItemActive();
        }

        optInputActive = activeNow[0];
        if (changed) {
            scatter.changed();
        }
    }

    private static boolean intField(
            String label,
            String id,
            ImInt value,
            int min,
            int max,
            boolean enabled,
            boolean[] activeOut,
            java.util.function.IntConsumer setter) {
        float availW = ImGui.getContentRegionAvailX();
        float inputW = 72f;
        float startX = ImGui.getCursorPosX();

        ImGui.alignTextToFramePadding();
        PanelWidgets.textColored(enabled ? PanelWidgets.COL_TEXT_SECONDARY : PanelWidgets.COL_TEXT_MUTED, label);
        ImGui.sameLine(startX + Math.max(0f, availW - inputW));

        boolean edited = false;
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
        try {
            ImGui.setNextItemWidth(inputW);
            edited = ImGui.inputInt(id, value, 0, 0) && enabled;
            activeOut[0] |= ImGui.isItemActive();
        } finally {
            ImGui.popStyleVar();
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
        if (edited) {
            int clamped = Mth.clamp(value.get(), min, max);
            value.set(clamped);
            setter.accept(clamped);
            return true;
        }
        return false;
    }

    private static String ellipsize(String text, float maxWidth) {
        if (text == null || text.isEmpty() || ImGui.calcTextSizeX(text) <= maxWidth) {
            return text == null ? "" : text;
        }
        String ellipsis = "...";
        float ellW = ImGui.calcTextSizeX(ellipsis);
        int end = text.length();
        while (end > 1 && ImGui.calcTextSizeX(text.substring(0, end)) + ellW > maxWidth) {
            end--;
        }
        return text.substring(0, end) + ellipsis;
    }
}
