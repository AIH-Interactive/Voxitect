// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import top.aihmc.voxitect.protocol.Cell;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class Geometry {
    record Column(int across, int along, int turns, double error) {}

    private record Point(double x, double y, double z) {
        Point(Cell cell) {
            this(cell.x(), cell.y(), cell.z());
        }

        Point mix(Point b, double t) {
            return new Point(x + (b.x - x) * t, y + (b.y - y) * t, z + (b.z - z) * t);
        }

        Cell rounded() {
            return new Cell((int) Math.round(x), (int) Math.round(y), (int) Math.round(z));
        }
    }

    private Geometry() {}

    static Set<Cell> stroke(List<Cell> path) {
        if (path.isEmpty()) throw new IllegalArgumentException("没有笔迹");
        var result = new LinkedHashSet<Cell>();
        var prev = path.get(0);
        result.add(prev);
        int budget = 8192;
        for (var next : path) {
            int dx = next.x() - prev.x();
            int dy = next.y() - prev.y();
            int dz = next.z() - prev.z();
            int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
            budget -= steps;
            if (budget < 0) throw new IllegalArgumentException("单笔路径过长");
            for (int i = 1; i <= steps; i++) {
                double t = (double) i / steps;
                result.add(prev.offset((int) Math.round(t * dx), (int) Math.round(t * dy), (int) Math.round(t * dz)));
            }
            prev = next;
        }
        return result;
    }

    private static List<Point> curve(List<Cell> nodes, String mode) {
        if (nodes.size() < 2) throw new IllegalArgumentException("路径至少需要两点");
        if (mode.equals("line")) return nodes.stream().map(Point::new).toList();
        if (!mode.equals("bezier") || nodes.size() > 32) throw new IllegalArgumentException("贝塞尔路径支持 2 至 32 个控制点");
        double length = 0;
        for (int i = 1; i < nodes.size(); i++) {
            var a = nodes.get(i - 1);
            var b = nodes.get(i);
            length += Math.hypot(Math.hypot(a.x() - b.x(), a.z() - b.z()), a.y() - b.y());
        }
        if (length > 2048) throw new IllegalArgumentException("曲线路径过长");
        int steps = Math.max(1, (int) Math.ceil(length * 2));
        var controls = nodes.stream().map(Point::new).toArray(Point[]::new);
        var points = new ArrayList<Point>(steps + 1);
        for (int sample = 0; sample <= steps; sample++) {
            var level = controls.clone();
            double t = (double) sample / steps;
            for (int row = level.length - 1; row > 0; row--) {
                for (int i = 0; i < row; i++) level[i] = level[i].mix(level[i + 1], t);
            }
            points.add(level[0]);
        }
        return points;
    }

    static Set<Cell> path(List<Cell> nodes, String mode) {
        return stroke(curve(nodes, mode).stream().map(Point::rounded).toList());
    }

    /** Rasterize each column against the nearest point of the centerline, including the bend between segments. */
    static Map<Cell, Column> road(List<Cell> nodes, String mode, int width) {
        if (width < 1 || width > 65) throw new IllegalArgumentException("道路截面宽度需要 1 至 65 格");
        var curve = curve(nodes, mode);
        var cells = new LinkedHashMap<Cell, Column>();
        double length = 0;
        double half = width * 0.5;
        long checks = 0;
        for (int i = 1; i < curve.size(); i++) {
            var a = curve.get(i - 1);
            var b = curve.get(i);
            double dx = b.x - a.x;
            double dz = b.z - a.z;
            double segment = Math.hypot(dx, dz);
            if (segment < 1.0e-6) continue;
            if (segment + length > 4096) throw new IllegalArgumentException("道路过长");
            int turns = Math.floorMod((int) Math.round(Math.atan2(dx, dz) / (Math.PI / 2)), 4);
            int minX = (int) Math.ceil(Math.min(a.x, b.x) - half);
            int minZ = (int) Math.ceil(Math.min(a.z, b.z) - half);
            int maxX = (int) Math.floor(Math.max(a.x, b.x) + half);
            int maxZ = (int) Math.floor(Math.max(a.z, b.z) + half);
            checks += (long) (maxX - minX + 1) * (maxZ - minZ + 1);
            if (checks > 2_000_000) throw new IllegalArgumentException("请分段延伸道路");
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    double along = ((x - a.x) * dx + (z - a.z) * dz) / segment;
                    boolean outside = i == 1 && along < -0.499
                            || i == curve.size() - 1 && along > segment + 0.499;
                    double t = Math.max(0, Math.min(1, along / segment));
                    var foot = a.mix(b, t);
                    double error = Math.hypot(x - foot.x, z - foot.z);
                    if (error > half) continue;
                    double signed = ((x - a.x) * dz - (z - a.z) * dx) / segment;
                    int col = (int) Math.floor(Math.copySign(error, signed) + half);
                    if (col < 0 || col >= width) continue;
                    var cell = new Cell(x, (int) Math.round(foot.y), z);
                    var old = cells.get(cell);
                    if (old == null || error < old.error) {
                        // Keep outside candidates until the nearest segment is known. Otherwise the
                        // second segment can round off a flat terminal and extend the marking past it.
                        cells.put(cell, new Column(outside ? -1 : col,
                                (int) Math.round(length + t * segment), turns, error));
                    }
                    if (cells.size() > Selection.MAX_CELLS) throw new IllegalArgumentException("道路面积过大");
                }
            }
            length += segment;
        }
        cells.values().removeIf(column -> column.across() < 0);
        if (cells.isEmpty()) throw new IllegalArgumentException("道路需要水平延伸");
        return cells;
    }

    static double noise(Cell p, int seed) {
        long value = (p.x() * 341873128712L + p.y() * 132897987541L + p.z() * 42317861L) ^ seed;
        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        return ((value ^ (value >>> 31)) >>> 11) * 0x1.0p-53;
    }
}
