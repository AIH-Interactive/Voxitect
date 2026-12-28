// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiMouseButton;
import imgui.flag.ImGuiStyleVar;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import top.aihmc.voxitect.protocol.Cell;

/**
 * 3D blueprint preview backed by real Minecraft resource pack block models via BlueprintMesh,
 * plus material palette using real inventory icons. Independent of WorldEdit classes.
 */
final class RemoteModelView {
    private static final int COL_CANVAS_BG = EditorWidgets.rgba(0x13, 0x15, 0x1A, 0xFF);
    private static final int COL_CANVAS_BORDER = EditorWidgets.rgba(0x32, 0x37, 0x42, 0xFF);

    private static final float DEFAULT_YAW = 35f;
    private static final float DEFAULT_PITCH = 28f;
    private static final float DEFAULT_ZOOM = 1.0f;

    private float yaw = DEFAULT_YAW;
    private float pitch = DEFAULT_PITCH;
    private float zoom = DEFAULT_ZOOM;

    private RemoteLibrary.Model cachedModel;
    private BakedModel cachedResources;
    private BlueprintMesh mesh;
    private String meshMessage = "";
    private List<MaterialCount> palette = List.of();

    private record MaterialCount(String id, int count) {}

    RemoteModelView() {}

    void resetView() {
        yaw = DEFAULT_YAW;
        pitch = DEFAULT_PITCH;
        zoom = DEFAULT_ZOOM;
    }

    void draw(RemoteLibrary.Model model, ImGuiRenderer renderer, float width, float canvasH, boolean compact) {
        syncModel(model);
        drawCanvas(renderer, width, canvasH);
        if (mesh != null && mesh.missing > 0) {
            EditorWidgets.textWrappedColored(EditorWidgets.COL_WARNING, "局部缺失: " + mesh.missing + " 格缺少静态模型");
        }
        ImGui.spacing();
        drawMeta(model, renderer, compact);
    }

    private void syncModel(RemoteLibrary.Model model) {
        Minecraft client = Minecraft.getInstance();
        BakedModel models = client.getModelManager().getMissingModel();
        if (model == cachedModel && models == cachedResources) {
            return;
        }
        cachedModel = model;
        cachedResources = models;
        mesh = null;
        meshMessage = "";

        if (model == null || model.cells().isEmpty()) {
            palette = List.of();
            meshMessage = "无模型采样数据";
            return;
        }

        Map<String, Integer> counts = new HashMap<>();
        List<BlueprintMesh.Voxel> voxels = new ArrayList<>(model.cells().size());
        for (Map.Entry<Cell, String> e : model.cells().entrySet()) {
            String state = e.getValue();
            String id = normalizeId(state);
            if ("minecraft:air".equals(id) || "minecraft:cave_air".equals(id) || "minecraft:void_air".equals(id)) {
                continue;
            }
            voxels.add(new BlueprintMesh.Voxel(e.getKey(), state));
            counts.merge(id, 1, Integer::sum);
        }

        List<MaterialCount> pal = new ArrayList<>(counts.size());
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            pal.add(new MaterialCount(e.getKey(), e.getValue()));
        }
        pal.sort(Comparator.comparingInt(MaterialCount::count).reversed().thenComparing(MaterialCount::id));
        palette = pal;

        if (voxels.isEmpty()) {
            meshMessage = "无非空气方块采样";
            return;
        }
        if (client.level == null) {
            meshMessage = "世界未就绪，暂无法构建模型";
            return;
        }
        try {
            BlueprintMesh built = new BlueprintMesh(client, voxels);
            if (built.faces.isEmpty()) {
                meshMessage = "当前资源包无可绘制的静态模型";
            } else {
                mesh = built;
            }
        } catch (IllegalArgumentException limit) {
            meshMessage = limit.getMessage() == null ? "无法构建静态模型" : limit.getMessage();
        }
    }

    private void drawCanvas(ImGuiRenderer renderer, float width, float height) {
        float w = Math.max(120f, width);
        float h = Math.max(100f, height);

        float x0 = ImGui.getCursorScreenPosX();
        float y0 = ImGui.getCursorScreenPosY();
        float x1 = x0 + w;
        float y1 = y0 + h;

        ImDrawList dl = ImGui.getWindowDrawList();
        dl.addRectFilled(x0, y0, x1, y1, COL_CANVAS_BG, 4f);
        dl.addRect(x0, y0, x1, y1, COL_CANVAS_BORDER, 4f);

        if (mesh != null) {
            ImGui.setCursorScreenPos(x0, y0);
            ImGui.image(renderer.model(mesh, yaw, pitch, zoom), w, h);
        }

        ImGui.setCursorScreenPos(x0, y0);
        ImGui.invisibleButton("##rm_model_canvas", w, h);
        boolean active = ImGui.isItemActive();
        boolean activated = ImGui.isItemActivated();
        boolean hovered = ImGui.isItemHovered();
        ImGuiIO io = ImGui.getIO();
        if (hovered && ImGui.isMouseDoubleClicked(ImGuiMouseButton.Left)) {
            resetView();
        } else if (active && !activated && !ImGui.isMouseClicked(ImGuiMouseButton.Left)) {
            float nextYaw = (yaw + io.getMouseDeltaX() * 0.65f) % 360f;
            yaw = nextYaw < 0f ? nextYaw + 360f : nextYaw;
            pitch = Mth.clamp(pitch + io.getMouseDeltaY() * 0.65f, -85f, 85f);
        }
        if (hovered && io.getMouseWheel() != 0f) {
            float factor = io.getMouseWheel() > 0f ? 1.12f : (1f / 1.12f);
            zoom = Mth.clamp(zoom * factor, 0.35f, 4.0f);
        }

        dl.pushClipRect(x0 + 1f, y0 + 1f, x1 - 1f, y1 - 1f, true);
        try {
            if (mesh == null) {
                String msg = meshMessage.isEmpty() ? "无模型采样数据" : meshMessage;
                float tw = ImGui.calcTextSizeX(msg);
                dl.addText(x0 + Math.max(8f, (w - tw) * 0.5f), y0 + h * 0.5f - 9f, EditorWidgets.COL_TEXT_MUTED, msg);
            } else {
                dl.addText(x0 + 8f, y0 + 6f, EditorWidgets.COL_TEXT_MUTED, "左键拖动旋转 · 滚轮缩放 · 双击复位");
            }
        } finally {
            dl.popClipRect();
        }
    }

    private void drawMeta(RemoteLibrary.Model model, ImGuiRenderer renderer, boolean compact) {
        if (model == null) {
            return;
        }
        EditorWidgets.keyValueRow("尺寸", model.size().replace(",", " × "), EditorWidgets.COL_TEXT_PRIMARY);
        EditorWidgets.keyValueRow("偏移 / 格式", model.offset() + " · " + model.format(), EditorWidgets.COL_TEXT_SECONDARY);

        String mainId = normalizeId(model.icon());
        BlockCatalog.Entry mainEntry = renderer.blocks.lookup(mainId);
        EditorWidgets.textColored(EditorWidgets.COL_TEXT_SECONDARY, "主材质");
        BlockPicker.inlineIcon("##rm_main_icon", mainEntry, renderer);
        if (ImGui.isItemHovered()) {
            drawMaterialTooltip(mainId, mainEntry, -1);
        }
        ImGui.sameLine(0f, 6f);
        if (mainEntry != null) {
            EditorWidgets.textColored(EditorWidgets.COL_TEXT_PRIMARY, mainEntry.name());
        } else {
            EditorWidgets.textColored(EditorWidgets.COL_WARNING, "未知材料: " + mainId);
        }

        if (!palette.isEmpty()) {
            EditorWidgets.textColored(EditorWidgets.COL_TEXT_SECONDARY, "调色板 (" + palette.size() + " 种)");
            float availW = Math.max(BlockPicker.CELL_SIZE, ImGui.getContentRegionAvailX());
            int cols = Math.max(1, (int) ((availW + 4f) / (BlockPicker.ICON_SIZE + 4f)));
            int limit = Math.min(palette.size(), compact ? cols : cols * 2);
            int unknown = 0;

            ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 4f, 4f);
            try {
                for (int i = 0; i < limit; i++) {
                    if (i % cols != 0) {
                        ImGui.sameLine(0f, 4f);
                    }
                    MaterialCount mc = palette.get(i);
                    BlockCatalog.Entry entry = renderer.blocks.lookup(mc.id());
                    if (entry == null) {
                        unknown++;
                    }
                    BlockPicker.inlineIcon("##rm_pal_" + i, entry, renderer);
                    if (ImGui.isItemHovered()) {
                        drawMaterialTooltip(mc.id(), entry, mc.count());
                    }
                }
            } finally {
                ImGui.popStyleVar();
            }
            if (unknown > 0) {
                EditorWidgets.textColored(EditorWidgets.COL_WARNING, "含 " + unknown + " 种客户端未知材料");
            }
        }
    }

    private static void drawMaterialTooltip(String id, BlockCatalog.Entry entry, int count) {
        ImGui.beginTooltip();
        try {
            if (entry != null) {
                ImGui.textUnformatted(entry.name());
                EditorWidgets.textColored(EditorWidgets.COL_ACCENT_TEXT, entry.id());
            } else {
                EditorWidgets.textColored(EditorWidgets.COL_WARNING, "客户端未知材料");
                EditorWidgets.textColored(EditorWidgets.COL_TEXT_SECONDARY, id);
            }
            if (count > 0) {
                EditorWidgets.textColored(EditorWidgets.COL_TEXT_MUTED, "采样数量: " + count);
            }
        } finally {
            ImGui.endTooltip();
        }
    }

    private static String normalizeId(String raw) {
        if (raw == null || raw.isBlank()) {
            return "minecraft:air";
        }
        int bracket = raw.indexOf('[');
        String base = (bracket < 0 ? raw : raw.substring(0, bracket)).strip();
        return base.isEmpty() ? "minecraft:air" : base;
    }
}
