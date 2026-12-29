// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImDrawFlags;
import java.util.ArrayList;
import java.util.List;

/** Background-draw-list overlay for ruler, scatter, path, and scene note screen labels. */
final class RemoteSceneOverlay {
    private static final float PAD_X = 6f;
    private static final float PAD_Y = 3f;
    private static final float MAX_IMG_W = 72f;
    private static final float MAX_IMG_H = 54f;
    private static final int MAX_CHARS = 32;

    private RemoteSceneOverlay() {}

    static int argbToImGui(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return EditorWidgets.rgba(r, g, b, a);
    }

    static void draw(RemoteEditor editor, ImGuiRenderer renderer) {
        List<RemoteSceneGuides.Label> labels = editor.scene.guides.labels;
        if (labels.isEmpty()) {
            return;
        }
        ImDrawList draw = ImGui.getBackgroundDrawList();
        float vpW = ImGui.getIO().getDisplaySizeX();
        float vpH = ImGui.getIO().getDisplaySizeY();
        if (vpW <= 0f || vpH <= 0f) {
            return;
        }

        List<float[]> placed = new ArrayList<>(labels.size());
        for (RemoteSceneGuides.Label label : labels) {
            String text = truncate(label.text());
            float tw = ImGui.calcTextSizeX(text);
            float th = ImGui.calcTextSizeY(text);

            ImGuiRenderer.Picture pic = null;
            float imgW = 0f;
            float imgH = 0f;
            if (!EditorWidgets.isBlank(label.image())) {
                ImGuiRenderer.Picture loaded = renderer.picture(editor.scene.pictures, label.image());
                if (loaded.id() != 0 && loaded.width() > 0 && loaded.height() > 0) {
                    pic = loaded;
                    float scale = Math.min(MAX_IMG_W / loaded.width(), MAX_IMG_H / loaded.height());
                    imgW = Math.max(12f, loaded.width() * scale);
                    imgH = Math.max(12f, loaded.height() * scale);
                }
            }

            float boxW = Math.max(tw, imgW) + PAD_X * 2f;
            float boxH = th + PAD_Y * 2f + (pic != null ? imgH + 4f : 0f);

            float bx = net.minecraft.util.Mth.clamp(label.x() - boxW * 0.5f, 4f, Math.max(4f, vpW - boxW - 4f));
            float by = net.minecraft.util.Mth.clamp(label.y() - boxH - 8f, 4f, Math.max(4f, vpH - boxH - 4f));

            // Simple neighbor avoidance: nudge vertically if overlapping an already-placed label.
            for (int attempt = 0; attempt < 6; attempt++) {
                float[] hit = findOverlap(placed, bx, by, bx + boxW, by + boxH);
                if (hit == null) {
                    break;
                }
                float down = hit[3] + 3f;
                float up = hit[1] - boxH - 3f;
                if (down + boxH <= vpH - 4f) {
                    by = down;
                } else if (up >= 4f) {
                    by = up;
                } else {
                    break;
                }
            }
            placed.add(new float[]{bx, by, bx + boxW, by + boxH});

            int accent = argbToImGui(label.argb());
            draw.addRectFilled(bx, by, bx + boxW, by + boxH, EditorWidgets.COL_POPUP_BG, 4f);
            draw.addRect(bx, by, bx + boxW, by + boxH, accent, 4f, ImDrawFlags.None, 1.2f);
            draw.addText(bx + PAD_X, by + PAD_Y, accent, text);
            if (pic != null) {
                float ix = bx + (boxW - imgW) * 0.5f;
                float iy = by + PAD_Y + th + 4f;
                draw.addImage(pic.id(), ix, iy, ix + imgW, iy + imgH);
            }
        }
    }

    private static float[] findOverlap(List<float[]> placed, float x1, float y1, float x2, float y2) {
        for (float[] r : placed) {
            if (x1 < r[2] + 2f && x2 + 2f > r[0] && y1 < r[3] + 2f && y2 + 2f > r[1]) {
                return r;
            }
        }
        return null;
    }

    private static String truncate(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        int cpCount = raw.codePointCount(0, raw.length());
        if (cpCount <= MAX_CHARS) {
            return raw;
        }
        int end = raw.offsetByCodePoints(0, MAX_CHARS - 1);
        return raw.substring(0, end) + "…";
    }
}
