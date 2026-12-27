// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiHoveredFlags;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.world.Sightline;

final class Viewport {
    private enum Drag { NONE, LOOK, PAN, TOOL }

    private Drag drag = Drag.NONE;
    private int button;
    private BlockVector3 previous;
    private double panDepth;

    static Vec3 direction(Matrix4f viewProjection, float x, float y, float width, float height) {
        Vector3f ndc = new Vector3f(2 * x / width - 1, 1 - 2 * y / height, 0.5f);
        return new Vec3(new Matrix4f(viewProjection).invert().transformProject(ndc).normalize());
    }

    static AABB bounds(BlockVector3 a, BlockVector3 b) {
        return new AABB(Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.min(a.z(), b.z()),
                Math.max(a.x(), b.x()) + 1.0, Math.max(a.y(), b.y()) + 1.0, Math.max(a.z(), b.z()) + 1.0);
    }

    private static Vec3 ray(Minecraft client, ImGuiIO io, float x, float y) {
        var camera = client.gameRenderer.getMainCamera();
        return direction(camera.getViewRotationProjectionMatrix(new Matrix4f()), x, y,
                io.getDisplaySizeX(), io.getDisplaySizeY());
    }

    private static Vec3 pick(Minecraft client, EditorState editor, Vec3 ray) {
        Vec3 origin = client.gameRenderer.getMainCamera().position();
        var hit = client.level.clip(new ClipContext(origin, origin.add(ray.scale(256)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, client.player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            BlockPos p = hit.getBlockPos();
            editor.hover = BlockVector3.at(p.getX(), p.getY(), p.getZ());
            var face = hit.getDirection();
            editor.face = BlockVector3.at(face.getStepX(), face.getStepY(), face.getStepZ());
            return hit.getLocation();
        }
        return origin.add(ray.scale(12));
    }

    private Vec3 projected(Vec3 ray, Vec3 normal) {
        return ray.scale(panDepth / Math.max(0.01, ray.dot(normal)));
    }

    void frame(Minecraft client, EditorState editor, ImGuiIO io) {
        boolean overUi = ImGui.isWindowHovered(ImGuiHoveredFlags.AnyWindow) || ImGui.isAnyItemActive()
                || io.getWantCaptureMouse();
        boolean active = client.isWindowActive() && client.player != null && client.level != null;
        float x = io.getMousePosX();
        float y = io.getMousePosY();
        boolean inside = x >= 0 && y >= 0 && x < io.getDisplaySizeX() && y < io.getDisplaySizeY();
        editor.hover = null;
        if (!active || drag != Drag.NONE && !ImGui.isMouseDown(button)) {
            if (active && drag == Drag.TOOL && previous != null) {
                editor.releasePoint();
            }
            drag = Drag.NONE;
            previous = null;
        }
        if (!active) {
            editor.gizmo.cancel();
        }
        boolean captured = editor.gizmo.update(client.gameRenderer.getMainCamera(), io.getDisplaySizeX(),
                io.getDisplaySizeY(), new Gizmo.Point(x, y), active && inside && !overUi && drag == Drag.NONE,
                ImGui.isMouseClicked(0), ImGui.isMouseDown(0));
        if (active && inside && !overUi && !captured) {
            Vec3 ray = ray(client, io, x, y);
            editor.focus = pick(client, editor, ray);
            if (drag == Drag.NONE && io.getMouseWheel() != 0) {
                editor.camera.zoom(editor.focus, io.getMouseWheel());
            }
            if (drag == Drag.NONE && (ImGui.isMouseClicked(0) || ImGui.isMouseClicked(1) || ImGui.isMouseClicked(2))) {
                button = ImGui.isMouseClicked(2) ? 2 : ImGui.isMouseClicked(1) ? 1 : 0;
                var origin = client.gameRenderer.getMainCamera().position();
                if (button == 0 && editor.tool == EditorState.Tool.SCATTER
                        && editor.scatter.pick(origin, editor.hover == null ? origin.add(ray.scale(256)) : editor.focus)) {
                    drag = Drag.NONE;
                } else if (button == 2 || button == 0 && editor.tool == EditorState.Tool.HAND) {
                    drag = Drag.PAN;
                    Vec3 forward = ray(client, io, io.getDisplaySizeX() / 2, io.getDisplaySizeY() / 2);
                    panDepth = editor.focus.subtract(client.gameRenderer.getMainCamera().position()).dot(forward);
                } else {
                    drag = button == 1 ? Drag.LOOK : Drag.TOOL;
                }
            }
            if (drag == Drag.TOOL && editor.tool == EditorState.Tool.SHAPE && editor.shape.sightLasso()
                    && !editor.busy()) {
                if (previous == null && editor.hover != null) {
                    var eye = client.gameRenderer.getMainCamera().position();
                    editor.shape.view = new Sightline.View(eye.x, eye.y, eye.z, editor.face);
                } else if (previous != null && editor.shape.view != null && !editor.shape.points.isEmpty()) {
                    editor.hover = editor.shape.view.project(editor.shape.points.getFirst(), ray);
                }
            }
            if (drag == Drag.PAN && !ImGui.isMouseClicked(button)) {
                Vec3 forward = ray(client, io, io.getDisplaySizeX() / 2, io.getDisplaySizeY() / 2);
                Vec3 last = ray(client, io, x - io.getMouseDeltaX(), y - io.getMouseDeltaY());
                editor.camera.pan(projected(last, forward).subtract(projected(ray, forward)));
            }
        }
        if (drag == Drag.LOOK && active && !ImGui.isMouseClicked(button)) {
            editor.camera.look(io.getMouseDeltaX(), io.getMouseDeltaY());
        } else if (drag == Drag.TOOL && editor.hover != null && !editor.hover.equals(previous)) {
            editor.point(editor.hover, previous == null);
            previous = editor.hover;
        }
        editor.guides.frame(client.gameRenderer.getMainCamera(), editor, io.getDisplaySizeX(), io.getDisplaySizeY());
        if (editor.showGuides) {
            drawGuides(client, editor);
        }
    }

    private static Vec3 center(BlockVector3 p) {
        return new Vec3(p.x() + 0.5, p.y() + 0.5, p.z() + 0.5);
    }

    private static Vec3 vertex(com.sk89q.worldedit.math.Vector3 point) {
        return new Vec3(point.x() + 0.5, point.y() + 0.5, point.z() + 0.5);
    }

    private static void pathGuides(PathDraft path) {
        Vec3 previous = null;
        for (int i = 0; i < path.nodes.size(); i++) {
            var point = center(path.nodes.get(i).position());
            if (previous != null) {
                Gizmos.line(previous, point, 0xB0FFD78A, 1).setAlwaysOnTop();
            }
            boolean active = i == path.active;
            Gizmos.point(point, active ? 0xFFFFFFFF : 0xFFFFD78A, active ? 9 : 6).setAlwaysOnTop();
            previous = point;
        }
        if (path.guide.isEmpty()) {
            return;
        }
        var last = path.guide.getFirst();
        int step = Math.max(1, path.guide.size() / 384);
        for (int i = 1; i < path.guide.size(); i += step) {
            var next = path.guide.get(Math.min(i + step - 1, path.guide.size() - 1));
            Gizmos.line(vertex(last.center()), vertex(next.center()), 0xFFFDE68A, 2).setAlwaysOnTop();
            for (int sign = -1; sign <= 1; sign += 2) {
                var from = last.center().add(last.frame().side().multiply(sign * (last.radius() + 0.5)));
                var to = next.center().add(next.frame().side().multiply(sign * (next.radius() + 0.5)));
                Gizmos.line(vertex(from), vertex(to), 0xDD67E8F9, 1.5f).setAlwaysOnTop();
            }
            last = next;
        }
    }

    private static void scatterGuides(ScatterDraft draft) {
        for (int i = 0; i < draft.stamps.size(); i++) {
            var stamp = draft.stamps.get(i);
            var box = stamp.bounds();
            boolean active = i == draft.active;
            int color = active ? 0xFFFFD78A : 0xFF67E8F9;
            Gizmos.cuboid(bounds(box.min(), box.max()).inflate(0.008), GizmoStyle.stroke(color, active ? 2 : 1));
        }
    }

    private static void drawGuides(Minecraft client, EditorState editor) {
        if (editor.hover != null) {
            Gizmos.cuboid(bounds(editor.hover, editor.hover).inflate(.003), GizmoStyle.stroke(0xFFFFFFFF, 1.5f));
        }
        var result = editor.shape.pending;
        var cells = result != null ? result.cells() : editor.frameDraft != null || editor.selection == null
                ? null : editor.selection.cells();
        var box = result != null ? result.cells().bounds() : editor.frame();
        if (cells != null) {
            int shown = 0;
            for (var p : cells.members()) {
                if (shown++ >= 2048) {
                    break;
                }
                boolean air = result != null ? result.sampledAir().contains(p)
                        : client.level.getBlockState(new BlockPos(p.x(), p.y(), p.z())).isAir();
                int color = air ? 0xFFA78BFA : 0xFF38BDF8;
                Gizmos.cuboid(bounds(p, p).inflate(.002),
                        GizmoStyle.strokeAndFill(color, 1, color & 0x20FFFFFF)).setAlwaysOnTop();
            }
        }
        if ((editor.tool == EditorState.Tool.BRUSH || editor.tool == EditorState.Tool.EXPRESSION) && editor.hover != null) {
            boolean formula = editor.tool == EditorState.Tool.EXPRESSION;
            var origin = center(editor.hover).add(editor.face.x() * 0.51, editor.face.y() * 0.51,
                    editor.face.z() * 0.51);
            float radius = (formula ? editor.advanced.radius : editor.brush.radius) + 0.5f;
            if (!formula && editor.brush.mode.terrain() || editor.face.y() != 0) {
                Gizmos.circle(origin, radius, GizmoStyle.stroke(0xFFFFD78A, 2)).setAlwaysOnTop();
            } else {
                // The circle primitive only draws on XZ. Keep wall guides in the hit face.
                Vec3 axis = editor.face.x() != 0 ? new Vec3(0, 0, radius) : new Vec3(radius, 0, 0);
                Vec3 last = origin.add(axis);
                for (int i = 1; i <= 32; i++) {
                    double angle = i * Math.PI / 16;
                    Vec3 next = origin.add(axis.scale(Math.cos(angle))).add(0, radius * Math.sin(angle), 0);
                    Gizmos.line(last, next, 0xFFFFD78A, 2).setAlwaysOnTop();
                    last = next;
                }
            }
        }
        if (editor.tool == EditorState.Tool.PATH) {
            pathGuides(editor.path);
        } else if (editor.tool == EditorState.Tool.SCATTER) {
            scatterGuides(editor.scatter);
        }
        var stroke = switch (editor.tool) {
            case SHAPE -> editor.shape.points;
            case BUILD -> editor.build.positions();
            case BRUSH -> editor.brush.points;
            case SCATTER -> editor.scatter.stroke;
            case EXPRESSION, FLUID -> editor.advanced.points;
            default -> java.util.List.<BlockVector3>of();
        };
        if (editor.preview == null) {
            BlockVector3 last = null;
            for (var p : stroke) {
                if (last != null) {
                    Gizmos.line(center(last), center(p), 0xFFFFD78A, 2).setAlwaysOnTop();
                }
                Gizmos.point(center(p), 0xFFFFD78A, 6).setAlwaysOnTop();
                last = p;
            }
        }
        if (box != null) {
            int color = editor.frameDraft != null ? 0xFFF59E0B : 0xFF38BDF8;
            Gizmos.cuboid(bounds(box.first(), box.second()).inflate(.006),
                    GizmoStyle.strokeAndFill(color, 2, cells == null ? 0x1038BDF8 : 0)).setAlwaysOnTop();
            if (cells == null && (editor.frameDraft != null || editor.selection.cuboid())) {
                endpoint(box.first(), 0xFF34D399);
                endpoint(box.second(), 0xFFF59E0B);
            }
        } else if (editor.selection != null && editor.selection.partial() != null) {
            endpoint(editor.selection.partial(), 0xFF34D399);
        }
        var landing = editor.clip.bounds();
        if (landing != null) {
            Gizmos.cuboid(bounds(landing.first(), landing.second()).inflate(.007),
                    GizmoStyle.stroke(0xFF34D399, 2)).setAlwaysOnTop();
            endpoint(editor.clip.landing, 0xFFFFD78A);
        }
        var building = editor.file.bounds();
        if (building != null) {
            Gizmos.cuboid(bounds(building.min(), building.max()).inflate(.006),
                    GizmoStyle.stroke(editor.preview == null ? 0xFFF59E0B : 0xFF34D399, 2));
            endpoint(editor.file.location(), 0xFFFFD78A);
        }
        if (editor.preview != null && !editor.conflicts.truncated()) {
            for (var origin : editor.preview.biomeCells()) {
                Gizmos.cuboid(bounds(origin, origin.add(3, 3, 3)).inflate(.003),
                        GizmoStyle.strokeAndFill(0xFF2DD4BF, 1.5f, 0x302DD4BF)).setAlwaysOnTop();
            }
            boolean scatterModels = editor.tool == EditorState.Tool.SCATTER && editor.candidates.covers(editor.preview);
            var hidden = java.util.Set.copyOf(editor.conflicts.points());
            for (var sample : editor.preview.samples()) {
                var pos = sample.point();
                if (!hidden.isEmpty() && hidden.contains(new Cell(pos.x(), pos.y(), pos.z()))) continue;
                if (editor.tool == EditorState.Tool.FLUID) {
                    SceneGuides.liquid(sample);
                    continue;
                }
                boolean clearing = sample.state().equals("minecraft:air");
                if (hidden.isEmpty() && (building != null || scatterModels) && !clearing) {
                    continue;
                }
                var style = clearing ? GizmoStyle.strokeAndFill(0xFFFB7185, 1, 0x3FFB7185)
                        : GizmoStyle.stroke(0x8C34D399, 1);
                Gizmos.cuboid(bounds(sample.point(), sample.point()).inflate(.003), style).setAlwaysOnTop();
            }
        }
        if (editor.draft != null) {
            Gizmos.cuboid(bounds(editor.draft, editor.draft).inflate(.005),
                    GizmoStyle.strokeAndFill(0xFF38BDF8, 2.5f, 0x3038BDF8)).setAlwaysOnTop();
        }
        if (editor.anchor != null) {
            Gizmos.cuboid(bounds(editor.anchor, editor.anchor).inflate(.004),
                    GizmoStyle.stroke(0xFFF59E0B)).setAlwaysOnTop();
        }
        ConflictGuides.draw(editor.conflicts);
    }

    private static void endpoint(BlockVector3 point, int color) {
        Gizmos.cuboid(bounds(point, point).inflate(.009), GizmoStyle.stroke(color, 2.5f)).setAlwaysOnTop();
    }
}
