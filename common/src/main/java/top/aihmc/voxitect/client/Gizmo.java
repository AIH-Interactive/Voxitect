package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.PathCurve;

import java.util.ArrayList;
import java.util.List;

/** Projection, picking and integral drag math in the same pixel space as the editor. */
final class Gizmo {
    enum Part {
        X(0, 0), Y(1, 0), Z(2, 0),
        LOW_X(0, -1), HIGH_X(0, 1), LOW_Y(1, -1), HIGH_Y(1, 1), LOW_Z(2, -1), HIGH_Z(2, 1),
        TURN(1, 0);

        final int axis;
        final int side;

        Part(int axis, int side) {
            this.axis = axis;
            this.side = side;
        }

        String label() {
            if (this == TURN) {
                return "绕 Y 旋转";
            }
            return (side == 0 ? "沿 " : side < 0 ? "负向面 " : "正向面 ") + "XYZ".charAt(axis);
        }
    }

    record Point(float x, float y) {
        Point plus(Point point) {
            return new Point(x + point.x, y + point.y);
        }

        Point minus(Point point) {
            return new Point(x - point.x, y - point.y);
        }

        Point times(float n) {
            return new Point(x * n, y * n);
        }

        float length() {
            return (float) Math.hypot(x, y);
        }

        float dot(Point p) {
            return x * p.x + y * p.y;
        }

        float distance(Point a, Point b) {
            var ab = b.minus(a);
            float t = Math.clamp(minus(a).dot(ab) / Math.max(0.0001f, ab.dot(ab)), 0, 1);
            return minus(a.plus(ab.times(t))).length();
        }
    }

    record Axis(Part part, Point start, Point end, Point direction, float pixelsPerBlock, float perspective) {
        int motion(Point delta) {
            float pixels = direction.dot(delta);
            float denominator = Math.max(pixelsPerBlock * 0.1f, pixelsPerBlock - perspective * pixels);
            return Math.round(pixels / denominator);
        }

        Point offset(int blocks) {
            return direction.times(blocks * pixelsPerBlock / (1 + perspective * blocks));
        }
    }

    record Grip(Part part, Point point) {}

    record Layout(Point center, List<Axis> axes, List<Grip> grips, List<Point> ring) {
        Part pick(Point point) {
            for (var grip : grips) {
                if (grip.point.minus(point).length() <= 10) {
                    return grip.part;
                }
            }
            Part nearest = null;
            float best = 7.5f;
            for (var axis : axes) {
                float distance = point.distance(axis.start, axis.end);
                if (distance < best) {
                    best = distance;
                    nearest = axis.part;
                }
            }
            for (int i = 0; i < ring.size(); i++) {
                float distance = point.distance(ring.get(i), ring.get((i + 1) % ring.size()));
                if (distance < best - 0.25f) {
                    return Part.TURN;
                }
            }
            return nearest;
        }

        private int angle(Point point) {
            float best = Float.POSITIVE_INFINITY;
            int index = 0;
            for (int i = 0; i < ring.size(); i++) {
                float distance = ring.get(i).minus(point).length();
                if (distance < best) {
                    index = i;
                    best = distance;
                }
            }
            return index;
        }

        int turns(Point start, Point end) {
            int ticks = Math.floorMod(angle(end) - angle(start) + 32, 64) - 32;
            return Math.round(ticks / 16f);
        }
    }

    private Gizmo() {}

    static Point projectPoint(Matrix4f matrix, Vec3 camera, float width, float height, BlockVector3 point) {
        var clip = matrix.transform(new Vector4f((float) (point.x() + 0.5 - camera.x),
                (float) (point.y() + 0.5 - camera.y), (float) (point.z() + 0.5 - camera.z), 1));
        return clip.w <= 0.05f ? null
                : new Point((1 + clip.x / clip.w) * width / 2, (1 - clip.y / clip.w) * height / 2);
    }

    static Layout project(Matrix4f matrix, Vec3 camera, float width, float height, Vec3 pivot, Box box, boolean turn) {
        return project(matrix, camera, width, height, pivot, box, turn, null);
    }

    static Layout project(Matrix4f matrix, Vec3 camera, float width, float height, Vec3 pivot, Box box, boolean turn,
                          PathCurve.Frame local) {
        var delta = pivot.subtract(camera);
        var clip = matrix.transform(new Vector4f((float) delta.x, (float) delta.y, (float) delta.z, 1));
        if (clip.w <= 0.05f) {
            return null;
        }
        var center = new Point((1 + clip.x / clip.w) * width / 2, (1 - clip.y / clip.w) * height / 2);
        var axes = new ArrayList<Axis>();
        var grips = new ArrayList<Grip>();
        var slopes = new Point[3];
        float scale = 0;
        var vectors = new Vector4f[3];
        for (int i = 0; i < 3; i++) {
            var d = matrix.getColumn(i, new Vector4f());
            if (local != null) {
                var u = local.axis(i);
                matrix.transform(d.set((float) u.x(), (float) u.y(), (float) u.z(), 0));
            }
            vectors[i] = d;
            var slope = new Point((d.x - clip.x / clip.w * d.w) * width / (2 * clip.w),
                    (clip.y / clip.w * d.w - d.y) * height / (2 * clip.w));
            slopes[i] = slope;
            scale = Math.max(scale, slope.length());
        }
        if (scale < 0.001f) {
            return null;
        }
        for (int i = 0; i < 3; i++) {
            float length = slopes[i].length();
            float depth = vectors[i].w / clip.w;
            var direction = slopes[i].times(1 / Math.max(0.001f, length));
            boolean folded = length < scale * 0.22f;
            for (var existing : axes) {
                if (direction.dot(existing.direction) > 0.975f) {
                    folded = true;
                }
            }
            if (folded) {
                direction = spareDirection(slopes, i);
                length = Math.clamp(scale, 10f, 40f);
                depth = 0;
            }
            axes.add(new Axis(Part.values()[i], center.plus(direction.times(13)),
                    center.plus(direction.times(82)), direction, length, depth));
            if (box != null) {
                var size = box.size();
                float half = (i == 0 ? size.x() : i == 1 ? size.y() : size.z()) * 0.5f;
                for (int sign : new int[]{-1, 1}) {
                    float distance = half * length / Math.max(0.1f, 1 + sign * half * depth);
                    float offset = Math.max(sign > 0 ? 105 : 38, distance);
                    var part = Part.values()[3 + 2 * i + (sign > 0 ? 1 : 0)];
                    grips.add(new Grip(part, center.plus(direction.times(sign * offset))));
                }
            }
        }
        return new Layout(center, axes, separate(axes, grips),
                turn ? ring(center, slopes[0], slopes[2], scale) : List.of());
    }

    private static List<Grip> separate(List<Axis> axes, List<Grip> grips) {
        if (grips.isEmpty()) {
            return List.of();
        }
        var result = new ArrayList<Grip>();
        for (var grip : grips) {
            var direction = axes.get(grip.part.axis).direction;
            var perpendicular = new Point(-direction.y, direction.x);
            var chosen = grip;
            for (int step = 0; step <= 8; step++) {
                int offset = (step + 1) / 2 * (step % 2 == 0 ? -20 : 20);
                var point = grip.point.plus(perpendicular.times(offset));
                if (axes.stream().noneMatch(axis -> point.distance(axis.start, axis.end) <= 12)
                        && result.stream().noneMatch(previous -> point.minus(previous.point).length() < 19)) {
                    chosen = new Grip(grip.part, point);
                    break;
                }
            }
            result.add(chosen);
        }
        return result;
    }

    // A foreshortened axis gets a free diagonal so a top view still has a height control.
    private static Point spareDirection(Point[] slopes, int axis) {
        var best = new Point(-0.7071f, -0.7071f);
        float alignment = Float.POSITIVE_INFINITY;
        for (int i = 0; i < 8; i++) {
            double angle = (i + 1) * Math.PI / 8;
            var direction = new Point((float) -Math.cos(angle), (float) -Math.sin(angle));
            float near = 0;
            for (int j = 0; j < 3; j++) {
                if (axis != j) {
                    near = Math.max(near, Math.abs(direction.dot(slopes[j])) / Math.max(.001f, slopes[j].length()));
                }
            }
            if (near < alignment) {
                alignment = near;
                best = direction;
            }
        }
        return best;
    }

    private static List<Point> ring(Point center, Point x, Point z, float scale) {
        var u = x.times(60 / scale);
        var v = z.times(60 / scale);
        // Near a side view, keep the rotation ring usable instead of reducing it to a line.
        if (Math.abs(u.x * v.y - u.y * v.x) < 900) {
            float sign = u.x * v.y < u.y * v.x ? -1 : 1;
            var original = u;
            u = new Point(original.x, -sign * z.x * 0.35f * 60 / scale);
            v = new Point(v.x, sign * original.x * 0.35f);
        }
        var points = new ArrayList<Point>(64);
        for (int i = 0; i < 64; i++) {
            double angle = i * Math.PI / 32;
            points.add(center.plus(u.times((float) Math.cos(angle))).plus(v.times((float) Math.sin(angle))));
        }
        return points;
    }

    static BlockVector3 vector(int axis, int amount) {
        return BlockVector3.at(axis == 0 ? amount : 0, axis == 1 ? amount : 0, axis == 2 ? amount : 0);
    }

    static Box resize(Box box, Part part, int amount) {
        int i = part.axis;
        var size = box.size();
        int n = i == 0 ? size.x() : i == 1 ? size.y() : size.z();
        int applied = part.side < 0 ? Math.min(n - 1, amount) : Math.max(1 - n, amount);
        var first = box.first();
        var second = box.second();
        boolean firstLow = i == 0 ? first.x() <= second.x() : i == 1 ? first.y() <= second.y() : first.z() <= second.z();
        var offset = vector(i, applied);
        return firstLow == (part.side < 0) ? new Box(first.add(offset), second) : new Box(first, second.add(offset));
    }
}
