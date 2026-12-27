// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.math.Vector3;
import com.sk89q.worldedit.math.noise.PerlinNoise;
import top.aihmc.voxitect.protocol.BrushExpression;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.FluidSpread;
import top.aihmc.voxitect.protocol.Tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Both tools are always clipped to the exact server selection, regardless of client flags. */
final class Advanced {
    private Advanced() {}

    static Draft plan(Engine engine, Session session, Gesture gesture) {
        session.require("region.set");
        var selection = session.requireSelection();
        Selection.checkVolume(selection.box());
        var tool = gesture.tool();
        var draft = new Draft(engine, tool.name(), Set.of("region.set", tool.permission));
        if (tool == Tool.EXPRESSION) {
            if (session.draft != null) draft.underlay(session.draft.after);
            expression(engine, selection, gesture, draft);
        } else if (tool == Tool.FLUID) {
            fluid(engine, selection, gesture, draft);
        } else {
            throw new IllegalArgumentException("未知的高级工具");
        }
        return draft;
    }

    private static void expression(Engine engine, Selection selection, Gesture g, Draft draft) {
        var expression = BrushExpression.compile(g.message().require("formula"));
        var noise = new PerlinNoise();
        noise.setSeed(g.number("seed", 42, Integer.MIN_VALUE, Integer.MAX_VALUE));
        noise.setFrequency(1.0 / g.number("scale", 16, 1, 1024));
        noise.setOctaveCount(3);
        int radius = g.number("radius", 3, 0, 31);
        var positive = engine.parse(g.message().require("block"));
        var negative = engine.parse(g.message().require("from"));
        var box = selection.box();
        var middle = box.min().offset((box.width() - 1) / 2, (box.height() - 1) / 2, (box.length() - 1) / 2);
        var touch = centers(selection, g.points(), radius);
        selection.visit(point -> {
            var center = g.points().isEmpty() ? middle : touch.get(point);
            if (center == null) return;
            double sample = noise.noise(Vector3.at(point.x() + 0.5, point.y() + 0.5, point.z() + 0.5));
            double value = expression.get(new BrushExpression.Input(point, center, radius, sample));
            if (value != 0) draft.put(engine, point, value > 0 ? positive : negative);
        });
    }

    static Map<Cell, Cell> centers(Selection selection, List<Cell> points, int radius) {
        if (points.isEmpty()) return Map.of();
        var stroke = Geometry.stroke(points);
        long diameter = radius * 2L + 1;
        if (diameter * diameter * diameter * stroke.size() > 1_000_000) {
            throw new IllegalArgumentException("笔迹范围过大，请缩短笔迹或减小半径");
        }
        var centers = new LinkedHashMap<Cell, Cell>();
        for (var center : stroke) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    for (int x = -radius; x <= radius; x++) {
                        int distance = x * x + y * y + z * z;
                        if (distance > radius * radius) continue;
                        var point = center.offset(x, y, z);
                        if (!selection.contains(point)) continue;
                        var previous = centers.get(point);
                        if (previous == null || distance < squared(point, previous)) centers.put(point, center);
                    }
                }
            }
        }
        return centers;
    }

    private static int squared(Cell a, Cell b) {
        int dx = a.x() - b.x(), dy = a.y() - b.y(), dz = a.z() - b.z();
        return dx * dx + dy * dy + dz * dz;
    }

    private static void fluid(Engine engine, Selection selection, Gesture g, Draft draft) {
        var options = new FluidSpread.Options(g.flag("lava"), g.number("steps", 4, 1, 64),
                g.number("reach", 7, 1, 7), g.flag("source"), g.flag("renew"), g.flag("supported"));
        var world = engine.peer.actor().getWorld();
        var type = engine.parse(options.lava() ? "lava" : "water").getBlockType();
        var level = type.<Integer>getProperty("level");
        var sources = new ArrayList<>(g.points());
        if (sources.isEmpty()) {
            selection.visit(point -> {
                var block = draft.read(engine, point);
                if (block.getBlockType().equals(type) && block.getState(level) == 0) sources.add(point);
            });
        }
        var simulation = FluidSpread.solve(sources, options, point -> {
            if (!selection.contains(point) || !draft.allows(point)) return false;
            var block = draft.read(engine, point).getBlockType();
            return block.equals(type) || block.getMaterial().isAir();
        }, p -> p.y() >= world.getMinY() && draft.read(engine, p).getBlockType().getMaterial().isMovementBlocker());
        for (var entry : simulation.levels().entrySet()) {
            var point = entry.getKey();
            var old = draft.read(engine, point);
            int strength = entry.getValue();
            if (old.getBlockType().equals(type)) strength = Math.min(strength, old.getState(level));
            draft.put(engine, point, type.getDefaultState().with(level, strength));
        }
        draft.detail = " · 扩散 " + simulation.steps() + " 步，后续自然流动可越界且不计入撤销";
    }
}
