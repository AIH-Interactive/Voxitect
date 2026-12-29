// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.type.ImString;
import top.aihmc.voxitect.protocol.Cell;

import java.util.HashMap;
import java.util.Map;

final class RemoteNodes {
    private static final class Node {
        final int[] radius;
        final int[] roll;
        final ImString material = new ImString(256);
        Node(int size) {
            radius = new int[]{size};
            roll = new int[]{0};
        }
    }

    private final Map<Integer, Node> changes = new HashMap<>();
    private final int[] active = {0};
    private final ImString position = new ImString(64);
    private int last = -1;

    int selected(int count) {
        return Math.min(active[0], count - 1);
    }

    void select(int index) {
        active[0] = index;
        last = -1;
    }

    void clear() {
        changes.clear();
        last = -1;
        active[0] = 0;
    }

    void describe(RemoteTools tools, Map<String, String> fields) {
        fields.putIfAbsent("kind", tools.freehand ? "CATMULL" : "BEZIER");
        var rows = new StringBuilder();
        changes.forEach((index, node) -> {
            if (index < tools.points.size()) {
                rows.append(index).append(':').append(node.radius[0]).append(':').append(node.roll[0])
                        .append(':').append(node.material.get()).append('\n');
            }
        });
        if (!rows.isEmpty()) fields.put("nodes", rows.toString());
    }

    void draw(RemoteTools tools) {
        if (tools.points.isEmpty()) return;
        active[0] = Math.min(active[0], tools.points.size() - 1);
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
        ImGui.sliderInt("##node", active, 0, tools.points.size() - 1, "控制点 #%d");
        int index = active[0];
        var current = tools.points.get(index);
        if (index != last || !ImGui.isAnyItemActive()) position.set(current.toString());
        last = index;
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
        if (ImGui.inputText("##node_position", position)) {
            try {
                tools.points.set(index, Cell.parse(position.get()));
            } catch (IllegalArgumentException incomplete) {
                EditorWidgets.textColored(EditorWidgets.COL_WARNING, "请输入完整 X,Y,Z");
            }
        }
        var node = changes.getOrDefault(index, new Node(tools.radius));
        boolean changed = false;
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
        changed |= ImGui.sliderInt("##node_radius", node.radius, 0, 32, "本点半径 %d");
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
        changed |= ImGui.sliderInt("##node_roll", node.roll, -1440, 1440, "本点滚转 %d°");
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
        changed |= ImGui.inputTextWithHint("##node_material", "本点材质覆盖", node.material);
        if (changed) changes.put(index, node);
        if (ImGui.button("恢复默认##node")) changes.remove(index);
        ImGui.sameLine();
        if (ImGui.button("插入##node") && tools.points.size() < 1024) {
            var end = tools.points.get(Math.min(index + 1, tools.points.size() - 1));
            for (int i = tools.points.size() - 1; i > index; i--) {
                if (changes.containsKey(i)) changes.put(i + 1, changes.remove(i));
            }
            tools.points.add(index + 1, new Cell((current.x() + end.x()) / 2, (current.y() + end.y()) / 2,
                    (current.z() + end.z()) / 2));
            active[0]++;
        }
        ImGui.sameLine();
        if (ImGui.button("删除##node")) {
            tools.points.remove(index);
            changes.remove(index);
            for (int i = index + 1; i <= tools.points.size(); i++) {
                if (changes.containsKey(i)) changes.put(i - 1, changes.remove(i));
            }
            last = -1;
        }
    }
}
