// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.protocol.Cell;
import net.minecraft.client.Camera;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Use full-resolution screen labels for annotations and distant handles, and world lines for anchored geometry. */
final class RemoteSceneGuides {
    record Label(float x, float y, String text, int argb, String image) {}

    final List<Label> labels = new ArrayList<>();
    private final Matrix4f projection = new Matrix4f();
    private Vec3 origin;
    private float width;
    private float height;

    void frame(Camera camera, RemoteEditor editor, float width, float height) {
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
                boolean active = editor.palette.selected() == EditorTool.NOTE && note.id() == scene.active;
                int tint = active && scene.erasing ? 0xFFFF7185 : note.color();
                if (active && scene.kind == RemoteScene.Kind.MOVE && !scene.points.isEmpty()) {
                    var destination = scene.points.get(scene.points.size() - 1);
                    points = note.moved(destination).points();
                }
                line(points, note.kind(), tint, active);
                label(points.getFirst(), note.label(), tint, note.image());
            }
        }
        if (!scene.points.isEmpty() && scene.mode() != RemoteScene.Kind.MOVE) {
            line(scene.points, scene.mode(), scene.color, true);
            String text = scene.ruler() ? String.format(Locale.ROOT, "总长 %.2f 格", RemoteMeasurement.of(scene.points).length())
                    : scene.text.isBlank() ? scene.mode().label : scene.text;
            label(scene.points.getFirst(), text, scene.color, scene.mode() == RemoteScene.Kind.IMAGE ? scene.image : "");
        }
        int selected = editor.tools.activePoint();
        if (selected >= 0) {
            for (int i = 0; i < editor.tools.points.size(); i++) {
                if (i == selected || editor.tools.points.size() <= 32) {
                    label(editor.tools.points.get(i), "#" + (i + 1), i == selected ? 0xFFFFFFFF : 0xFFFFD78A, "");
                }
            }
        }
        if (editor.reference != null) label(editor.reference, "参考点", 0xFFFFD78A, "");
    }

    private void label(Cell point, String text, int tint, String image) {
        var screen = projectPoint(projection, origin, width, height, point);
        if (screen != null && screen.x() >= 0 && screen.y() >= 0 && screen.x() < width && screen.y() < height) {
            labels.add(new Label(screen.x(), screen.y(), text, tint, image));
        }
    }

    private static Vec3 center(Cell p) {
        return new Vec3(p.x() + 0.5, p.y() + 0.5, p.z() + 0.5);
    }

    private void line(List<Cell> points, RemoteScene.Kind kind, int tint, boolean active) {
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
            if (kind == RemoteScene.Kind.RULER) {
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
        if (kind == RemoteScene.Kind.OUTLINE && points.size() >= 3
                && FloorSlice.visible((int) Math.floor(first.y)) && FloorSlice.visible((int) Math.floor(last.y))) {
            Gizmos.line(last, first, tint, 2).setAlwaysOnTop();
        }
    }

    static GizmoProjection.Point projectPoint(Matrix4f matrix, Vec3 camera, float width, float height, Cell point) {
        if (!FloorSlice.visible(point.y())) return null;
        var clip = matrix.transform(new org.joml.Vector4f((float) (point.x() + 0.5 - camera.x),
                (float) (point.y() + 0.5 - camera.y), (float) (point.z() + 0.5 - camera.z), 1));
        return GizmoProjection.outside(matrix, clip) ? null
                : new GizmoProjection.Point((1 + clip.x / clip.w) * width / 2, (1 - clip.y / clip.w) * height / 2);
    }
}
