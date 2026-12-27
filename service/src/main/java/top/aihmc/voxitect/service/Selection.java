// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.IncompleteRegionException;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.regions.selector.CuboidRegionSelector;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** A cuboid stays compact. A non-cuboid is tracked by exact membership, never by its AABB alone. */
record Selection(Cell.Bounds box, Set<Cell> members) {
    static final int MAX_CELLS = 262_144;

    static Selection exact(Set<Cell> points) {
        if (points.isEmpty()) throw new IllegalArgumentException("选区不包含方块");
        var first = points.iterator().next();
        int x0 = first.x(), y0 = first.y(), z0 = first.z();
        int x1 = x0, y1 = y0, z1 = z0;
        for (var point : points) {
            x0 = Math.min(x0, point.x());
            y0 = Math.min(y0, point.y());
            z0 = Math.min(z0, point.z());
            x1 = Math.max(x1, point.x());
            y1 = Math.max(y1, point.y());
            z1 = Math.max(z1, point.z());
        }
        var bounds = new Cell(x0, y0, z0).to(new Cell(x1, y1, z1));
        checkVolume(bounds);
        return new Selection(bounds, Collections.unmodifiableSet(new LinkedHashSet<>(points)));
    }

    Selection combine(Set<Cell> incoming, String mode) {
        var points = new LinkedHashSet<Cell>();
        visit(points::add);
        switch (mode) {
            case "add" -> points.addAll(incoming);
            case "subtract" -> points.removeAll(incoming);
            case "intersect" -> points.retainAll(incoming);
            default -> throw new IllegalArgumentException("未知的选区组合方式");
        }
        return exact(points);
    }

    static Selection read(Engine engine) {
        var world = engine.peer.actor().getWorld();
        if (!engine.local.isSelectionDefined(world)) return null;
        Region region;
        try {
            region = engine.local.getSelection(world);
        } catch (IncompleteRegionException incomplete) {
            return null;
        }
        if (region instanceof ExactRegion exact) return exact.selection();
        var bounds = Engine.cell(region.getMinimumPoint()).to(Engine.cell(region.getMaximumPoint()));
        if (region instanceof CuboidRegion) return new Selection(bounds, null);
        checkVolume(bounds);
        var points = new LinkedHashSet<Cell>();
        for (var vector : region) {
            var point = Engine.cell(vector);
            if (!bounds.contains(point) || points.size() >= MAX_CELLS) throw new IllegalArgumentException("选区成员过多");
            points.add(point);
        }
        return new Selection(bounds, points);
    }

    static void checkVolume(Cell.Bounds bounds) {
        if (bounds.volume() > MAX_CELLS) throw new IllegalArgumentException("操作范围超过 " + MAX_CELLS + " 格");
    }

    static Selection select(Engine engine, Session session, Message request) {
        var a = Cell.parse(request.require("a"));
        var b = Cell.parse(request.require("b"));
        var next = a.to(b);
        var current = session.selection;
        switch (request.get("mode", "box")) {
            case "box" -> session.require("selection.pos");
            case "shift" -> {
                session.require("selection.shift");
                if (current == null || current.members != null || !next.equals(current.box.offset(
                        next.min().x() - current.box.min().x(), next.min().y() - current.box.min().y(),
                        next.min().z() - current.box.min().z()))) {
                    throw new IllegalArgumentException("请先选择需要移动的长方体");
                }
            }
            case "resize" -> {
                if (current == null || current.members != null) throw new IllegalArgumentException("只能调整长方体");
                if (!current.box.contains(next.min()) || !current.box.contains(next.max())) session.require("selection.expand");
                if (!next.contains(current.box.min()) || !next.contains(current.box.max())) session.require("selection.contract");
            }
            default -> throw new IllegalArgumentException("未知的选区操作");
        }
        checkVolume(next);
        engine.peer.check(a);
        engine.peer.check(b);
        var world = engine.peer.actor().getWorld();
        engine.local.setRegionSelector(world, new CuboidRegionSelector(world, Engine.vector(a), Engine.vector(b)));
        engine.local.dispatchCUISelection(engine.peer.actor());
        return read(engine);
    }

    static void clear(Engine engine) {
        var world = engine.peer.actor().getWorld();
        if (world.equals(engine.local.getSelectionWorld())) {
            engine.local.getRegionSelector(world).clear();
            engine.local.dispatchCUISelection(engine.peer.actor());
        }
    }

    long size() {
        return members == null ? box.volume() : members.size();
    }

    boolean contains(Cell point) {
        return members == null ? box.contains(point) : members.contains(point);
    }

    void describe(Map<String, String> fields) {
        fields.put("a", box.min().toString());
        fields.put("b", box.max().toString());
        fields.put("volume", Long.toString(size()));
        fields.put("composite", Boolean.toString(members != null));
    }

    void visit(Consumer<Cell> action) {
        checkVolume(box);
        if (members != null) {
            members.forEach(action);
            return;
        }
        for (int y = box.min().y(); y <= box.max().y(); y++) {
            for (int z = box.min().z(); z <= box.max().z(); z++) {
                for (int x = box.min().x(); x <= box.max().x(); x++) {
                    action.accept(new Cell(x, y, z));
                }
            }
        }
    }
}
