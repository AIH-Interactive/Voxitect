// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.Vector3;

import java.util.ArrayList;
import java.util.List;

/** Curve evaluation is independent of the brush section, block palette, camera and WorldEdit session. */
public final class PathCurve {
    public enum Kind {
        BEZIER("贝塞尔"), CATMULL("Catmull–Rom"), DDA("直线插值"), BRESENHAM("整格折线"), CATENARY("悬链线");

        public final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    public record Node(BlockVector3 position, double radius, double roll, String material) {
        public Node {
            Box.checkCoordinates(position);
            if (!Double.isFinite(radius) || radius < 0 || radius > 32 || !Double.isFinite(roll)
                    || Math.abs(roll) > 1440) {
                throw new IllegalArgumentException("半径 0–32 格，滚转 ±1440°");
            }
            material = material.trim();
        }

        public Node at(BlockVector3 point) {
            return new Node(point, radius, roll, material);
        }
    }

    public record Frame(Vector3 side, Vector3 up, Vector3 forward) {
        public Vector3 axis(int axis) {
            return switch (axis) {
                case 0 -> side;
                case 1 -> up;
                case 2 -> forward;
                default -> throw new IllegalArgumentException("轴编号无效");
            };
        }
    }

    public record Sample(Vector3 center, Frame frame, double distance, double radius, String material,
                         double parameter) {
        public BlockVector3 block() {
            return center.round().toBlockPoint();
        }
    }

    private record Mark(Vector3 center, double parameter) {}

    private PathCurve() {}

    public static Frame frame(Vector3 tangent, double roll) {
        var forward = tangent.length() < 1e-8 ? Vector3.UNIT_Z : tangent.normalize();
        var side = Vector3.UNIT_Y.cross(forward);
        if (side.length() < 1e-6) {
            side = Vector3.UNIT_X;
        } else {
            side = side.normalize();
        }
        var up = forward.cross(side).normalize();
        double angle = Math.toRadians(roll);
        var right = side.multiply(Math.cos(angle)).add(up.multiply(Math.sin(angle)));
        return new Frame(right, forward.cross(right), forward);
    }

    public static Frame local(List<Node> nodes, int index, boolean closed, List<Sample> guide) {
        if (!guide.isEmpty()) {
            int lo = 0;
            int hi = guide.size() - 1;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (guide.get(mid).parameter < index) {
                    lo = mid + 1;
                } else {
                    hi = mid;
                }
            }
            return guide.get(lo).frame;
        }
        int next = index + 1;
        int previous = index - 1;
        if (closed && nodes.size() > 2) {
            next = next % nodes.size();
            previous = Math.floorMod(previous, nodes.size());
        }
        var a = nodes.get(Math.max(previous, 0)).position;
        var b = nodes.get(Math.min(next, nodes.size() - 1)).position;
        return frame(b.subtract(a).toVector3(), nodes.get(index).roll);
    }

    public static List<Sample> sample(List<Node> input, Kind kind, boolean closed, int sag) {
        if (input.size() < 2 || input.size() > 1024 || sag < 1 || sag > 100) {
            throw new IllegalArgumentException("需要 2–1024 个点，悬链垂度 1–100");
        }
        var nodes = new ArrayList<>(input);
        if (closed && !nodes.get(0).position.equals(nodes.get(nodes.size() - 1).position)) {
            nodes.add(nodes.get(0));
        }
        double length = 0;
        for (int i = 1; i < nodes.size(); i++) {
            length += nodes.get(i).position.toVector3().distance(nodes.get(i - 1).position.toVector3());
        }
        if (length < 1e-6 || length > 4096) {
            throw new IllegalArgumentException("路径需要不同的落点，控制折线总长上限 4096 格");
        }
        var marks = new ArrayList<Mark>();
        if (kind == Kind.BEZIER) {
            // Three successive controls extend a cubic. A trailing pair forms a quadratic.
            for (int i = 0; i < nodes.size() - 1; i += 3) {
                int end = Math.min(i + 3, nodes.size() - 1);
                sampleBezier(nodes, i, end, marks);
            }
        } else {
            for (int i = 0; i < nodes.size() - 1; i++) {
                segment(nodes, i, kind, closed, sag, marks);
            }
        }
        var line = new ArrayList<Sample>();
        double distance = 0;
        for (int i = 0; i < marks.size(); i++) {
            var mark = marks.get(i);
            var before = marks.get(i > 0 ? i - 1 : closed ? marks.size() - 2 : 0);
            var after = marks.get(i + 1 < marks.size() ? i + 1 : closed ? 1 : i);
            if (i > 0) {
                distance += mark.center.distance(before.center);
            }
            int n = Math.min(nodes.size() - 2, (int) mark.parameter);
            double t = mark.parameter - n;
            var start = nodes.get(n);
            var end = nodes.get(n + 1);
            double radius = start.radius + (end.radius - start.radius) * t;
            double roll = start.roll + (end.roll - start.roll) * t;
            var frame = frame(after.center.subtract(before.center), roll);
            line.add(new Sample(mark.center, frame, distance, radius,
                    t < 0.5 ? start.material : end.material, mark.parameter));
        }
        if (line.size() < 2) {
            throw new IllegalArgumentException("路径没有长度");
        }
        return List.copyOf(line);
    }

    private static void add(List<Mark> out, Vector3 point, double parameter) {
        if (out.isEmpty() || out.get(out.size() - 1).center.distance(point) > 1e-7) {
            Box.checkCoordinates(point.round().toBlockPoint());
            out.add(new Mark(point, parameter));
        }
    }

    static Vector3 mix(Vector3 a, Vector3 b, double t) {
        return a.add(b.subtract(a).multiply(t));
    }

    static Vector3 bezier(Vector3[] values, double t) {
        var row = values.clone();
        for (int n = row.length - 1; n > 0; n--) {
            for (int i = 0; i < n; i++) {
                row[i] = mix(row[i], row[i + 1], t);
            }
        }
        return row[0];
    }

    private static void sampleBezier(List<Node> nodes, int start, int end, List<Mark> marks) {
        var values = new Vector3[end - start + 1];
        double length = 0;
        for (int i = 0; i < values.length; i++) {
            values[i] = nodes.get(start + i).position.toVector3();
            if (i > 0) {
                length += values[i].distance(values[i - 1]);
            }
        }
        int count = Math.max(1, (int) Math.ceil(length * 5));
        for (int i = 0; i <= count; i++) {
            double t = (double) i / count;
            add(marks, bezier(values, t), start + (end - start) * t);
        }
    }

    private static void segment(List<Node> nodes, int index, Kind kind, boolean closed, int sag, List<Mark> marks) {
        var a = nodes.get(index).position;
        var b = nodes.get(index + 1).position;
        if (a.equals(b)) {
            return;
        }
        if (kind == Kind.BRESENHAM) {
            gridLine(marks, a, b, index);
            return;
        }
        var from = a.toVector3();
        var to = b.toVector3();
        int last = nodes.size() - 1;
        var previous = nodes.get(index > 0 ? index - 1 : closed ? last - 1 : 0).position.toVector3();
        var next = nodes.get(index + 2 <= last ? index + 2 : closed ? 1 : last).position.toVector3();
        var startTangent = to.subtract(previous).multiply(0.5);
        var endTangent = next.subtract(from).multiply(0.5);
        double length = from.distance(to);
        if (kind == Kind.CATMULL) {
            length += (startTangent.length() + endTangent.length()) / 3;
        }
        int steps = Math.max(1, (int) Math.ceil(length * 5));
        for (int j = 0; j <= steps; j++) {
            double t = (double) j / steps;
            var point = switch (kind) {
                case DDA -> mix(from, to, t);
                case CATMULL -> mix(from, to, t * t * (3 - 2 * t))
                        .add(startTangent.multiply(t * (1 - t) * (1 - t)))
                        .subtract(endTangent.multiply(t * t * (1 - t)));
                case CATENARY -> cable(from, to, t, sag);
                default -> throw new IllegalArgumentException("未知曲线");
            };
            add(marks, point, index + t);
        }
    }

    private static Vector3 cable(Vector3 from, Vector3 to, double t, int sag) {
        var point = mix(from, to, t);
        double width = Math.hypot(to.getX() - from.getX(), to.getZ() - from.getZ());
        if (width < 1e-6 || t == 0 || t == 1) {
            return point;
        }
        double scale = width * 100 / (8 * sag);
        double ratio = (to.getY() - from.getY()) / (2 * scale * Math.sinh(width / (2 * scale)));
        double shift = Math.copySign(Math.log(Math.abs(ratio) + Math.hypot(1, ratio)), ratio);
        double low = width / 2 - scale * shift;
        return point.withY(from.getY() + scale * (Math.cosh((width * t - low) / scale) - Math.cosh(low / scale)));
    }

    private static void gridLine(List<Mark> marks, BlockVector3 from, BlockVector3 to, int base) {
        int[] p = {from.getX(), from.getY(), from.getZ()};
        int[] diff = {to.getX() - p[0], to.getY() - p[1], to.getZ() - p[2]};
        int length = Math.max(Math.abs(diff[0]), Math.max(Math.abs(diff[1]), Math.abs(diff[2])));
        int[] error = {length / 2, length / 2, length / 2};
        for (int i = 0; i <= length; i++) {
            add(marks, Vector3.at(p[0], p[1], p[2]), base + (double) i / length);
            for (int axis = 0; axis < 3; axis++) {
                error[axis] -= Math.abs(diff[axis]);
                if (error[axis] < 0) {
                    p[axis] += Integer.signum(diff[axis]);
                    error[axis] += length;
                }
            }
        }
    }
}
