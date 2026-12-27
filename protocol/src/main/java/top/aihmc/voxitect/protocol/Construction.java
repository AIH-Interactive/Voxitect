// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Block-centred planar geometry. Both editing engines recompute it from the gesture. */
public record Construction(boolean wall, Plane plane, List<Cell> points, int height, int thickness,
                           boolean closed, int alignment, Cap cap, boolean bezier) {
    public static final String WALL = "design.wall";
    public static final String PRISM = "design.prism";
    public static final String FEATURE = "construction";
    private static final int MAX_VOLUME = 262_144;
    private static final int MAX_CHECKS = 2_000_000;

    public enum Cap { FLAT, SQUARE, ROUND }

    public enum Plane {
        X, Y, Z;

        public int layer(Cell p) {
            return this == X ? p.x() : this == Y ? p.y() : p.z();
        }

        public int u(Cell p) {
            return this == X ? p.z() : p.x();
        }

        public int v(Cell p) {
            return this == Y ? p.z() : p.y();
        }

        public Cell cell(int u, int v, int layer) {
            return switch (this) {
                case X -> new Cell(layer, v, u);
                case Y -> new Cell(u, layer, v);
                case Z -> new Cell(u, v, layer);
            };
        }
    }

    public Construction {
        points = List.copyOf(points);
        if (height == 0 || height < -256 || height > 256 || thickness < 1 || thickness > 64
                || alignment < -1 || alignment > 1) {
            throw new IllegalArgumentException("拉伸高度为 ±1～256 格，墙厚为 1～64 格");
        }
        if (points.size() < (wall && !closed ? 2 : 3) || points.size() > PathPoints.LIMIT) {
            throw new IllegalArgumentException("开放墙线至少两点，闭合轮廓至少三点");
        }
        if (bezier && (!wall || closed || points.size() > 32)) {
            throw new IllegalArgumentException("贝塞尔墙线限 2～32 个控制点，不可闭合");
        }
        var first = points.get(0);
        int minU = plane.u(first), maxU = minU, minV = plane.v(first), maxV = minV;
        for (var p : points) {
            if (plane.layer(p) != plane.layer(first)) throw new IllegalArgumentException("所有点必须在同一工作面");
            minU = Math.min(minU, plane.u(p));
            maxU = Math.max(maxU, plane.u(p));
            minV = Math.min(minV, plane.v(p));
            maxV = Math.max(maxV, plane.v(p));
        }
        if ((long) (maxU - minU + 1) * (maxV - minV + 1) * Math.abs(height) > MAX_VOLUME) {
            throw new IllegalArgumentException("轮廓包围盒过大，请缩小范围");
        }
        if (new HashSet<>(points).size() != points.size()) {
            throw new IllegalArgumentException("请移除重复顶点，闭合轮廓会自动连接首尾");
        }
    }

    public String permission() {
        return wall ? "region.walls" : "region.set";
    }

    public Map<String, String> fields(String block) {
        return Map.of("tool", wall ? WALL : PRISM, "plane", plane.name(), "height", Integer.toString(height),
                "thickness", Integer.toString(thickness), "alignment", Integer.toString(alignment),
                "closed", Boolean.toString(closed), "cap", cap.name(), "bezier", Boolean.toString(bezier),
                "block", block);
    }

    public static Construction decode(Message message) {
        String tool = message.require("tool");
        if (!WALL.equals(tool) && !PRISM.equals(tool)) throw new IllegalArgumentException("未知的建筑操作");
        Plane plane;
        Cap cap;
        try {
            plane = Plane.valueOf(message.require("plane"));
            cap = Cap.valueOf(message.require("cap"));
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("工作面或端帽无效", invalid);
        }
        return new Construction(WALL.equals(tool), plane, PathPoints.decode(message.data()),
                Integer.parseInt(message.require("height")), Integer.parseInt(message.require("thickness")),
                flag(message.require("closed")), Integer.parseInt(message.require("alignment")),
                cap, flag(message.require("bezier")));
    }

    private static boolean flag(String value) {
        return switch (value) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException("建筑参数无效");
        };
    }

    private record Point(double u, double v) {
        Point mix(Point other, double t) {
            return new Point(u + (other.u - u) * t, v + (other.v - v) * t);
        }

        double turn(Point a, Point b) {
            return (a.u - u) * (b.v - v) - (a.v - v) * (b.u - u);
        }
    }

    private List<Point> outline() {
        var vertices = points.stream().map(p -> new Point(plane.u(p), plane.v(p))).toList();
        if (!bezier) return vertices;
        double length = 0;
        for (int i = 1; i < vertices.size(); i++) {
            var a = vertices.get(i - 1);
            var b = vertices.get(i);
            length += Math.hypot(b.u - a.u, b.v - a.v);
        }
        if (length > 2048) throw new IllegalArgumentException("贝塞尔墙线过长");
        int steps = Math.max(1, (int) Math.ceil(2 * length));
        var curve = new ArrayList<Point>(steps + 1);
        var scratch = new Point[vertices.size()];
        for (int i = 0; i <= steps; i++) {
            vertices.toArray(scratch);
            double t = (double) i / steps;
            for (int end = scratch.length - 1; end > 0; end--) {
                for (int k = 0; k < end; k++) scratch[k] = scratch[k].mix(scratch[k + 1], t);
            }
            curve.add(scratch[0]);
        }
        return curve;
    }

    private static void checkPolygon(List<Point> vertices) {
        int n = vertices.size();
        double area = 0;
        var origin = vertices.get(0);
        for (int i = 0; i < n; i++) {
            var a = vertices.get(i);
            var b = vertices.get((i + 1) % n);
            area += origin.turn(a, b);
            for (int j = i + 2; j < n; j++) {
                if (i == 0 && j == n - 1) continue;
                var c = vertices.get(j);
                var d = vertices.get((j + 1) % n);
                if (Math.min(a.u, b.u) > Math.max(c.u, d.u) || Math.max(a.u, b.u) < Math.min(c.u, d.u)
                        || Math.min(a.v, b.v) > Math.max(c.v, d.v) || Math.max(a.v, b.v) < Math.min(c.v, d.v)) continue;
                if (a.turn(b, c) * a.turn(b, d) <= 0 && c.turn(d, a) * c.turn(d, b) <= 0) {
                    throw new IllegalArgumentException("轮廓自交，检查第 " + (i + 1) + " 和 " + (j + 1) + " 条边");
                }
            }
        }
        if (area == 0) throw new IllegalArgumentException("轮廓面积为零");
    }

    private final class Footprint {
        private final int layer = plane.layer(points.get(0));
        private final Set<Cell> cells = new LinkedHashSet<>();
        private long budget = MAX_CHECKS;
        private int minU = Integer.MAX_VALUE, minV = Integer.MAX_VALUE;
        private int maxU = Integer.MIN_VALUE, maxV = Integer.MIN_VALUE;

        void add(int u, int v) {
            minU = Math.min(u, minU);
            maxU = Math.max(u, maxU);
            minV = Math.min(v, minV);
            maxV = Math.max(v, maxV);
            if ((long) (maxU - minU + 1) * (maxV - minV + 1) * Math.abs(height) > MAX_VOLUME) {
                throw new IllegalArgumentException("包含墙厚和端点后超出编辑范围");
            }
            cells.add(plane.cell(u, v, layer));
        }

        void spend(long amount) {
            budget -= amount;
            if (budget < 0) throw new IllegalArgumentException("轮廓计算量过大");
        }

        void edge(Point a, Point b, boolean start, boolean end) {
            double deltaU = b.u - a.u, deltaV = b.v - a.v;
            double squared = deltaU * deltaU + deltaV * deltaV;
            double length = Math.sqrt(squared);
            if (length < 1e-8) return;
            double du = deltaU / length, dv = deltaV / length;
            int width = wall ? thickness : 1;
            double offset = !wall ? 0 : alignment == 0 ? (width % 2 == 0 ? 0.5 : 0) : alignment * (width - 1) * 0.5;
            double half = width * 0.5;
            double u0 = a.u - dv * offset;
            double v0 = a.v + du * offset;
            int radius = (int) Math.ceil(half * 1.5);
            int lowU = (int) Math.floor(Math.min(u0, u0 + du * length)) - radius;
            int highU = (int) Math.ceil(Math.max(u0, u0 + du * length)) + radius;
            int lowV = (int) Math.floor(Math.min(v0, v0 + dv * length)) - radius;
            int highV = (int) Math.ceil(Math.max(v0, v0 + dv * length)) + radius;
            spend((long) (highU - lowU + 1) * (highV - lowV + 1));
            for (int v = lowV; v <= highV; v++) {
                for (int u = lowU; u <= highU; u++) {
                    double across = (v - v0) * du - (u - u0) * dv;
                    if (across < -half || across >= half) continue;
                    // Compare before normalizing so a diagonal endpoint lands exactly at squared.
                    double along = (u - a.u) * deltaU + (v - a.v) * deltaV;
                    if (along < 0 || along > squared) {
                        double extra = (along < 0 ? -along : along - squared) / length;
                        boolean terminal = along < 0 ? start : end;
                        if (terminal && cap == Cap.FLAT || extra >= half) continue;
                        if (terminal && cap == Cap.ROUND && extra * extra + across * across > half * half) continue;
                    }
                    add(u, v);
                }
            }
        }

        void fill(List<Point> vertices) {
            int n = vertices.size();
            double[] crossings = new double[n];
            spend((long) (maxV - minV + 1) * n);
            for (int y = minV; y <= maxV; y++) {
                int count = 0;
                for (int i = 0; i < n; i++) {
                    var a = vertices.get(i);
                    var b = vertices.get((i + 1) % n);
                    if ((a.v > y) != (b.v > y)) {
                        crossings[count++] = a.u + (y - a.v) * (b.u - a.u) / (b.v - a.v);
                    }
                }
                Arrays.sort(crossings, 0, count);
                for (int i = 1; i < count; i += 2) {
                    for (int x = (int) Math.ceil(crossings[i - 1]); x <= crossings[i]; x++) add(x, y);
                }
            }
        }
    }

    public Set<Cell> blocks() {
        var vertices = outline();
        boolean loop = !wall || closed;
        if (loop) checkPolygon(vertices);
        var base = new Footprint();
        int n = vertices.size();
        for (int i = 1; i < n; i++) {
            base.edge(vertices.get(i - 1), vertices.get(i), !loop && i == 1, !loop && i == n - 1);
        }
        if (loop) base.edge(vertices.get(n - 1), vertices.get(0), false, false);
        if (!wall) base.fill(vertices);
        if (base.cells.isEmpty()) throw new IllegalArgumentException("没有可绘制的格子");
        if (Math.abs(height) == 1) return base.cells;
        var result = new LinkedHashSet<Cell>();
        for (var p : base.cells) {
            for (int step = 0; step < Math.abs(height); step++) {
                result.add(plane.cell(plane.u(p), plane.v(p), base.layer + step * Integer.signum(height)));
            }
        }
        return result;
    }
}
