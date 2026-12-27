// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.world.block.BlockState;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Tool;

import java.util.LinkedHashSet;
import java.util.Set;

final class Painting {
    private static final int MAX_WORK = 1_000_000;
    private final Engine engine;
    private final Session session;
    private final Gesture g;
    private final Draft draft;
    private final Tool tool;
    private final Selection within;
    private final int radius;
    private final int seed;
    private final int chance;

    Painting(Engine engine, Session session, Gesture gesture) {
        this.engine = engine;
        this.session = session;
        g = gesture;
        tool = g.tool();
        within = g.flag("within") ? session.requireSelection() : null;
        radius = g.number("radius", 0, 0, 32);
        seed = g.number("seed", 42, Integer.MIN_VALUE, Integer.MAX_VALUE);
        chance = g.number("chance", 100, 0, 100);
        draft = new Draft(engine, tool.name(), Set.of(tool.permission));
        if (tool.stroke() && session.draft != null) draft.underlay(session.draft.after);
    }

    Draft plan() {
        switch (tool) {
            case DRAW, ERASE, PAINT, GRADIENT, NOISE, LINE, PATH, SCATTER, SCULPT -> paint();
            case FLOOD -> flood();
            case RAISE, LEVEL, SLOPE, SMOOTH -> terrain();
            case ROAD -> road();
            case WALLS, HOLLOW -> structure();
            default -> throw new IllegalArgumentException("不支持的绘制工具");
        }
        return draft;
    }

    private boolean inside(Cell p) {
        var world = engine.peer.actor().getWorld();
        return p.y() >= world.getMinY() && p.y() <= world.getMaxY() && (within == null || within.contains(p));
    }

    private BlockState primary() {
        return engine.parse(g.message().require("block"));
    }

    private Set<Cell> coverage(boolean sphere, boolean terrain) {
        var line = tool == Tool.PATH ? Geometry.path(g.points(), g.curve()) : Geometry.stroke(g.points());
        int diameter = radius * 2 + 1;
        if ((long) diameter * diameter * (sphere ? diameter : 1) * line.size() > MAX_WORK) {
            throw new IllegalArgumentException("笔迹范围过大，请缩短笔迹或减小半径");
        }
        var points = new LinkedHashSet<Cell>();
        int up = sphere ? radius : 0;
        for (var center : line) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    for (int dy = -up; dy <= up; dy++) {
                        if (dx * dx + dy * dy + dz * dz > radius * radius) continue;
                        var p = center.offset(dx, dy, dz);
                        if (!inside(p) || Geometry.noise(p, seed) * 100 >= chance) continue;
                        if (terrain) p = new Cell(p.x(), g.first().y(), p.z());
                        points.add(p);
                        if (points.size() > Selection.MAX_CELLS) throw new IllegalArgumentException("笔刷覆盖范围过大");
                    }
                }
            }
        }
        return points;
    }

    private void paint() {
        var material = tool == Tool.ERASE ? engine.parse("air") : primary();
        var second = tool == Tool.NOISE || tool == Tool.GRADIENT ? engine.parse(g.message().require("from")) : material;
        for (var point : coverage(tool == Tool.SCULPT || tool == Tool.PATH, false)) {
            boolean alternate = switch (tool) {
                case NOISE -> Geometry.noise(point, seed ^ 31) < 0.5;
                case GRADIENT -> Geometry.noise(point, seed ^ 31) < fraction(point);
                default -> false;
            };
            draft.put(engine, point, alternate ? second : material);
        }
    }

    private double fraction(Cell p) {
        var a = g.first();
        var b = g.last();
        double dx = b.x() - a.x(), dz = b.z() - a.z();
        double distance = dx * dx + dz * dz;
        if (distance == 0) throw new IllegalArgumentException("请在水平方向拖动");
        return Math.max(0, Math.min(1, ((p.x() - a.x()) * dx + (p.z() - a.z()) * dz) / distance));
    }

    private void flood() {
        var material = primary();
        var start = draft.read(engine, g.first()).toImmutableState();
        var cells = Shapes.connected(g.first(),
                p -> inside(p) && draft.read(engine, p).toImmutableState().equals(start), 16384);
        for (var p : cells) draft.put(engine, p, material);
    }

    private void structure() {
        var selected = session.requireSelection();
        var material = tool == Tool.HOLLOW ? engine.parse("air") : primary();
        selected.visit(p -> {
            boolean side = !selected.contains(p.offset(1, 0, 0)) || !selected.contains(p.offset(-1, 0, 0))
                    || !selected.contains(p.offset(0, 0, -1)) || !selected.contains(p.offset(0, 0, 1));
            boolean interior = !side && selected.contains(p.offset(0, 1, 0)) && selected.contains(p.offset(0, -1, 0));
            if (tool == Tool.HOLLOW ? interior : side) draft.put(engine, p, material);
        });
    }

    private void road() {
        var pavement = engine.parse("minecraft:gray_concrete");
        var line = engine.parse("minecraft:white_concrete");
        Geometry.road(g.points(), g.curve(), 9).forEach((p, column) -> {
            if (inside(p)) draft.put(engine, p, column.across() == 4 ? line : pavement);
        });
    }

    private Cell surface(Cell center) {
        for (int dy = 12; dy >= -12; dy--) {
            var point = center.offset(0, dy, 0);
            if (inside(point) && !draft.read(engine, point).getBlockType().getMaterial().isAir()) return point;
        }
        return null;
    }

    private int average(Cell point) {
        int sum = 0, count = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                var top = surface(point.offset(dx, 0, dz));
                if (top != null) {
                    sum += top.y();
                    count++;
                }
            }
        }
        return count == 0 ? point.y() : (int) Math.round((double) sum / count);
    }

    private void terrain() {
        int height = g.number("height", 1, -12, 12);
        var air = engine.parse("air");
        var footprint = coverage(false, true);
        if (footprint.size() > (tool == Tool.SMOOTH ? 4096 : 8192)) {
            throw new IllegalArgumentException("单笔处理的地形过大");
        }
        for (var column : footprint) {
            var top = surface(column);
            if (top == null) continue;
            int target = switch (tool) {
                case RAISE -> top.y() + height;
                case LEVEL -> g.first().y();
                case SLOPE -> (int) Math.round(g.first().y() + fraction(top) * (g.last().y() - g.first().y() + height));
                case SMOOTH -> average(top);
                default -> throw new IllegalArgumentException("无效地形工具");
            };
            if (Math.abs(top.y() - target) > 24) throw new IllegalArgumentException("地形高度差过大");
            var original = draft.read(engine, top);
            if (original.hasNbtData()) continue;
            for (int y = Math.min(target, top.y()) + 1; y <= Math.max(target, top.y()); y++) {
                var p = new Cell(top.x(), y, top.z());
                if (inside(p) && !draft.read(engine, p).hasNbtData()) {
                    draft.put(engine, p, y > target ? air : original.toImmutableState());
                }
            }
        }
    }
}
