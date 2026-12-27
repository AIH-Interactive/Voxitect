// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.Vector3;

import net.minecraft.util.Mth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rasterize swept sections with extra slices at sharp turns, even if the center hardly moves. */
final class PathMesh {
    record Cell(double distance, double lateral, boolean stripe, String material, double error, Vector3 tangent) {
        int row(int length) {
            return Math.floorMod((int) Math.round(distance), length);
        }

        int column(int width) {
            int mid = width / 2;
            if (stripe || mid == 0) {
                return mid;
            }
            int offset = Mth.clamp((int) Math.round(Math.abs(lateral) * mid), 1, mid);
            return mid + (lateral < 0 ? -offset : offset);
        }
    }

    private static final long MAX_SAMPLES = 12_000_000;
    private final Map<BlockVector3, Cell> cells = new LinkedHashMap<>();
    private final boolean sheet;
    private final boolean square;
    private final boolean hollow;
    private long work;

    private PathMesh(boolean sheet, boolean square, boolean hollow) {
        this.sheet = sheet;
        this.square = square;
        this.hollow = hollow;
    }

    static Map<BlockVector3, Cell> deck(List<PathCurve.Sample> samples) {
        return new PathMesh(true, false, false).sweep(samples);
    }

    static Map<BlockVector3, Cell> tube(List<PathCurve.Sample> samples, boolean square, boolean hollow) {
        return new PathMesh(false, square, hollow).sweep(samples);
    }

    private Map<BlockVector3, Cell> sweep(List<PathCurve.Sample> samples) {
        slice(samples.get(0), samples.get(0), 0);
        for (int i = 1; i < samples.size(); i++) {
            var a = samples.get(i - 1);
            var b = samples.get(i);
            double reach = Math.max(a.radius(), b.radius());
            double turn = Math.max(a.frame().side().distance(b.frame().side()),
                    a.frame().up().distance(b.frame().up()));
            double travel = a.center().distance(b.center()) + turn * reach + Math.abs(b.radius() - a.radius());
            int slices = Math.max(1, (int) Math.ceil(travel * 3));
            for (int step = 1; step <= slices; step++) {
                slice(a, b, (double) step / slices);
            }
        }
        return cells;
    }

    private void slice(PathCurve.Sample a, PathCurve.Sample b, double t) {
        var point = PathCurve.mix(a.center(), b.center(), t);
        var right = axis(a.frame().side(), b.frame().side(), t);
        var up = axis(a.frame().up(), b.frame().up(), t);
        double radius = a.radius() + t * (b.radius() - a.radius());
        double length = a.distance() + t * (b.distance() - a.distance());
        String material = t < 0.5 ? a.material() : b.material();
        double edge = radius == 0 ? 0 : radius + 0.45;
        int steps = (int) Math.ceil(edge * 3);
        int vertical = sheet ? 0 : steps;
        work += (long) (steps * 2 + 1) * (vertical * 2 + 1);
        if (work > MAX_SAMPLES) {
            throw new IllegalArgumentException("截面采样过多，请缩短路径或减小半径");
        }
        double step = steps == 0 ? 0 : edge / steps;
        for (int x = -steps; x <= steps; x++) {
            double u = x * step;
            var across = point.add(right.multiply(u));
            for (int y = -vertical; y <= vertical; y++) {
                double v = y * step;
                if (!sheet) {
                    double d = square ? Math.max(Math.abs(u), Math.abs(v)) : Math.hypot(u, v);
                    if (d > edge || hollow && d < Math.max(0, radius - 0.4)) {
                        continue;
                    }
                }
                var exact = y == 0 ? across : across.add(up.multiply(v));
                var p = exact.round().toBlockPoint();
                double dx = p.getX() - exact.getX();
                double dy = p.getY() - exact.getY();
                double dz = p.getZ() - exact.getZ();
                double error = dx * dx + dz * dz + (sheet ? 0.025 : 1) * dy * dy;
                var cell = new Cell(length, radius == 0 ? 0 : u / radius, x == 0, material,
                        error, b.frame().forward());
                boolean horizontal = sheet && Math.abs(up.getY()) > 0.5;
                insert(p, cell, horizontal);
            }
        }
    }

    private static Vector3 axis(Vector3 a, Vector3 b, double t) {
        var v = PathCurve.mix(a, b, t);
        return v.length() < 1e-6 ? a : v.normalize();
    }

    private void insert(BlockVector3 p, Cell next, boolean horizontal) {
        var existing = p;
        if (horizontal && !cells.containsKey(p)) {
            if (cells.containsKey(p.add(0, -1, 0))) {
                existing = p.add(0, -1, 0);
            } else if (cells.containsKey(p.add(0, 1, 0))) {
                existing = p.add(0, 1, 0);
            }
        }
        var previous = cells.get(existing);
        if (previous != null) {
            boolean centerPriority = sheet && previous.stripe != next.stripe;
            if (centerPriority ? previous.stripe : previous.error <= next.error) {
                return;
            }
            if (!existing.equals(p)) {
                cells.remove(existing);
            }
        }
        cells.put(p, next);
        Edits.checkLimit(-1, cells.size());
    }
}
