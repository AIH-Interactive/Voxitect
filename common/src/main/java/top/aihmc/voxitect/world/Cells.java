// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** A member is a location. Air and holes are distinct even when their surrounding bounds coincide. */
public record Cells(Set<BlockVector3> members, Box bounds) {
    public enum Combine { REPLACE, ADD, SUBTRACT, INTERSECT }

    public static final int MAX_CONNECTED = 65_536;
    static final List<BlockVector3> SIDES = List.of(
            BlockVector3.at(1, 0, 0), BlockVector3.at(-1, 0, 0),
            BlockVector3.at(0, 1, 0), BlockVector3.at(0, -1, 0),
            BlockVector3.at(0, 0, 1), BlockVector3.at(0, 0, -1));

    public static Cells of(Iterable<BlockVector3> points) {
        var members = new LinkedHashSet<BlockVector3>();
        BlockVector3 min = null;
        BlockVector3 max = null;
        for (var p : points) {
            if (members.add(p)) {
                min = min == null ? p : min.getMinimum(p);
                max = max == null ? p : max.getMaximum(p);
                if (members.size() > Selections.MAX_CELLS) {
                    throw new IllegalArgumentException("选中格数超过 " + Selections.MAX_CELLS);
                }
            }
        }
        return new Cells(Collections.unmodifiableSet(members), min == null ? null : checkBounds(min, max));
    }

    static Box checkBounds(BlockVector3 min, BlockVector3 max) {
        Box box = new Box(min, max);
        if (box.volume() > Selections.MAX_CELLS) {
            throw new IllegalArgumentException("选区外框超过 " + Selections.MAX_CELLS + " 格，请缩小范围");
        }
        return box;
    }

    public Cells combine(Cells incoming, Combine operation) {
        if (operation == Combine.REPLACE) {
            return incoming;
        }
        var result = new LinkedHashSet<>(members);
        switch (operation) {
            case ADD -> result.addAll(incoming.members);
            case SUBTRACT -> result.removeAll(incoming.members);
            case INTERSECT -> result.retainAll(incoming.members);
            default -> throw new IllegalArgumentException("未识别的组合模式");
        }
        return of(result);
    }

    public static Cells connected(BlockVector3 seed, int gap, int limit, Predicate<BlockVector3> matches) {
        return connected(seed, gap, limit, false, matches);
    }

    static Cells connected(BlockVector3 seed, int gap, int limit, boolean horizontalOnly, Predicate<BlockVector3> matches) {
        if (gap < 0 || gap > 3 || limit < 1 || limit > MAX_CONNECTED) {
            throw new IllegalArgumentException("间隔为 0 至 3 格，连通上限为 1 至 " + MAX_CONNECTED);
        }
        if (!matches.test(seed)) {
            return of(List.of());
        }
        var visited = new LinkedHashSet<BlockVector3>();
        var queue = new ArrayDeque<BlockVector3>();
        visited.add(seed);
        queue.add(seed);
        var min = seed;
        var max = seed;
        while (!queue.isEmpty()) {
            var point = queue.removeFirst();
            for (var step : SIDES) {
                if (horizontalOnly && step.getY() != 0) {
                    continue;
                }
                var next = point;
                for (int i = 0; i <= gap; i++) {
                    next = next.add(step);
                    if (visited.contains(next)) {
                        break;
                    }
                    if (matches.test(next)) {
                        if (visited.size() >= limit) {
                            throw new IllegalArgumentException("超出连通传播上限 " + limit + "，未截断选区");
                        }
                        min = min.getMinimum(next);
                        max = max.getMaximum(next);
                        checkBounds(min, max);
                        visited.add(next);
                        queue.addLast(next);
                        break;
                    }
                }
            }
        }
        return of(visited);
    }

    public static Cells stroke(List<BlockVector3> points) {
        of(points); // Bound the traversal before interpolating a long stroke.
        var selected = new LinkedHashSet<BlockVector3>();
        BlockVector3 previous = null;
        long work = 0;
        for (var p : points) {
            if (previous != null) {
                var d = p.subtract(previous);
                int steps = Math.max(Math.max(Math.abs(d.getX()), Math.abs(d.getY())), Math.abs(d.getZ()));
                work += steps;
                if (work > Selections.MAX_CELLS) {
                    throw new IllegalArgumentException("笔迹过长，请分段操作");
                }
                for (int i = 1; i < steps; i++) {
                    double t = (double) i / steps;
                    selected.add(previous.add((int) Math.round(d.getX() * t),
                            (int) Math.round(d.getY() * t), (int) Math.round(d.getZ() * t)));
                }
            }
            selected.add(p);
            previous = p;
        }
        return of(selected);
    }
}
