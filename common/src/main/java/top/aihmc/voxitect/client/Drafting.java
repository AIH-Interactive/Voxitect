// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Construction;
import top.aihmc.voxitect.protocol.Construction.Cap;
import top.aihmc.voxitect.protocol.Construction.Plane;
import top.aihmc.voxitect.protocol.PathPoints;

/** Ephemeral per-screen drafting state. No WorldEdit classes on the remote client path. */
final class Drafting {
    enum Mode { NONE, MEASURE, WALL, PRISM }

    final List<Cell> points = new ArrayList<>();
    private final List<Cell> redo = new ArrayList<>();
    Mode mode = Mode.NONE;
    Plane plane = Plane.Y;
    int layer = 64;
    boolean locked, reverse, planar;
    boolean open;
    FloorSlice slice;
    int low = 64, high = 67;
    int height = 4, thickness = 1, alignment;
    Cap cap = Cap.FLAT;
    boolean closed, bezier;
    Vec3 focus;
    String message = "";
    String miss = "";

    static Cell cell(Vec3 p) {
        if (p == null || !Double.isFinite(p.x + p.y + p.z) || p.x < -29999999 || p.x >= 30000000
                || p.z < -29999999 || p.z >= 30000000 || p.y < -65536 || p.y >= 65536) return null;
        return new Cell((int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z));
    }

    static Vec3 center(Cell p) {
        return new Vec3(p.x() + 0.5, p.y() + 0.5, p.z() + 0.5);
    }

    static Cell.Bounds bounds(List<Cell> nodes) {
        if (nodes.isEmpty()) return null;
        Cell min = nodes.get(0), max = min;
        for (var p : nodes) {
            min = min.to(p).min();
            max = max.to(p).max();
        }
        return new Cell.Bounds(min, max);
    }

    Cell.Bounds bounds() {
        return bounds(points);
    }

    Cell normal() {
        return plane.cell(0, 0, reverse ? -1 : 1);
    }

    Vec3 onLayer(Vec3 p) {
        return switch (plane) {
            case X -> new Vec3(layer + 0.5, p.y, p.z);
            case Y -> new Vec3(p.x, layer + 0.5, p.z);
            case Z -> new Vec3(p.x, p.y, layer + 0.5);
        };
    }

    ViewRay.Hit reject(String reason) {
        miss = reason;
        return null;
    }

    boolean drawing() {
        return mode != Mode.NONE;
    }

    void begin(Mode next) {
        mode = next;
        if (next == Mode.WALL || next == Mode.PRISM) locked = true;
        message = "";
    }

    void point(Cell point) {
        if (point == null) return;
        if (points.size() >= PathPoints.LIMIT) {
            message = "控制点达到上限，请分段绘制";
        } else if (points.contains(point)) {
            message = "重复顶点，闭合请使用闭合开关";
        } else {
            points.add(point);
            redo.clear();
            message = "";
        }
    }

    void step(boolean forward) {
        var source = forward ? redo : points;
        var target = forward ? points : redo;
        if (!source.isEmpty()) target.add(source.remove(source.size() - 1));
        message = "";
    }

    void moveToLayer() {
        var shifted = points.stream().map(p -> plane.cell(plane.u(p), plane.v(p), layer)).toList();
        if (shifted.stream().distinct().count() != points.size()) {
            message = "投影后有重合点，请调整轮廓";
            return;
        }
        clear();
        points.addAll(shifted);
        locked = true;
    }

    void clear() {
        points.clear();
        redo.clear();
        message = "";
    }

    boolean escape() {
        if (!drawing()) return false;
        if (points.isEmpty()) begin(Mode.NONE);
        else clear();
        return true;
    }

    Construction shape() {
        if (mode != Mode.WALL && mode != Mode.PRISM) throw new IllegalArgumentException("请选择墙体或拉伸");
        if (!locked || points.stream().anyMatch(p -> plane.layer(p) != layer)) {
            throw new IllegalArgumentException("控制点与当前工作面不一致，请恢复原平面或清空重绘");
        }
        boolean wall = mode == Mode.WALL;
        return new Construction(wall, plane, points, reverse ? -height : height, wall ? thickness : 1,
                !wall || closed, alignment, cap, wall && bezier);
    }

    double length(boolean loop) {
        double length = 0;
        for (int i = 1; i < points.size(); i++) length += center(points.get(i - 1)).distanceTo(center(points.get(i)));
        if (loop && points.size() > 2) length += center(points.get(0)).distanceTo(center(points.get(points.size() - 1)));
        return length;
    }

    double area() {
        long twice = 0;
        for (int i = 0; i < points.size(); i++) {
            var a = points.get(i);
            var b = points.get((i + 1) % points.size());
            twice += (long) plane.u(a) * plane.v(b) - (long) plane.u(b) * plane.v(a);
        }
        return Math.abs(twice) / 2.0;
    }
}
