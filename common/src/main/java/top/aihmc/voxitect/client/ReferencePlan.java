// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.ImVec2;
import java.io.IOException;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Construction.Plane;

/** Local tracing paper, anchored by image pixels and block centres on an immutable world plane. */
final class ReferencePlan {
    private final AnnotationImages images = new AnnotationImages(
            Minecraft.getInstance().gameDirectory.toPath().resolve("config/voxitect/images"));
    private List<String> files = List.of();
    private String name;
    private boolean shown, locked;
    private Plane plane = Plane.Y;
    private int layer;
    private double u, v;
    double scale = 0.1, angle;
    private double alpha = 0.48;
    private int ax, ay, bx = 100, by;
    private ImGuiRenderer.Picture picture;

    void hide() {
        shown = false;
    }

    boolean visible() {
        return shown;
    }

    void locate(Drafting design, Cell point) {
        plane = design.plane;
        layer = design.layer;
        u = plane.u(point) + 0.5;
        v = plane.v(point) + 0.5;
    }

    void calibrate(Drafting design, Cell a, Cell b) {
        double dx = bx - ax, dy = by - ay;
        var basis = design.plane;
        if (basis.layer(a) != design.layer || basis.layer(b) != design.layer) {
            throw new IllegalArgumentException("请在当前工作面取两个标定点");
        }
        double du = basis.u(b) - basis.u(a);
        double dv = basis.v(b) - basis.v(a);
        if (basis != Plane.Y) dv = -dv;
        double pixels = Math.hypot(dx, dy), blocks = Math.hypot(du, dv);
        if (pixels < 1 || blocks < 1) throw new IllegalArgumentException("图纸点和世界点均不能重合");
        double ratio = blocks / pixels;
        if (ratio < 0.0001 || ratio > 16) throw new IllegalArgumentException("标定比例超出范围");
        locate(design, a);
        scale = ratio;
        angle = Math.toDegrees(Math.atan2(dv, du) - Math.atan2(dy, dx));
        var origin = world(-ax, -ay);
        u = plane == Plane.X ? origin.z : origin.x;
        v = plane == Plane.Y ? origin.z : origin.y;
    }

    Vec3 world(double x, double y) {
        double r = Math.toRadians(angle);
        double a = u + scale * (x * Math.cos(r) - y * Math.sin(r));
        double b = v + (plane == Plane.Y ? 1 : -1) * scale * (x * Math.sin(r) + y * Math.cos(r));
        return switch (plane) {
            case Y -> new Vec3(a, layer + 0.5, b);
            case X -> new Vec3(layer + 0.5, b, a);
            case Z -> new Vec3(a, b, layer + 0.5);
        };
    }

    void select(String file, Drafting design, ImGuiRenderer renderer) {
        picture = renderer.picture(images, file);
        if (picture.id() == 0) {
            design.message = picture.error();
            shown = false;
            return;
        }
        name = file;
        var point = design.points.isEmpty() ? Drafting.cell(design.focus) : design.points.get(0);
        locate(design, point == null ? design.plane.cell(0, 0, design.layer) : point);
        design.message = "";
        shown = true;
    }

    void controls(Drafting design, ImGuiRenderer renderer) {
        ImGui.textDisabled("config/voxitect/images");
        if (ImGui.button("读取本地 PNG")) {
            try {
                files = images.list();
                renderer.retryPictures();
                design.message = files.isEmpty() ? "目录中没有 PNG 图片" : "";
            } catch (IOException e) {
                design.message = e.getMessage();
            }
        }
        if (ImGui.beginCombo("图纸", name == null ? "未选择" : name)) {
            for (String file : files) {
                if (ImGui.selectable(file, file.equals(name)) && !locked) select(file, design, renderer);
            }
            ImGui.endCombo();
        }
        if (picture == null || picture.id() == 0) return;
        ImGui.text(plane + " = " + layer + "  ·  " + picture.width() + " × " + picture.height() + " px");
        if (ImGui.checkbox("显示", shown)) {
            if (shown) hide();
            else shown = true;
        }
        ImGui.sameLine();
        if (ImGui.checkbox("锁定图纸", locked)) locked = !locked;
        alpha = DraftPanel.number("透明度", alpha, 0, 1, 0.05);
        ImGui.beginDisabled(locked);
        u = DraftPanel.number(plane == Plane.X ? "原点 Z" : "原点 X", u, -3e7, 3e7, 0.5);
        v = DraftPanel.number(plane == Plane.Y ? "原点 Z" : "原点 Y", v, -3e7, 3e7, 0.5);
        scale = DraftPanel.number("格 / 像素", scale, 0.0001, 16, 0.01);
        angle = DraftPanel.number("旋转角度", angle, -360, 360, 1);
        if (ImGui.collapsingHeader("两点标定")) {
            ImGui.textWrapped("取测量前两点，对应图片像素 A、B。左上角为原点，向右、向下为正。");
            ax = DraftPanel.integer("A · X", ax, 0, picture.width());
            ay = DraftPanel.integer("A · Y", ay, 0, picture.height());
            bx = DraftPanel.integer("B · X", bx, 0, picture.width());
            by = DraftPanel.integer("B · Y", by, 0, picture.height());
            if (ImGui.button("对齐到工作面")) {
                try {
                    if (design.points.size() < 2) throw new IllegalArgumentException("请先取两个测量点");
                    calibrate(design, design.points.get(0), design.points.get(1));
                    design.message = "已对齐";
                } catch (IllegalArgumentException invalid) {
                    design.message = invalid.getMessage();
                }
            }
        }
        ImGui.endDisabled();
    }

    void render(Matrix4f matrix, Vec3 eye, float width, float height) {
        if (!shown || picture == null || alpha <= 0 || plane == Plane.Y && !FloorSlice.visible(layer)) return;
        draw(matrix, eye, width, height, 0, 0, 1, 1, 0);
    }

    private Vector4f clip(Matrix4f matrix, Vec3 eye, float tx, float ty) {
        var p = world(tx * picture.width(), ty * picture.height()).subtract(eye);
        return matrix.transform(new Vector4f((float) p.x, (float) p.y, (float) p.z, 1));
    }

    private static ImVec2 screen(Vector4f p, float w, float h) {
        return new ImVec2((1 + p.x / p.w) * w / 2, (1 - p.y / p.w) * h / 2);
    }

    // ImDrawList interpolates UVs in screen space. Split oblique tiles when projected midpoint
    // error exceeds half a pixel. Bound the work and discard tiles crossing the camera plane.
    private void draw(Matrix4f matrix, Vec3 eye, float w, float h, float x, float y, float x1, float y1, int depth) {
        var a = clip(matrix, eye, x, y);
        var b = clip(matrix, eye, x1, y);
        var c = clip(matrix, eye, x1, y1);
        var d = clip(matrix, eye, x, y1);
        float min = Math.min(Math.min(a.w, b.w), Math.min(c.w, d.w));
        float max = Math.max(Math.max(a.w, b.w), Math.max(c.w, d.w));
        if (max <= 0.05f) return;
        float midX = (x + x1) / 2, midY = (y + y1) / 2;
        var slice = FloorSlice.current();
        boolean split = min <= 0.05f;
        if (slice != null && plane != Plane.Y) {
            double first = world(x * picture.width(), y * picture.height()).y;
            double last = world(x1 * picture.width(), y1 * picture.height()).y;
            double other = world(x1 * picture.width(), y * picture.height()).y;
            double fourth = first + last - other;
            double low = Math.min(Math.min(first, last), Math.min(other, fourth));
            double high = Math.max(Math.max(first, last), Math.max(other, fourth));
            if (!slice.intersects(low, high)) return;
            split |= low < slice.low() || high > slice.high() + 1.0;
        }
        if (!split) {
            var p = screen(a, w, h);
            var q = screen(b, w, h);
            var r = screen(c, w, h);
            var s = screen(d, w, h);
            float size = Math.max(Math.max(Math.abs(p.x - r.x), Math.abs(p.y - r.y)),
                    Math.max(Math.abs(q.x - s.x), Math.abs(q.y - s.y)));
            if (depth == 5 || size * (max - min) <= min * 2) {
                int tint = (int) Math.round(alpha * 255) << 24 | 0x00ffffff;
                ImGui.getBackgroundDrawList().addImageQuad(picture.id(), p.x, p.y, q.x, q.y, r.x, r.y, s.x, s.y,
                        x, y, x1, y, x1, y1, x, y1, tint);
                return;
            }
        }
        if (depth == 5) return;
        draw(matrix, eye, w, h, x, y, midX, midY, depth + 1);
        draw(matrix, eye, w, h, midX, y, x1, midY, depth + 1);
        draw(matrix, eye, w, h, midX, midY, x1, y1, depth + 1);
        draw(matrix, eye, w, h, x, midY, midX, y1, depth + 1);
    }
}
