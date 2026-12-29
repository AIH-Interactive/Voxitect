// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.type.ImString;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Tool;

import java.util.HashMap;
import java.util.Map;

/** Per-tool values only. Never send hidden values left over from another mode. */
final class RemoteSettings {
    private final Map<String, String> values = new HashMap<>();
    private final Map<String, ImString> inputs = new HashMap<>();
    private final int[] slider = new int[1];
    private final RemoteNodes nodes = new RemoteNodes();
    private int face;
    private static final String[] AXES = {"命中面", "+X", "−X", "+Y", "−Y", "+Z", "−Z"};
    private static final String[] SIDES = {"0,1,0", "1,0,0", "-1,0,0", "0,1,0", "0,-1,0", "0,0,1", "0,0,-1"};

    void clear() {
        values.clear();
        inputs.clear();
        nodes.clear();
        face = 0;
    }

    void resetPoints() {
        nodes.clear();
    }

    void hit(Cell normal) {
        if (face == 0 && normal != null) values.put("direction", normal.toString());
    }

    boolean enabled(String key) {
        return Boolean.parseBoolean(values.get(key));
    }

    void set(String key, String value) {
        values.put(key, value);
        inputs.remove(key);
    }

    private int number(String key, int defaultValue) {
        return Integer.parseInt(values.getOrDefault(key, Integer.toString(defaultValue)));
    }

    private void label(String title) {
        EditorWidgets.textColored(EditorWidgets.COL_TEXT_SECONDARY, title);
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
    }

    boolean toggle(String key, String title) {
        boolean value = enabled(key);
        if (ImGui.checkbox(title + "##ext_" + key, value)) set(key, Boolean.toString(!value));
        return enabled(key);
    }

    String text(String key, String title, String initial) {
        var input = inputs.computeIfAbsent(key, k -> new ImString(values.getOrDefault(k, initial), 512));
        label(title);
        if (ImGui.inputText("##ext_" + key, input)) values.put(key, input.get());
        return input.get();
    }

    int slide(String key, String title, int initial, int low, int high) {
        slider[0] = number(key, initial);
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
        if (ImGui.sliderInt("##ext_" + key, slider, low, high, title + " %d")) set(key, Integer.toString(slider[0]));
        return slider[0];
    }

    int choice(String key, String label, String[] labels, String[] options, int initial) {
        int index = java.util.Arrays.asList(options).indexOf(values.get(key));
        if (index < 0) index = initial;
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
        if (ImGui.beginCombo("##ext_" + key, label + " · " + labels[index])) {
            try {
                for (int i = 0; i < labels.length; i++) {
                    if (ImGui.selectable(labels[i], index == i)) {
                        index = i;
                        set(key, options[i]);
                    }
                }
            } finally {
                ImGui.endCombo();
            }
        }
        return index;
    }

    void filter() {
        if (toggle("filterEnabled", "启用复合遮罩")) {
            text("filter", "方块类型或状态", "");
            text("mask", "遮罩 · 逗号并集，! 反选", "");
            text("neighbor", "相邻方块", "");
            toggle("invertNeighbor", "排除相邻匹配");
            slide("minY", "最低 Y", -2048, -2048, 2047);
            slide("maxY", "最高 Y", 2047, -2048, 2047);
        }
    }

    void describe(RemoteTools tools, Map<String, String> fields) {
        fields.put(Tool.FEATURE, "true");
        fields.putAll(values);
        if (!enabled("filterEnabled")) {
            for (String key : new String[]{"filter", "mask", "neighbor", "invertNeighbor", "minY", "maxY"}) fields.remove(key);
        }
        if (!enabled("custom")) fields.remove("origin");
        if (tools == null) return;
        if (tools.tool == Tool.TEXT) {
            RemoteLettering.render(values.getOrDefault("text", "Voxitect"),
                    values.getOrDefault("font", top.aihmc.voxitect.EditorFont.FAMILY), number("size", 12)).describe(fields);
        }
        if (tools.tool.pathEditor()) nodes.describe(tools, fields);
    }

    private void direction() {
        int previous = face;
        face = choice("axis", "方向", AXES, AXES, 0);
        if (previous != face) values.remove("direction");
        if (face > 0) set("direction", SIDES[face]);
    }

    private void reference(RemoteEditor editor, String key, String name) {
        text(key, name + " X,Y,Z", editor.reference == null ? "0,0,0" : editor.reference.toString());
        if (editor.reference != null && ImGui.button("使用当前参考点##" + key)) set(key, editor.reference.toString());
        values.putIfAbsent(key, editor.reference == null ? "0,0,0" : editor.reference.toString());
    }

    void clipboard(RemoteEditor editor) {
        if (toggle("custom", "自定义原点")) reference(editor, "origin", "原点");
        toggle("entities", "包含普通实体");
        if (editor.allowed("biome.set") || editor.tools.tool == Tool.CUT) toggle("biomes", "包含群系");
        if (editor.tools.tool == Tool.MOVE || editor.tools.tool == Tool.CUT) text("backfill", "源区回填", "minecraft:air");
        if (editor.tools.tool != Tool.CUT && editor.allowed("clipboard.flip")) toggle("mirrorZ", "Z 镜像");
        if (ImGui.button("读取 WE 剪贴板") && !editor.busy) editor.send(Message.Op.COPY, Map.of("inspect", "true"));
    }

    private void build(RemoteEditor editor, Tool t) {
        if (t == Tool.BUILD_CYLINDER || t == Tool.ARRAY || t == Tool.STACK || t == Tool.SMEAR || t == Tool.EXTRUDE) direction();
        switch (t) {
            case BALL, DRAW, ERASE, LINE -> toggle("shell", "空心");
            case BUILD_CYLINDER -> {
                toggle("shell", "空心");
                slide("count", "高度", 2, 1, 256);
            }
            case STACK, ARRAY -> {
                slide("count", "份数", 2, 1, 256);
                if (t == Tool.ARRAY) slide("step", "步长", 1, 1, 4096);
                toggle("entities", "包含普通实体");
            }
            case HOLLOW -> slide("count", "厚度", 1, 1, 256);
            case SMEAR, EXTRUDE -> {
                slide("count", "距离", 2, 1, 256);
                if (t == Tool.EXTRUDE) {
                    slide("grow", "扩缩", 0, -8, 8);
                    if (editor.allowed("region.move")) toggle("moveFace", "移动原面");
                }
                if (!enabled("moveFace")) toggle("replaceable", "只覆盖可替换方块");
            }
            default -> { }
        }
        if (t == Tool.STACK || t == Tool.ARRAY) return;
        if (editor.allowed("clipboard.flip")) {
            toggle("symX", "X 对称");
            ImGui.sameLine();
            toggle("symY", "Y 对称");
            ImGui.sameLine();
            toggle("symZ", "Z 对称");
        }
        if (editor.allowed("clipboard.rotate")) choice("rotations", "旋转对称",
                new String[]{"无", "2 份", "4 份"}, new String[]{"1", "2", "4"}, 0);
        if (enabled("symX") || enabled("symY") || enabled("symZ") || number("rotations", 1) != 1) {
            reference(editor, "pivot", "枢轴");
        }
    }

    private void brush(Tool t) {
        if (t == Tool.FLOOD) {
            toggle("exact", "匹配精确方块状态");
            slide("limit", "连通上限", 16384, 1, 65536);
            toggle("preserve", "保留原方块属性");
            return;
        }
        slide("strength", "强度", 100, 1, 100);
        slide("softness", "软边", 0, 0, 100);
        slide("spacing", "间距", 1, 1, 64);
        if (t == Tool.BIOME) {
            text("biome", "群系 ID", "minecraft:plains");
            toggle("vertical", "垂直整列");
            return;
        }
        if (t.group == Tool.Group.BRUSH) {
            toggle("preserve", "保留原方块属性");
            if (toggle("surface", "仅作用于暴露表面")) direction();
        }
        if (t == Tool.GRADIENT) {
            choice("interpolation", "插值", new String[]{"最近", "线性", "贝塞尔"},
                    new String[]{"NEAREST", "LINEAR", "BEZIER"}, 1);
            toggle("radial", "球形渐变");
        }
        if (t == Tool.CRACK) toggle("vertical", "垂直裂纹");
        if (t == Tool.SLOPE) toggle("cone", "锥形坡");
        if (t == Tool.SCULPT || t == Tool.DISTORT) slide("height", "深度", 1, 1, 64);
        if (t == Tool.SCULPT) direction();
        if (t == Tool.SCULPT || t == Tool.ROUGH) toggle("subtract", "反向挖除");
        if (t == Tool.DISTORT) text("axes", "启用 XYZ 轴 · 1 或 0", "1,1,1");
        if (t == Tool.NOISE || t == Tool.CRACK || t == Tool.ROCK || t == Tool.DISTORT) slide("scale", "尺度", 16, 1, 1024);
        if (t == Tool.NOISE || t == Tool.CRACK || t.group == Tool.Group.TERRAIN) slide("threshold", "阈值", 50, 0, 100);
        if (t.group == Tool.Group.TERRAIN) toggle("protect", "保护原有地形");
    }

    private void path(RemoteEditor editor, Tool t) {
        var tools = editor.tools;
        if (t == Tool.ROAD || t == Tool.STRIP || t == Tool.PIPE || t == Tool.TUBE_BOX || t == Tool.PATH) {
            choice("kind", "曲线", new String[]{"贝塞尔", "Catmull–Rom", "直线插值", "整格折线", "悬链线"},
                    new String[]{"BEZIER", "CATMULL", "DDA", "BRESENHAM", "CATENARY"}, tools.freehand ? 1 : 0);
            if ("CATENARY".equals(values.get("kind"))) slide("sag", "垂度", 15, 1, 100);
            toggle("lockHeight", "锁定高度");
            slide("roll", "滚转角", 0, -1440, 1440);
            if (t == Tool.ROAD || t == Tool.STRIP) {
                if (t == Tool.ROAD) {
                    text("stripe", "路面标线", "minecraft:white_concrete");
                    if (editor.allowed("clipboard.paste")) toggle("profile", "使用 WE 剪贴板单层蓝图路面");
                }
                if (slide("depth", "向下支撑", 0, 0, 128) > 0) text("foundation", "支撑材质", "minecraft:stone");
            }
        }
        if (t == Tool.TUBE_BOX || t == Tool.PIPE || t == Tool.SUPER || t == Tool.PATH) toggle("shell", "空心");
        if (t == Tool.PATCH) slide("columns", "网格列数", 3, 2, 8);
        if (t == Tool.LATHE || t == Tool.TWIST || t == Tool.ROTATE_ARRAY) {
            int degrees = t == Tool.LATHE ? 360 : 90;
            set("degrees", Integer.toString(slide("degrees", "角度", degrees, -1440, 1440)));
        }
        if (t == Tool.ROTATE_ARRAY) slide("copies", "副本数量", 3, 1, 256);
        if (t == Tool.SUPER) slide("exponent", "曲面指数 ×10", 20, 1, 100);
        if (t == Tool.TEXT) {
            text("text", "文字", "Voxitect");
            text("font", "字体", top.aihmc.voxitect.EditorFont.FAMILY);
            slide("size", "字号", 12, 4, 128);
            slide("turns", "旋转 ×90°", 0, 0, 3);
            toggle("flat", "平铺地面");
        }
        if (t != Tool.TEXT && t != Tool.TWIST && t != Tool.ROTATE_ARRAY) toggle("closed", "闭合路径");
        if (t != Tool.TWIST) toggle("keep", "保留原方块");
        nodes.draw(tools);
    }

    void draw(RemoteEditor editor) {
        Tool t = editor.tools.tool;
        switch (t.group) {
            case DRAW -> build(editor, t);
            case BRUSH, TERRAIN -> brush(t);
            case CLIPBOARD -> clipboard(editor);
            case SELECT -> {
                if (t == Tool.WAND) {
                    toggle("exact", "匹配精确状态");
                    toggle("horizontal", "只在水平面传播");
                    slide("gap", "允许间隔", 0, 0, 3);
                    slide("limit", "连通上限", 16384, 1, 65536);
                }
            }
            case PATH -> {
                if (t.pathEditor()) path(editor, t);
                if (t == Tool.STAMP) editor.scatter.draw(editor);
            }
            default -> { }
        }
        if (t.group == Tool.Group.DRAW || t.group == Tool.Group.BRUSH || t.group == Tool.Group.TERRAIN
                || t.pathEditor() || t.group == Tool.Group.SELECT && !editor.tools.standardBox()
                && editor.allowed("analysis.distr")) filter();
    }
}
