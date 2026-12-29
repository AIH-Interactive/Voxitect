// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.PathPoints;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

final class RemoteScatter {
    private final List<int[]> weights = new ArrayList<>();
    private final List<int[]> variants = new ArrayList<>();
    private final int[] index = {0};
    private final int[] gap = {0};
    private final int[] percent = {0};
    private final int[] depth = {32};
    private boolean ground;
    private boolean random;
    private boolean mirrorZ;
    private int removing = -1;
    private final RemoteSettings mask = new RemoteSettings();

    void receive(RemoteEditor editor, Message response) {
        if (response.fields().containsKey("slots")) {
            int size = Integer.parseInt(response.require("slots"));
            if (size < 0 || size > 16) throw new IllegalArgumentException("散布来源数量无效");
            if (removing >= 0 && removing < weights.size() && size < weights.size()) weights.remove(removing);
            removing = -1;
            while (weights.size() > size) weights.remove(weights.size() - 1);
            while (weights.size() < size) weights.add(new int[]{1});
            clear();
        }
        if (response.fields().containsKey("layout")) {
            var points = PathPoints.decode(response.data());
            editor.tools.reset();
            editor.tools.points.addAll(points);
            for (var item : response.require("layout").split(";")) {
                if (item.isBlank()) continue;
                var parts = item.split(":");
                if (parts.length != 2) throw new IllegalArgumentException("散布清单无效");
                variants.add(new int[]{Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                        editor.tools.mirror ? 1 : 0, mirrorZ ? 1 : 0});
            }
        }
    }

    int selected(int count) {
        return variants.size() == count ? Math.min(index[0], count - 1) : -1;
    }

    void select(int candidate) {
        index[0] = candidate;
    }

    void clear() {
        variants.clear();
        index[0] = 0;
    }

    void describe(Map<String, String> fields, List<Cell> points) {
        if (variants.isEmpty()) return;
        if (variants.size() != points.size()) throw new IllegalArgumentException("位置已变化，请重新生成清单");
        fields.put("layout", "true");
        fields.put("variants", variants.stream().map(v -> v[0] + ":" + v[1] + ":" + v[2] + ":" + v[3])
                .collect(Collectors.joining(";")));
    }

    private static void slider(String label, int[] value, int max) {
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
        ImGui.sliderInt("##scatter_" + label, value, 0, max, label + " %d");
    }

    void draw(RemoteEditor editor) {
        if (ImGui.button("加入当前剪贴板")) editor.send(Message.Op.COPY, Map.of("scatter", "add"));
        if (weights.isEmpty()) return;
        ImGui.sameLine();
        if (ImGui.button("清空来源")) editor.send(Message.Op.COPY, Map.of("scatter", "clear"));
        for (int i = 0; i < weights.size(); i++) {
            ImGui.setNextItemWidth(Math.max(60f, ImGui.getContentRegionAvailX() - 52f));
            ImGui.sliderInt("##weight" + i, weights.get(i), 0, 1000, "蓝图 " + (i + 1) + " 权重 %d");
            ImGui.sameLine();
            if (ImGui.button("移除##src" + i)) {
                removing = i;
                editor.send(Message.Op.COPY, Map.of("scatter", "remove", "index", Integer.toString(i)));
            }
        }
        slider("间隔", gap, 128);
        slider("间隔比例", percent, 400);
        if (ImGui.checkbox("向下贴地探测", ground)) ground = !ground;
        if (ground) slider("探测深度", depth, 256);
        if (editor.allowed("clipboard.rotate") && ImGui.checkbox("随机旋转", random)) random = !random;
        if (editor.allowed("clipboard.flip") && ImGui.checkbox("Z 镜像", mirrorZ)) mirrorZ = !mirrorZ;
        mask.filter();
        if (EditorWidgets.actionButton("从选区生成清单", ImGui.getContentRegionAvailX(), editor.box != null && !editor.busy)) {
            var fields = new HashMap<String, String>();
            mask.describe(null, fields);
            fields.put("scatter", "generate");
            fields.put("weights", weights.stream().map(w -> Integer.toString(w[0])).collect(Collectors.joining(",")));
            fields.put("seed", Integer.toString(editor.tools.seed));
            fields.put("chance", Integer.toString(editor.tools.chance));
            fields.put("gap", Integer.toString(gap[0]));
            fields.put("percent", Integer.toString(percent[0]));
            fields.put("ground", Boolean.toString(ground));
            fields.put("depth", Integer.toString(Math.max(1, depth[0])));
            fields.put("turns", Integer.toString(random ? -1 : editor.tools.turns));
            fields.put("mirror", Boolean.toString(editor.tools.mirror));
            fields.put("mirrorZ", Boolean.toString(mirrorZ));
            editor.send(Message.Op.COPY, fields);
        }
        var points = editor.tools.points;
        if (variants.isEmpty() || points.size() != variants.size()) return;
        index[0] = Math.min(index[0], variants.size() - 1);
        slider("候选位置", index, variants.size() - 1);
        var v = variants.get(index[0]);
        EditorWidgets.textColored(EditorWidgets.COL_TEXT_PRIMARY, "蓝图 " + (v[0] + 1) + " · " + points.get(index[0]));
        if (editor.allowed("clipboard.rotate") && ImGui.button("旋转 90°")) v[1] = (v[1] + 1) % 4;
        if (editor.allowed("clipboard.flip")) {
            if (ImGui.button("镜像 X")) v[2] ^= 1;
            ImGui.sameLine();
            if (ImGui.button("镜像 Z")) v[3] ^= 1;
        }
        if (ImGui.button("移除候选")) {
            points.remove(index[0]);
            variants.remove(index[0]);
        }
    }
}
