// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import top.aihmc.voxitect.world.Edits;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Use full-resolution screen labels for annotations and distant handles, and world lines for anchored geometry. */
final class SceneGuides {
    record Label(float x, float y, String text, int argb, String image) {}

    final List<Label> labels = new ArrayList<>();
    private final Matrix4f projection = new Matrix4f();
    private Vec3 origin;
    private float width;
    private float height;

    void frame(Camera camera, EditorState editor, float width, float height) {
        labels.clear();
        if (!editor.showGuides) {
            return;
        }
        this.width = width;
        this.height = height;
        WorldGuides.projection(projection);
        origin = camera.getPosition();
        var scene = editor.scene;
        if (scene.visible) {
            for (var note : scene.notes) {
                if (!scene.matches(note)) {
                    continue;
                }
                var points = note.points();
                boolean active = editor.tool == EditorState.Tool.NOTE && note.id() == scene.active;
                int tint = active && scene.erasing ? 0xFFFF7185 : note.color();
                if (active && scene.kind == SceneNotes.Kind.MOVE && !scene.points.isEmpty()) {
                    var offset = scene.points.get(scene.points.size() - 1).subtract(points.get(0));
                    points = points.stream().map(p -> p.add(offset)).toList();
                }
                line(editor.camera.guides, points, note.kind(), tint, active);
                label(points.get(0), note.label(), tint, note.image());
            }
        }
        if (!scene.points.isEmpty() && scene.mode() != SceneNotes.Kind.MOVE) {
            line(editor.camera.guides, scene.points, scene.mode(), scene.color, true);
            String text = scene.ruler() ? String.format(Locale.ROOT, "总长 %.2f 格", Measurement.of(scene.points).length())
                    : scene.text.isBlank() ? scene.mode().label : scene.text;
            label(scene.points.get(0), text, scene.color, scene.mode() == SceneNotes.Kind.IMAGE ? scene.image : "");
        }
        if (editor.tool == EditorState.Tool.SCATTER) {
            var draft = editor.scatter;
            for (int i = 0; i < draft.stamps.size(); i++) {
                var stamp = draft.stamps.get(i);
                boolean active = i == draft.active;
                if (active || draft.stamps.size() <= 32) {
                    var anchor = stamp.placement().target().withY(stamp.bounds().max().getY() + 1);
                    label(anchor, "#" + (i + 1), active ? 0xFFFFD78A : 0xFF67E8F9, "");
                }
            }
        } else if (editor.tool == EditorState.Tool.PATH) {
            for (int i = 0; i < editor.path.nodes.size(); i++) {
                boolean active = editor.path.active == i;
                if (active || editor.path.nodes.size() <= 12) {
                    label(editor.path.nodes.get(i).position(), Integer.toString(i + 1),
                            active ? 0xFFFFFFFF : 0xFFFFD78A, "");
                }
            }
        }
    }

    private void label(BlockVector3 point, String text, int tint, String image) {
        var screen = Gizmo.projectPoint(projection, origin, width, height, point);
        if (screen != null && screen.x() >= 0 && screen.y() >= 0 && screen.x() < width && screen.y() < height) {
            labels.add(new Label(screen.x(), screen.y(), text, tint, image));
        }
    }

    private static Vec3 center(BlockVector3 p) {
        return new Vec3(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
    }

    private void line(WorldGuides guides, List<BlockVector3> points, SceneNotes.Kind kind, int tint, boolean active) {
        var first = center(points.get(0));
        var last = first;
        if (FloorSlice.visible((int) Math.floor(first.y))) guides.point(first, tint, active ? 9 : 6);
        for (int i = 1; i < points.size(); i++) {
            var point = points.get(i);
            var next = center(point);
            if (!FloorSlice.visible((int) Math.floor(last.y)) || !FloorSlice.visible((int) Math.floor(next.y))) {
                last = next;
                continue;
            }
            guides.line(last, next, tint, active ? 3 : 2);
            if (kind == SceneNotes.Kind.RULER) {
                guides.point(next, tint, 6);
                double length = last.distanceTo(next);
                if (active && i <= 24) {
                    label(point, String.format(Locale.ROOT, "%.2f", length), tint, "");
                    for (int j = 1; j < length && j <= 48; j++) {
                        guides.point(last.lerp(next, j / length), tint, j % 5 == 0 ? 4 : 2);
                    }
                }
            }
            last = next;
        }
        if (kind == SceneNotes.Kind.OUTLINE && points.size() >= 3
                && FloorSlice.visible((int) Math.floor(first.y)) && FloorSlice.visible((int) Math.floor(last.y))) {
            guides.line(last, first, tint, 2);
        }
    }

    static void liquid(WorldGuides guides, Edits.Sample sample) {
        var p = sample.point();
        String state = sample.state();
        int start = state.indexOf("level=");
        int level = start == -1 ? 0 : Integer.parseInt(state.substring(start + 6, state.indexOf(']', start)));
        double top = level >= 8 ? 1 : (8 - level) / 9.0;
        int color = state.startsWith("minecraft:lava") ? 0xFFFF8424 : 0xFF35A7FF;
        var box = new AABB(p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + top, p.getZ() + 1);
        guides.cuboid(box, WorldGuides.Style.strokeAndFill(color, 1, (color & 0xFFFFFF) | 0x70000000));
    }
}
