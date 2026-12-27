// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** World-space geometry owned by one editor. Batch fills by depth mode and outlines by width. */
public final class WorldGuides {
    record Style(int color, float width, int fill) {
        static Style stroke(int color) {
            return stroke(color, 1);
        }

        static Style stroke(int color, float width) {
            return new Style(color, width, 0);
        }

        static Style strokeAndFill(int color, float width, int fill) {
            return new Style(color, width, fill);
        }
    }

    private record Box(AABB bounds, Style style) {}
    private record Line(Vec3 a, Vec3 b, int color) {}

    private final Matrix4f projection = new Matrix4f();
    private final List<Box> depthBoxes = new ArrayList<>();
    private final List<Box> overlays = new ArrayList<>();
    private final Map<Float, List<Line>> lines = new LinkedHashMap<>();
    private Vec3 eye = Vec3.ZERO;
    private double pixelSize;

    public static Matrix4f projection(Matrix4f result) {
        var editor = (EditorView) Minecraft.getInstance().screen;
        return result.set(editor.camera().guides.projection);
    }

    void clear() {
        depthBoxes.clear();
        overlays.clear();
        lines.values().forEach(List::clear);
    }

    void cuboid(AABB box, Style style) {
        depthBoxes.add(new Box(box, style));
    }

    void overlay(AABB box, Style style) {
        overlays.add(new Box(box, style));
    }

    void line(Vec3 a, Vec3 b, int color, float width) {
        if (a.distanceToSqr(b) > 1.0e-12) {
            lines.computeIfAbsent(width, ignored -> new ArrayList<>()).add(new Line(a, b, color));
        }
    }

    void circle(Vec3 center, double radius, Style style) {
        var previous = center.add(radius, 0, 0);
        for (int i = 1; i <= 64; i++) {
            double angle = i * Math.PI / 32;
            var next = center.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
            line(previous, next, style.color, style.width);
            previous = next;
        }
    }

    void point(Vec3 position, int color, float pixels) {
        double width = Math.max(0.0125, position.distanceTo(eye) * pixelSize * pixels);
        overlay(AABB.ofSize(position, width, width, width), new Style(0, 0, color));
    }

    public static void render(Camera camera, Matrix4f view, Matrix4f perspective) {
        var client = Minecraft.getInstance();
        if (!(client.screen instanceof EditorView editor)) return;
        var frame = editor.camera().guides;
        frame.eye = camera.getPosition();
        frame.projection.set(perspective).mul(view);
        frame.pixelSize = 2.0 / (client.getWindow().getHeight() * perspective.m11());
        var stack = RenderSystem.getModelViewStack();
        var shader = RenderSystem.getShader();
        float width = RenderSystem.getShaderLineWidth();
        stack.pushMatrix().mul(view);
        RenderSystem.applyModelViewMatrix();
        try {
            var layer = editor.layer();
            var poses = new PoseStack();
            if (layer != null) {
                var output = client.renderBuffers().bufferSource();
                layer.submit(poses, output, frame.eye);
                output.endBatch();
            }
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            RenderSystem.enableDepthTest();
            frame.draw(poses, frame.depthBoxes, false);
            RenderSystem.disableDepthTest();
            frame.draw(poses, frame.overlays, true);
        } finally {
            RenderSystem.lineWidth(width);
            RenderSystem.setShader(() -> shader);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            stack.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private void draw(PoseStack poses, List<Box> boxes, boolean overlay) {
        if (boxes.isEmpty() && (!overlay || lines.isEmpty())) return;
        var tessellator = Tesselator.getInstance();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        var fill = tessellator.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        Map<Float, List<Box>> outlines = new LinkedHashMap<>();
        for (var box : boxes) {
            var bounds = box.bounds;
            int argb = box.style.fill;
            if ((argb >>> 24) != 0) {
                LevelRenderer.addChainedFilledBoxVertices(poses, fill, bounds.minX - eye.x, bounds.minY - eye.y,
                        bounds.minZ - eye.z, bounds.maxX - eye.x, bounds.maxY - eye.y, bounds.maxZ - eye.z,
                        red(argb), green(argb), blue(argb), (argb >>> 24) / 255f);
            }
            if (box.style.width > 0) {
                outlines.computeIfAbsent(box.style.width, ignored -> new ArrayList<>()).add(box);
            }
        }
        submit(fill);
        RenderSystem.setShader(GameRenderer::getRendertypeLinesShader);
        outlines.forEach((width, group) -> {
            RenderSystem.lineWidth(width);
            var buffer = tessellator.begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
            for (var box : group) {
                int argb = box.style.color;
                LevelRenderer.renderLineBox(poses, buffer, box.bounds.move(-eye.x, -eye.y, -eye.z),
                        red(argb), green(argb), blue(argb), (argb >>> 24) / 255f);
            }
            submit(buffer);
        });
        if (!overlay) return;
        lines.forEach((width, group) -> {
            if (group.isEmpty()) return;
            RenderSystem.lineWidth(width);
            var buffer = tessellator.begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
            for (var line : group) {
                var normal = line.b.subtract(line.a).normalize();
                vertex(buffer, line.a, line.color, normal);
                vertex(buffer, line.b, line.color, normal);
            }
            submit(buffer);
        });
    }

    private void vertex(BufferBuilder buffer, Vec3 position, int color, Vec3 normal) {
        buffer.addVertex((float) (position.x - eye.x), (float) (position.y - eye.y), (float) (position.z - eye.z))
                .setColor(color).setNormal((float) normal.x, (float) normal.y, (float) normal.z);
    }

    private static void submit(BufferBuilder buffer) {
        var mesh = buffer.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    private static float red(int argb) {
        return (argb >>> 16 & 255) / 255f;
    }

    private static float green(int argb) {
        return (argb >>> 8 & 255) / 255f;
    }

    private static float blue(int argb) {
        return (argb & 255) / 255f;
    }
}
