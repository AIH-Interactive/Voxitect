// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.math.Vector2;
import com.sk89q.worldedit.math.Vector3;
import com.sk89q.worldedit.regions.ConvexPolyhedralRegion;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.CylinderRegion;
import com.sk89q.worldedit.regions.EllipsoidRegion;
import com.sk89q.worldedit.regions.Polygonal2DRegion;
import com.sk89q.worldedit.regions.Region;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.Tool;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Predicate;

final class Shapes {
    private Shapes() {}

    private static Region geometry(Engine engine, Gesture g) {
        var world = engine.peer.actor().getWorld();
        var a = g.first();
        var b = g.last();
        int dx = Math.abs(a.x() - b.x());
        int dy = Math.abs(a.y() - b.y());
        int dz = Math.abs(a.z() - b.z());
        int above = g.number("above", 0, 0, 256);
        int below = g.number("below", 0, 0, 256);
        return switch (g.tool()) {
            case BOX -> new CuboidRegion(world, Engine.vector(a), Engine.vector(b));
            case CYLINDER -> {
                if (dx == 0 && dz == 0) throw new IllegalArgumentException("圆柱半径不能为零");
                var radii = Vector2.at(dx == 0 ? dz : dx, dz == 0 ? dx : dz);
                yield new CylinderRegion(world, Engine.vector(a), radii,
                        Math.min(a.y(), b.y()) - below, Math.max(a.y(), b.y()) + above);
            }
            case ELLIPSOID -> new EllipsoidRegion(world, Engine.vector(a),
                    Vector3.at(Math.max(1, dx), Math.max(1, dy + above), Math.max(1, dz)));
            case POLYGON, LASSO -> {
                var outline = g.points().stream().map(Engine::vector).map(v -> v.toBlockVector2()).toList();
                if (outline.stream().distinct().count() < 3) throw new IllegalArgumentException("请圈出至少三个水平顶点");
                yield new Polygonal2DRegion(world, outline, a.y() - below, a.y() + above);
            }
            case CONVEX -> {
                if (g.points().size() > 128) throw new IllegalArgumentException("凸体顶点过多");
                var hull = new ConvexPolyhedralRegion(world);
                for (var point : g.points()) hull.addVertex(Engine.vector(point));
                if (!hull.isDefined()) throw new IllegalArgumentException("请至少添加四个不共面的顶点");
                yield hull;
            }
            default -> throw new IllegalArgumentException("不支持的几何选区");
        };
    }

    static Set<Cell> connected(Cell seed, Predicate<Cell> matches, int limit) {
        var visited = new HashSet<Cell>();
        var cells = new LinkedHashSet<Cell>();
        var queue = new ArrayDeque<Cell>();
        queue.add(seed);
        while (!queue.isEmpty()) {
            var p = queue.removeFirst();
            if (!visited.add(p) || !matches.test(p)) continue;
            if (cells.size() == limit) throw new IllegalArgumentException("连通范围过大，请先缩小选区");
            cells.add(p);
            queue.add(p.offset(-1, 0, 0));
            queue.add(p.offset(1, 0, 0));
            queue.add(p.offset(0, -1, 0));
            queue.add(p.offset(0, 1, 0));
            queue.add(p.offset(0, 0, -1));
            queue.add(p.offset(0, 0, 1));
        }
        return cells;
    }

    private static Set<Cell> points(Engine engine, Session session, Gesture gesture) {
        var world = engine.peer.actor().getWorld();
        switch (gesture.tool()) {
            case TRACE -> {
                int below = gesture.number("below", 0, 0, 128);
                int above = gesture.number("above", 0, 0, 128);
                var points = new LinkedHashSet<Cell>();
                for (var point : Geometry.stroke(gesture.points())) {
                    for (int y = -below; y <= above; y++) {
                        points.add(point.offset(0, y, 0));
                        if (points.size() > Selection.MAX_CELLS) throw new IllegalArgumentException("手绘选区过大");
                    }
                }
                return points;
            }
            case WAND -> {
                session.require("analysis.distr");
                var seed = gesture.first();
                var original = world.getBlock(Engine.vector(seed));
                boolean exact = !gesture.flag(Tool.FEATURE) || gesture.flag("exact");
                var cells = Cells.connected(Engine.vector(seed), gesture.number("gap", 0, 0, 3),
                        gesture.number("limit", 16384, 1, Cells.MAX_CONNECTED), gesture.flag("horizontal"), vector -> {
                    var p = Engine.cell(vector);
                    if (p.y() < world.getMinY() || p.y() > world.getMaxY()) return false;
                    if (gesture.flag("within") && !session.requireSelection().contains(p)) return false;
                    engine.peer.check(p);
                    var candidate = world.getBlock(vector);
                    return exact ? candidate.equals(original) : candidate.getBlockType().equals(original.getBlockType());
                });
                var points = new LinkedHashSet<Cell>();
                cells.members().forEach(p -> points.add(Engine.cell(p)));
                return points;
            }
            case FILTER -> {
                session.require("analysis.distr");
                var wanted = engine.parse(gesture.message().require("block")).getBlockType();
                var filtered = new LinkedHashSet<Cell>();
                session.requireSelection().visit(p -> {
                    engine.peer.check(p);
                    if (world.getBlock(Engine.vector(p)).getBlockType().equals(wanted)) filtered.add(p);
                });
                return filtered;
            }
            default -> {
                var region = geometry(engine, gesture);
                var bounds = Engine.cell(region.getMinimumPoint()).to(Engine.cell(region.getMaximumPoint()));
                Selection.checkVolume(bounds);
                if (gesture.points().size() * bounds.volume() > 12_000_000) {
                    throw new IllegalArgumentException("选区过大，请减少顶点或缩小范围");
                }
                var result = new LinkedHashSet<Cell>();
                for (var position : region) {
                    var p = Engine.cell(position);
                    engine.peer.check(p);
                    result.add(p);
                }
                return result;
            }
        }
    }

    static Selection apply(Engine engine, Session session, Message request) {
        var gesture = Gesture.read(engine, session, request);
        if (gesture.tool().group != Tool.Group.SELECT) throw new IllegalArgumentException("操作类型不匹配");
        var mode = request.get("combine", "replace");
        if (gesture.tool() == Tool.BOX && mode.equals("replace")) {
            return Selection.select(engine, session, Message.of(Message.Op.SELECT, 0, 0, 0,
                    java.util.Map.of("a", gesture.first().toString(), "b", gesture.last().toString())));
        }
        var incoming = points(engine, session, gesture);
        if (gesture.flag("filterEnabled")) {
            session.require("analysis.distr");
            var predicate = BlockFilter.compile(engine, request, p -> {
                engine.peer.check(Engine.cell(p));
                return engine.peer.actor().getWorld().getFullBlock(p);
            });
            incoming.removeIf(point -> !predicate.test(Engine.vector(point)));
        }
        var selected = mode.equals("replace") ? Selection.exact(incoming) : session.requireSelection().combine(incoming, mode);
        selected.visit(engine.peer::check);
        var world = engine.peer.actor().getWorld();
        engine.local.setRegionSelector(world, new ExactSelector(world, selected));
        engine.local.dispatchCUISelection(engine.peer.actor());
        return selected;
    }
}
