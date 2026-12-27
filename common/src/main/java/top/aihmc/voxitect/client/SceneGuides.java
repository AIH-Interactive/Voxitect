// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.client.Camera;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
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
        camera.getViewRotationProjectionMatrix(projection);
        origin = camera.position();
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
                    var offset = scene.points.getLast().subtract(points.getFirst());
                    points = points.stream().map(p -> p.add(offset)).toList();
                }
                line(points, note.kind(), tint, active);
                label(points.getFirst(), note.label(), tint, note.image());
            }
        }
        if (!scene.points.isEmpty() && scene.mode() != SceneNotes.Kind.MOVE) {
            line(scene.points, scene.mode(), scene.color, true);
            String text = scene.ruler() ? String.format(Locale.ROOT, "总长 %.2f 格", Measurement.of(scene.points).length())
                    : scene.text.isBlank() ? scene.mode().label : scene.text;
            label(scene.points.getFirst(), text, scene.color, scene.mode() == SceneNotes.Kind.IMAGE ? scene.image : "");
        }
        if (editor.tool == EditorState.Tool.SCATTER) {
            var draft = editor.scatter;
            for (int i = 0; i < draft.stamps.size(); i++) {
                var stamp = draft.stamps.get(i);
                boolean active = i == draft.active;
                if (active || draft.stamps.size() <= 32) {
                    var anchor = stamp.placement().target().withY(stamp.bounds().max().y() + 1);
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
        return new Vec3(p.x() + 0.5, p.y() + 0.5, p.z() + 0.5);
    }

    private void line(List<BlockVector3> points, SceneNotes.Kind kind, int tint, boolean active) {
        var first = center(points.getFirst());
        var last = first;
        if (FloorSlice.visible((int) Math.floor(first.y))) Gizmos.point(first, tint, active ? 9 : 6).setAlwaysOnTop();
        for (int i = 1; i < points.size(); i++) {
            var point = points.get(i);
            var next = center(point);
            if (!FloorSlice.visible((int) Math.floor(last.y)) || !FloorSlice.visible((int) Math.floor(next.y))) {
                last = next;
                continue;
            }
            Gizmos.line(last, next, tint, active ? 3 : 2).setAlwaysOnTop();
            if (kind == SceneNotes.Kind.RULER) {
                Gizmos.point(next, tint, 6).setAlwaysOnTop();
                double length = last.distanceTo(next);
                if (active && i <= 24) {
                    label(point, String.format(Locale.ROOT, "%.2f", length), tint, "");
                    for (int j = 1; j < length && j <= 48; j++) {
                        Gizmos.point(last.lerp(next, j / length), tint, j % 5 == 0 ? 4 : 2).setAlwaysOnTop();
                    }
                }
            }
            last = next;
        }
        if (kind == SceneNotes.Kind.OUTLINE && points.size() >= 3
                && FloorSlice.visible((int) Math.floor(first.y)) && FloorSlice.visible((int) Math.floor(last.y))) {
            Gizmos.line(last, first, tint, 2).setAlwaysOnTop();
        }
    }

    static void liquid(Edits.Sample sample) {
        var p = sample.point();
        String state = sample.state();
        int start = state.indexOf("level=");
        int level = start == -1 ? 0 : Integer.parseInt(state.substring(start + 6, state.indexOf(']', start)));
        double top = level >= 8 ? 1 : (8 - level) / 9.0;
        int color = state.startsWith("minecraft:lava") ? 0xFFFF8424 : 0xFF35A7FF;
        var box = new AABB(p.x(), p.y(), p.z(), p.x() + 1, p.y() + top, p.z() + 1);
        Gizmos.cuboid(box, GizmoStyle.strokeAndFill(color, 1, (color & 0xFFFFFF) | 0x70000000));
    }
}
