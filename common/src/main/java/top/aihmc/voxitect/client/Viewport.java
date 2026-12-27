// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiHoveredFlags;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import top.aihmc.voxitect.protocol.Construction.Plane;
import top.aihmc.voxitect.world.BuildOps;
import top.aihmc.voxitect.world.ShapeOps;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.world.Sightline;

final class Viewport {
    private enum Drag { NONE, LOOK, PAN, TOOL }

    private Drag drag = Drag.NONE;
    private int button;
    private BlockVector3 previous;
    private double panDepth;

    static Vec3 direction(Matrix4f viewProjection, float x, float y, float width, float height) {
        return ViewRay.from(viewProjection, Vec3.ZERO, x, y, width, height).direction();
    }

    static AABB bounds(BlockVector3 a, BlockVector3 b) {
        return new AABB(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()) + 1.0, Math.max(a.getY(), b.getY()) + 1.0, Math.max(a.getZ(), b.getZ()) + 1.0);
    }

    private static Vec3 pick(Minecraft client, EditorState editor, ViewRay sight) {
        var design = editor.camera.design;
        boolean shape = editor.tool == EditorState.Tool.SHAPE;
        boolean real = !design.drawing() && (shape && editor.shape.mode == ShapeOps.Mode.WAND
                || editor.tool == EditorState.Tool.BUILD && (editor.build.mode == BuildOps.Mode.EXTRUDE
                || editor.build.mode == BuildOps.Mode.CONNECTED_ERASE));
        var hit = sight.pick(client, design, real);
        if (hit == null) return sight.origin().add(sight.direction().scale(12));
        if (!design.drawing() && shape && hit.planar() && design.plane != Plane.Y
                && (editor.shape.mode == ShapeOps.Mode.LASSO || editor.shape.mode == ShapeOps.Mode.POLYGON)) {
            design.reject("选区多边形仅支持 XZ 面，立面请用轮廓拉伸");
        } else {
            var p = hit.block();
            var n = hit.face();
            editor.hover = BlockVector3.at(p.x(), p.y(), p.z());
            editor.face = BlockVector3.at(n.x(), n.y(), n.z());
        }
        return hit.position();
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
                io.getDisplaySizeY(), new Gizmo.Point(x, y), active && inside && !overUi && !editor.camera.design.drawing() && drag == Drag.NONE,
                ImGui.isMouseClicked(0), ImGui.isMouseDown(0));
        if (active && inside && !overUi && !captured) {
            ViewRay sight = ViewRay.at(client, io, x, y);
            Vec3 ray = sight.direction();
            editor.focus = pick(client, editor, sight);
            if (drag == Drag.NONE && io.getMouseWheel() != 0) {
                editor.camera.zoom(editor.focus, io.getMouseWheel());
            }
            if (drag == Drag.NONE && (ImGui.isMouseClicked(0) || ImGui.isMouseClicked(1) || ImGui.isMouseClicked(2))) {
                button = ImGui.isMouseClicked(2) ? 2 : ImGui.isMouseClicked(1) ? 1 : 0;
                var origin = sight.origin();
                if (button == 0 && editor.camera.design.drawing()) {
                    if (!editor.busy() && !editor.hasDraft() && editor.hover != null) {
                        var p = editor.hover;
                        editor.camera.design.point(new Cell(p.getX(), p.getY(), p.getZ()));
                    }
                } else if (button == 0 && editor.tool == EditorState.Tool.SCATTER
                        && editor.scatter.pick(origin, editor.hover == null ? origin.add(ray.scale(256)) : editor.focus)) {
                    drag = Drag.NONE;
                } else if (button == 2 || button == 0 && editor.tool == EditorState.Tool.HAND) {
                    drag = Drag.PAN;
                    Vec3 forward = ViewRay.at(client, io, io.getDisplaySizeX() / 2, io.getDisplaySizeY() / 2).direction();
                    panDepth = editor.focus.subtract(client.gameRenderer.getMainCamera().getPosition()).dot(forward);
                } else {
                    drag = button == 1 ? Drag.LOOK : Drag.TOOL;
                }
            }
            if (drag == Drag.TOOL && editor.tool == EditorState.Tool.SHAPE && editor.shape.sightLasso()
                    && !editor.busy() && !editor.camera.design.planar) {
                if (previous == null && editor.hover != null) {
                    var eye = client.gameRenderer.getMainCamera().getPosition();
                    editor.shape.view = new Sightline.View(eye.x, eye.y, eye.z, editor.face,
                            editor.camera.orthographic ? ray : null);
                } else if (previous != null && editor.shape.view != null && !editor.shape.points.isEmpty()) {
                    editor.hover = editor.shape.view.project(editor.shape.points.get(0), sight.origin(), ray);
                }
            }
            if (drag == Drag.PAN && !ImGui.isMouseClicked(button)) {
                Vec3 forward = ViewRay.at(client, io, io.getDisplaySizeX() / 2, io.getDisplaySizeY() / 2).direction();
                var last = ViewRay.at(client, io, x - io.getMouseDeltaX(), y - io.getMouseDeltaY());
                editor.camera.pan(editor.camera.orthographic ? last.origin().subtract(sight.origin())
                        : projected(last.direction(), forward).subtract(projected(ray, forward)));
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
        return new Vec3(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
    }

    private static Vec3 vertex(com.sk89q.worldedit.math.Vector3 point) {
        return new Vec3(point.getX() + 0.5, point.getY() + 0.5, point.getZ() + 0.5);
    }

    private static void pathGuides(WorldGuides guides, PathDraft path) {
        Vec3 previous = null;
        for (int i = 0; i < path.nodes.size(); i++) {
            var point = center(path.nodes.get(i).position());
            if (!FloorSlice.visible((int) Math.floor(point.y))) {
                previous = null;
                continue;
            }
            if (previous != null) {
                guides.line(previous, point, 0xB0FFD78A, 1);
            }
            boolean active = i == path.active;
            guides.point(point, active ? 0xFFFFFFFF : 0xFFFFD78A, active ? 9 : 6);
            previous = point;
        }
        if (path.guide.isEmpty()) {
            return;
        }
        var last = path.guide.get(0);
        int step = Math.max(1, path.guide.size() / 384);
        for (int i = 1; i < path.guide.size(); i += step) {
            var next = path.guide.get(Math.min(i + step - 1, path.guide.size() - 1));
            if (!FloorSlice.visible((int) Math.floor(vertex(last.center()).y))
                    || !FloorSlice.visible((int) Math.floor(vertex(next.center()).y))) {
                last = next;
                continue;
            }
            guides.line(vertex(last.center()), vertex(next.center()), 0xFFFDE68A, 2);
            for (int sign = -1; sign <= 1; sign += 2) {
                var from = last.center().add(last.frame().side().multiply(sign * (last.radius() + 0.5)));
                var to = next.center().add(next.frame().side().multiply(sign * (next.radius() + 0.5)));
                guides.line(vertex(from), vertex(to), 0xDD67E8F9, 1.5f);
            }
            last = next;
        }
    }

    private static void scatterGuides(WorldGuides guides, ScatterDraft draft) {
        for (int i = 0; i < draft.stamps.size(); i++) {
            var stamp = draft.stamps.get(i);
            var box = stamp.bounds();
            var visible = FloorSlice.clip(bounds(box.min(), box.max()));
            if (visible == null) continue;
            boolean active = i == draft.active;
            int color = active ? 0xFFFFD78A : 0xFF67E8F9;
            guides.cuboid(visible.inflate(0.008), WorldGuides.Style.stroke(color, active ? 2 : 1));
        }
    }

    private static void drawGuides(Minecraft client, EditorState editor) {
        var guides = editor.camera.guides;
        if (editor.hover != null) {
            guides.cuboid(bounds(editor.hover, editor.hover).inflate(.003), WorldGuides.Style.stroke(0xFFFFFFFF, 1.5f));
        }
        var result = editor.shape.pending;
        var cells = result != null ? result.cells() : editor.frameDraft != null || editor.selection == null
                ? null : editor.selection.cells();
        var box = result != null ? result.cells().bounds() : editor.frame();
        if (cells != null) {
            int shown = 0;
            for (var p : cells.members()) {
                if (!FloorSlice.visible(p.getY())) continue;
                if (shown++ >= 2048) {
                    break;
                }
                boolean air = result != null ? result.sampledAir().contains(p)
                        : client.level.getBlockState(new BlockPos(p.getX(), p.getY(), p.getZ())).isAir();
                int color = air ? 0xFFA78BFA : 0xFF38BDF8;
                guides.overlay(bounds(p, p).inflate(.002),
                        WorldGuides.Style.strokeAndFill(color, 1, color & 0x20FFFFFF));
            }
        }
        if ((editor.tool == EditorState.Tool.BRUSH || editor.tool == EditorState.Tool.EXPRESSION) && editor.hover != null) {
            boolean formula = editor.tool == EditorState.Tool.EXPRESSION;
            var origin = center(editor.hover).add(editor.face.getX() * 0.51, editor.face.getY() * 0.51,
                    editor.face.getZ() * 0.51);
            float radius = (formula ? editor.advanced.radius : editor.brush.radius) + 0.5f;
            if (!formula && editor.brush.mode.terrain() || editor.face.getY() != 0) {
                guides.circle(origin, radius, WorldGuides.Style.stroke(0xFFFFD78A, 2));
            } else {
                // The circle primitive only draws on XZ. Keep wall guides in the hit face.
                Vec3 axis = editor.face.getX() != 0 ? new Vec3(0, 0, radius) : new Vec3(radius, 0, 0);
                Vec3 last = origin.add(axis);
                for (int i = 1; i <= 32; i++) {
                    double angle = i * Math.PI / 16;
                    Vec3 next = origin.add(axis.scale(Math.cos(angle))).add(0, radius * Math.sin(angle), 0);
                    guides.line(last, next, 0xFFFFD78A, 2);
                    last = next;
                }
            }
        }
        if (editor.tool == EditorState.Tool.PATH) {
            pathGuides(guides, editor.path);
        } else if (editor.tool == EditorState.Tool.SCATTER) {
            scatterGuides(guides, editor.scatter);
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
                if (!FloorSlice.visible(p.getY())) {
                    last = null;
                    continue;
                }
                if (last != null) {
                    guides.line(center(last), center(p), 0xFFFFD78A, 2);
                }
                guides.point(center(p), 0xFFFFD78A, 6);
                last = p;
            }
        }
        var selection = box == null ? null : FloorSlice.clip(bounds(box.first(), box.second()));
        if (selection != null) {
            int color = editor.frameDraft != null ? 0xFFF59E0B : 0xFF38BDF8;
            guides.overlay(selection.inflate(.006),
                    WorldGuides.Style.strokeAndFill(color, 2, cells == null ? 0x1038BDF8 : 0));
            if (cells == null && (editor.frameDraft != null || editor.selection.cuboid())) {
                endpoint(guides, box.first(), 0xFF34D399);
                endpoint(guides, box.second(), 0xFFF59E0B);
            }
        } else if (editor.selection != null && editor.selection.partial() != null) {
            endpoint(guides, editor.selection.partial(), 0xFF34D399);
        }
        var landing = editor.clip.bounds();
        var destination = landing == null ? null : FloorSlice.clip(bounds(landing.first(), landing.second()));
        if (destination != null) {
            guides.overlay(destination.inflate(.007),
                    WorldGuides.Style.stroke(0xFF34D399, 2));
            endpoint(guides, editor.clip.landing, 0xFFFFD78A);
        }
        var building = editor.file.bounds();
        var model = building == null ? null : FloorSlice.clip(bounds(building.min(), building.max()));
        if (model != null) {
            guides.cuboid(model.inflate(.006),
                    WorldGuides.Style.stroke(editor.preview == null ? 0xFFF59E0B : 0xFF34D399, 2));
            endpoint(guides, editor.file.location(), 0xFFFFD78A);
        }
        if (editor.preview != null && !editor.conflicts.truncated()) {
            for (var origin : editor.preview.biomeCells()) {
                var cell = FloorSlice.clip(bounds(origin, origin.add(3, 3, 3)));
                if (cell == null) continue;
                guides.overlay(cell.inflate(.003),
                        WorldGuides.Style.strokeAndFill(0xFF2DD4BF, 1.5f, 0x302DD4BF));
            }
            boolean scatterModels = editor.tool == EditorState.Tool.SCATTER && editor.candidates.covers(editor.preview);
            var hidden = java.util.Set.copyOf(editor.conflicts.points());
            for (var sample : editor.preview.samples()) {
                if (!FloorSlice.visible(sample.point().getY())) continue;
                var pos = sample.point();
                if (!hidden.isEmpty() && hidden.contains(new Cell(pos.getX(), pos.getY(), pos.getZ()))) continue;
                if (editor.tool == EditorState.Tool.FLUID) {
                    SceneGuides.liquid(guides, sample);
                    continue;
                }
                boolean clearing = sample.state().equals("minecraft:air");
                if (hidden.isEmpty() && (building != null || scatterModels) && !clearing) {
                    continue;
                }
                var style = clearing ? WorldGuides.Style.strokeAndFill(0xFFFB7185, 1, 0x3FFB7185)
                        : WorldGuides.Style.stroke(0x8C34D399, 1);
                guides.overlay(bounds(sample.point(), sample.point()).inflate(.003), style);
            }
        }
        if (editor.draft != null && FloorSlice.visible(editor.draft.getY())) {
            guides.overlay(bounds(editor.draft, editor.draft).inflate(.005),
                    WorldGuides.Style.strokeAndFill(0xFF38BDF8, 2.5f, 0x3038BDF8));
        }
        if (editor.anchor != null && FloorSlice.visible(editor.anchor.getY())) {
            guides.overlay(bounds(editor.anchor, editor.anchor).inflate(.004),
                    WorldGuides.Style.stroke(0xFFF59E0B));
        }
        ConflictGuides.draw(editor.camera.guides, editor.conflicts);
    }

    private static void endpoint(WorldGuides guides, BlockVector3 point, int color) {
        if (!FloorSlice.visible(point.getY())) return;
        guides.overlay(bounds(point, point).inflate(.009), WorldGuides.Style.stroke(color, 2.5f));
    }
}
