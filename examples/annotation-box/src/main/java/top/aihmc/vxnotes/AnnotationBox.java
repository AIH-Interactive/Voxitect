// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.vxnotes;

import top.aihmc.voxitect.api.tool.EditorExtension;
import top.aihmc.voxitect.api.tool.SelectionSnapshot;
import top.aihmc.voxitect.api.tool.SelectionSnapshot.Bounds;
import top.aihmc.voxitect.api.tool.SelectionSnapshot.Point;
import top.aihmc.voxitect.api.tool.ToolContext;
import top.aihmc.voxitect.api.tool.ToolObject;
import top.aihmc.voxitect.api.tool.ToolObject.BlockEdit;
import top.aihmc.voxitect.api.tool.ToolPreview;
import top.aihmc.voxitect.api.tool.ToolRegistry;
import top.aihmc.voxitect.api.tool.ToolSession;
import top.aihmc.voxitect.api.tool.ToolSpec;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

final class AnnotationBox implements EditorExtension {
    static void register(ToolRegistry registry) {
        registry.register(new ToolSpec("vxnotes:box", "标注盒", "标注", 10,
                EnumSet.allOf(ToolSpec.Mode.class), Set.of("vxnotes"),
                Set.of(ToolSpec.Capability.SELECTION, ToolSpec.Capability.PREVIEW, ToolSpec.Capability.LAYERS,
                        ToolSpec.Capability.BLOCKS, ToolSpec.Capability.EXPORT)), new AnnotationBox());
    }

    @Override
    public ToolSession select(ToolContext context) {
        return new Draft();
    }

    private static void check(ToolObject box) {
        if (box.points().size() != 2) throw new IllegalArgumentException("需要两个角点");
        if (!box.properties().keySet().equals(Set.of("label", "marker"))) {
            throw new IllegalArgumentException("标注盒属性无效");
        }
        String label = box.properties().get("label");
        if (label.isBlank() || label.length() > 48 || label.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("名称须为 1～48 个可显示字符");
        }
        if (!Set.of("0", "1").contains(box.properties().get("marker"))) {
            throw new IllegalArgumentException("金块标记只能填 0 或 1");
        }
    }

    private static Point marker(ToolObject box) {
        return "1".equals(box.properties().get("marker")) ? box.points().get(0) : null;
    }

    @Override
    public List<BlockEdit> validate(ToolContext context, Optional<ToolObject> previous, ToolObject next) {
        check(next);
        previous.ifPresent(AnnotationBox::check);
        Point before = previous.map(AnnotationBox::marker).orElse(null);
        Point after = marker(next);
        if (Objects.equals(before, after)) return List.of();
        var changes = new ArrayList<BlockEdit>();
        if (before != null) changes.add(new BlockEdit(before, "minecraft:gold_block", "minecraft:air"));
        if (after != null) changes.add(new BlockEdit(after, "minecraft:air", "minecraft:gold_block"));
        return changes;
    }

    private static final class Draft implements ToolSession {
        private final List<Point> corners = new ArrayList<>(2);
        private String label = "新标注";
        private String marker = "0";

        @Override
        public void selection(SelectionSnapshot selection) {
            if (selection.kind() == SelectionSnapshot.Kind.CUBOID) corners.addAll(selection.corners());
        }

        @Override
        public List<Property> properties() {
            return List.of(new Property("label", "名称", label),
                    new Property("marker", "首角金块（0 关 / 1 开，需空气）", marker));
        }

        @Override
        public void input(String property, String value) {
            switch (property) {
                case "label" -> label = value;
                case "marker" -> marker = value;
                default -> throw new IllegalArgumentException("未知属性 " + property);
            }
        }

        @Override
        public void pick(Point block, Point face) {
            if (corners.size() == 2) corners.clear();
            corners.add(new Point(block.x() + face.x(), block.y() + face.y(), block.z() + face.z()));
        }

        @Override public void moveHandle(int index, Point point) { corners.set(index, point); }
        @Override public List<Point> points() { return List.copyOf(corners); }

        @Override
        public void preview(ToolPreview preview) {
            int color = preview.confirmed() ? 0xFF64E7A4 : 0xFFFFC459;
            preview.hint(corners.size() == 2 ? "点选角点后拖动坐标轴，单击空白处重新取点。"
                    : "在方块表面点击两次，或先用框选工具确认一个长方体。");
            for (int i = 0; i < corners.size(); i++) {
                var point = corners.get(i);
                preview.marker(point, i == 0 && marker.equals("1") ? 0xFFFFDD33 : color);
                preview.handle(i, point);
            }
            if (corners.size() != 2) return;
            var first = corners.get(0);
            var second = corners.get(1);
            preview.line(first, second, color);
            preview.box(Bounds.inclusive(first, second), color, (color & 0xffffff) | 0x24000000);
            preview.label(second, (preview.confirmed() ? "已确认 · " : "草稿 · ") + label, color);
        }

        @Override
        public Map<String, String> submit() {
            var properties = Map.of("label", label, "marker", marker);
            check(new ToolObject(corners, properties));
            return properties;
        }

        @Override
        public void load(Optional<ToolObject> value) {
            corners.clear();
            label = "新标注";
            marker = "0";
            value.ifPresent(box -> {
                check(box);
                corners.addAll(box.points());
                label = box.properties().get("label");
                marker = box.properties().get("marker");
            });
        }
    }
}
