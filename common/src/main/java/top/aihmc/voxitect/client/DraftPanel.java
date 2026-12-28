// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.client.EditorKeybindings.Action;
import imgui.ImGui;
import imgui.ImVec2;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import imgui.type.ImDouble;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Construction;
import top.aihmc.voxitect.protocol.Construction.Cap;
import top.aihmc.voxitect.protocol.Construction.Plane;

final class DraftPanel {
    private final ReferencePlan plan = new ReferencePlan();
    private final ImString material = new ImString(256);
    private final BlockPicker picker = new BlockPicker();
    private final ImBoolean open = new ImBoolean(true);
    private boolean initialized;
    private static final String[] AXES = {"X · 立面 ZY", "Y · 平面 XZ", "Z · 立面 XY"};
    private static final String[] CAPS = {"平端", "方端", "圆端"};
    private static final String[] ALIGN = {"左侧", "居中", "右侧"};

    static int integer(String label, int value, int min, int max) {
        var number = new ImInt(value);
        if (ImGui.inputInt(label, number)) return Math.max(min, Math.min(max, number.get()));
        return value;
    }

    static double number(String label, double value, double min, double max, double step) {
        var number = new ImDouble(value);
        if (ImGui.inputDouble(label, number, step, step * 10, "%.4f") && Double.isFinite(number.get())) {
            return Math.max(min, Math.min(max, number.get()));
        }
        return value;
    }

    private static int choice(String label, int value, String[] names) {
        var selected = new ImInt(value);
        return ImGui.combo(label, selected, names) ? selected.get() : value;
    }

    void preview(Drafting design, BiConsumer<Construction, String> submit) {
        if (design.mode == Drafting.Mode.MEASURE) return;
        try {
            String id = material.get().trim();
            if (id.isEmpty()) throw new IllegalArgumentException("请选择建筑材料");
            design.message = "";
            submit.accept(design.shape(), id);
        } catch (IllegalArgumentException invalid) {
            design.message = invalid.getMessage();
        }
    }

    void draw(EditorCamera camera, Cell.Bounds box, ImGuiRenderer renderer, boolean pending,
              boolean wall, boolean prism, Set<String> catalog, String initial,
              BiConsumer<Construction, String> submit, boolean preview, int conflicts) {
        Drafting design = camera.design;
        var io = ImGui.getIO();
        float w = io.getDisplaySizeX(), h = io.getDisplaySizeY();
        if (!initialized) {
            material.set(initial == null ? "minecraft:stone" : initial);
            initialized = true;
        }
        if (design.mode == Drafting.Mode.WALL && !wall || design.mode == Drafting.Mode.PRISM && !prism) {
            design.begin(Drafting.Mode.NONE);
        }
        if (!design.open && !design.drawing() && !design.locked && design.slice == null && !plan.visible()) return;
        var client = Minecraft.getInstance();
        if (client.level == null) return;
        var matrix = ViewRay.matrix(client);
        Vec3 eye = ViewRay.eye(client);
        plan.render(matrix, eye, w, h);
        guides(design, matrix, eye, w, h);
        if (design.slice != null || design.locked || design.drawing()) {
            String mode = switch (design.mode) {
                case WALL -> "墙体";
                case PRISM -> "拉伸";
                case MEASURE -> "测量";
                default -> "建筑";
            };
            String label = mode + " · " + Action.DESIGN.key() + (design.locked ? "   " + design.plane + " = " + design.layer : "")
                    + (design.slice == null ? "" : "   切片 " + design.slice.low() + " … " + design.slice.high());
            badge(w * 0.5f, 74, label, 0xffffdf83);
            if (FloorSlice.outside(box) || design.slice != null && (preview || conflicts > 0)) {
                badge(w * 0.5f, 96, "切片仅影响显示 · 确认将处理完整范围  冲突 " + conflicts, 0xff83baff);
            } else if (!design.miss.isEmpty() && design.locked) {
                badge(w * 0.5f, 96, design.miss, 0xff83baff);
            }
        }
        if (!design.open) return;
        float width = Math.max(212, Math.min(300, w * 0.37f));
        float top = h < 400 ? 52 : 66;
        ImGui.setNextWindowPos(w - width - 4, top, ImGuiCond.Appearing);
        ImGui.setNextWindowSize(width, Math.max(150, h - top - 30), ImGuiCond.Appearing);
        ImGui.setNextWindowSizeConstraints(208, 150, Math.max(208, w), Math.max(150, h));
        open.set(true);
        EditorWidgets.pushBaseTheme(true);
        boolean body = ImGui.begin("建筑设计  ·  " + Action.DESIGN.key() + "###voxitectDesign", open,
                ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoCollapse);
        try {
            if (body) {
                ImGui.pushItemWidth(Math.max(104, ImGui.getContentRegionAvailX() - 85));
                if (ImGui.beginTabBar("##designTabs")) {
                    if (ImGui.beginTabItem("视口")) {
                        navigation(camera, box);
                        ImGui.endTabItem();
                    }
                    if (ImGui.beginTabItem("工作面")) {
                        workplane(camera);
                        ImGui.endTabItem();
                    }
                    if (ImGui.beginTabItem("绘制")) {
                        drawing(design, renderer, catalog, pending, wall, prism, submit);
                        ImGui.endTabItem();
                    }
                    if (ImGui.beginTabItem("图纸")) {
                        plan.controls(design, renderer);
                        ImGui.endTabItem();
                    }
                    ImGui.endTabBar();
                }
                if (!design.message.isEmpty()) ImGui.textWrapped(design.message);
                if (box != null) {
                    ImGui.separator();
                    dimensions("选框", box);
                }
                ImGui.popItemWidth();
            }
        } finally {
            ImGui.end();
            EditorWidgets.popBaseTheme();
            design.open = open.get();
        }
    }

    private static void navigation(EditorCamera camera, Cell.Bounds box) {
        if (ImGui.checkbox("正交投影", camera.orthographic)) camera.projection(!camera.orthographic, box);
        ImGui.sameLine();
        if (ImGui.checkbox("轨道", camera.orbit)) {
            if (camera.orbit) camera.orbit = false;
            else camera.orbitAround(box);
        }
        ViewCube.draw(camera, box);
        if (ImGui.button("聚焦选区")) camera.focus(box);
        ImGui.sameLine();
        if (ImGui.button("自由相机")) camera.restoreFree();
        if (ImGui.button("玩家视角 · " + Action.RESET_CAMERA.key())) camera.reset();
        ImGui.textWrapped("前视朝北。右键旋转，中键平移，滚轮按指针缩放。");
        if (camera.orthographic) ImGui.text(String.format(Locale.ROOT, "视高 %.2f 格", camera.span));
    }

    private static void workplane(EditorCamera camera) {
        Drafting d = camera.design;
        if (ImGui.checkbox("锁定工作面", d.locked)) d.locked = !d.locked;
        d.plane = Plane.values()[choice("法轴", d.plane.ordinal(), AXES)];
        int limit = d.plane == Plane.Y ? 65535 : 29999999;
        d.layer = integer("层号", d.layer, -limit, limit);
        if (ImGui.checkbox("朝负轴拉伸", d.reverse)) d.reverse = !d.reverse;
        if (ImGui.button("取最近落点")) {
            var point = Drafting.cell(d.focus);
            if (point != null) d.layer = d.plane.layer(point);
        }
        if (!d.points.isEmpty()) {
            if (ImGui.button("将轮廓移至此层")) {
                d.moveToLayer();
            }
        }
        ImGui.textWrapped("锁定落点中心。三维笔刷、道路和蓝图仍有厚度。");
        ImGui.separator();
        ImGui.text("楼层切片 · 只影响显示");
        d.low = integer("最低 Y", d.low, -65536, 65535);
        d.high = integer("最高 Y", d.high, -65536, 65535);
        if (ImGui.button("单层")) {
            if (d.plane == Plane.Y) d.low = d.layer;
            d.high = d.low;
            camera.slice(new FloorSlice(d.low, d.low));
        }
        ImGui.sameLine();
        if (ImGui.button("应用范围")) {
            if (d.low > d.high) d.message = "最低层不能高于最高层";
            else camera.slice(new FloorSlice(d.low, d.high));
        }
        ImGui.sameLine();
        if (ImGui.button("全部")) camera.slice(null);
        if (d.slice != null) ImGui.text("可见 Y = " + d.slice.low() + " … " + d.slice.high());
    }

    private void drawing(Drafting d, ImGuiRenderer renderer, Set<String> catalog, boolean pending,
                         boolean wall, boolean prism, BiConsumer<Construction, String> submit) {
        ImGui.beginDisabled(pending);
        if (ImGui.button("测量")) d.begin(Drafting.Mode.MEASURE);
        if (wall) {
            ImGui.sameLine();
            if (ImGui.button("墙体")) d.begin(Drafting.Mode.WALL);
        }
        if (prism) {
            ImGui.sameLine();
            if (ImGui.button("拉伸")) d.begin(Drafting.Mode.PRISM);
        }
        ImGui.sameLine();
        if (ImGui.button("停笔")) d.begin(Drafting.Mode.NONE);
        if (d.drawing()) {
            ImGui.text("左键取点  ·  " + d.points.size() + " 点");
            if (ImGui.button("退一点")) d.step(false);
            ImGui.sameLine();
            if (ImGui.button("重做")) d.step(true);
            ImGui.sameLine();
            if (ImGui.button("清空")) d.clear();
        }
        if (d.mode == Drafting.Mode.WALL || d.mode == Drafting.Mode.PRISM) {
            d.layer = integer("基准 " + d.plane, d.layer, -65535, 65535);
            d.height = integer("高度", d.height, 1, 256);
            if (ImGui.checkbox("反向", d.reverse)) d.reverse = !d.reverse;
            if (d.mode == Drafting.Mode.WALL) {
                ImGui.sameLine();
                if (ImGui.checkbox("闭合", d.closed)) {
                    d.closed = !d.closed;
                    if (d.closed) d.bezier = false;
                }
                if (!d.closed) {
                    ImGui.sameLine();
                    if (ImGui.checkbox("贝塞尔", d.bezier)) d.bezier = !d.bezier;
                }
                d.thickness = integer("墙厚", d.thickness, 1, 64);
                d.alignment = choice("对齐", d.alignment + 1, ALIGN) - 1;
                if (!d.closed) d.cap = Cap.values()[choice("端帽", d.cap.ordinal(), CAPS)];
            }
            picker.field("材料", "designMaterial", "方块 ID", material, renderer, !pending, true, catalog);
            if (ImGui.button("生成预览 · Enter")) preview(d, submit);
            if (ImGui.button("计算占地")) {
                try {
                    var shape = d.shape();
                    d.message = "占地 " + shape.blocks().size() / Math.abs(shape.height()) + " 格，实际写入以预览为准";
                } catch (IllegalArgumentException e) {
                    d.message = e.getMessage();
                }
            }
        }
        ImGui.endDisabled();
        if (pending) ImGui.textWrapped("请先确认或取消已有草稿。");
        if (!d.points.isEmpty()) {
            dimensions("轮廓", d.bounds());
            ImGui.text(String.format(Locale.ROOT, "折线 %.2f 格", d.length(false)));
            if (d.points.size() >= 3) {
                ImGui.text(String.format(Locale.ROOT, "闭合周长 %.2f 格", d.length(true)));
                ImGui.text(String.format(Locale.ROOT, "格心投影面积 %.2f 平方格", d.area()));
            }
        }
    }

    private static void dimensions(String label, Cell.Bounds box) {
        ImGui.text(label + " X " + box.width() + " × Z " + box.length() + " × Y " + box.height());
        ImGui.textDisabled("外框占地 " + (long) box.width() * box.length() + " 格");
    }

    private static void badge(float x, float y, String label, int color) {
        var draw = ImGui.getBackgroundDrawList();
        float half = ImGui.calcTextSizeX(label) / 2;
        float h = ImGui.getFontSize();
        draw.addRectFilled(x - half - 5, y - 2, x + half + 5, y + h + 2, 0xe52a211a, 3);
        draw.addText(x - half, y, color, label);
    }

    private static ImVec2 project(Cell cell, Matrix4f matrix, Vec3 eye, float w, float h) {
        if (cell == null || !FloorSlice.visible(cell.y())) return null;
        Vec3 offset = Drafting.center(cell).subtract(eye);
        var p = matrix.transform(new Vector4f((float) offset.x, (float) offset.y, (float) offset.z, 1));
        return GizmoProjection.outside(matrix, p) ? null
                : new ImVec2((1 + p.x / p.w) * w / 2, (1 - p.y / p.w) * h / 2);
    }

    private static void guides(Drafting d, Matrix4f matrix, Vec3 eye, float w, float h) {
        if (!d.drawing()) return;
        var draw = ImGui.getBackgroundDrawList();
        ImVec2 previous = null;
        Cell last = null;
        for (int i = 0; i < d.points.size(); i++) {
            Cell cell = d.points.get(i);
            ImVec2 p = project(cell, matrix, eye, w, h);
            if (p != null) {
                if (previous != null) {
                    draw.addLine(previous.x, previous.y, p.x, p.y, 0xff79e5ff, 2);
                    if (i <= 48) {
                        double length = Drafting.center(last).distanceTo(Drafting.center(cell));
                        badge((previous.x + p.x) / 2, (previous.y + p.y) / 2,
                                String.format(Locale.ROOT, "%.2f", length), 0xffffffff);
                    }
                }
                draw.addCircleFilled(p.x, p.y, 4, 0xff79e5ff);
            }
            last = cell;
            previous = p;
        }
        if (d.points.size() > 2 && previous != null && (d.mode == Drafting.Mode.PRISM || d.closed)) {
            var first = project(d.points.get(0), matrix, eye, w, h);
            if (first != null) draw.addLine(previous.x, previous.y, first.x, first.y, 0xff79e5ff, 2);
        }
        var point = Drafting.cell(d.focus);
        var cursor = project(point, matrix, eye, w, h);
        if (cursor != null && d.miss.isEmpty()) {
            if (previous != null) draw.addLine(previous.x, previous.y, cursor.x, cursor.y, 0x9affdf83, 1);
            badge(cursor.x, cursor.y + 14, point.toString(), 0xffffdf83);
        }
    }
}
