// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Immutable per-stroke deltas. Rebuilding the cursor never reads a later version of the world. */
final class Strokes {
    private final List<Draft> steps = new ArrayList<>();
    private int cursor;

    int cursor() {
        return cursor;
    }

    int size() {
        return steps.size();
    }

    Draft append(Engine engine, Draft layer) {
        layer.underlay(java.util.Map.of());
        if (cursor >= 128) throw new IllegalArgumentException("请先确认或取消这 128 笔");
        var visible = steps.subList(0, cursor);
        var next = new ArrayList<>(visible);
        next.add(layer);
        var merged = collapse(engine, next);
        steps.subList(cursor, steps.size()).clear();
        steps.add(layer);
        cursor++;
        return merged;
    }

    Draft move(Engine engine, boolean redo) {
        int next = cursor + (redo ? 1 : -1);
        if (next < 0 || next > steps.size()) throw new IllegalArgumentException("没有更多预览步骤");
        var merged = collapse(engine, steps.subList(0, next));
        cursor = next;
        return merged;
    }

    private Draft collapse(Engine engine, List<Draft> active) {
        Set<String> permissions = new HashSet<>();
        int reads = 0;
        for (var step : active) {
            reads += step.before.size();
            permissions.addAll(step.permissions);
        }
        if (reads > 524288) throw new IllegalArgumentException("累计笔迹过多，请分次确认");
        String tool = active.isEmpty() ? steps.get(0).tool : active.get(active.size() - 1).tool;
        var result = new Draft(engine, tool, permissions);
        for (var step : active) result.merge(step);
        return result;
    }

    void clear() {
        cursor = 0;
        steps.clear();
    }
}
