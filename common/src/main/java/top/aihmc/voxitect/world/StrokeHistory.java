// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BaseBlock;
import top.aihmc.voxitect.service.BlockValues;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Server-thread brush deltas. Only the merged result is offered to WorldEdit. */
public final class StrokeHistory {
    public record State(Edits.Preview preview, int cursor, int size) {}
    private record Step(String name, Map<BlockVector3, Edits.Change> changes,
                        Map<BlockVector3, BaseBlock> observed, Edits.Operation validate, long buildGesture) {}

    private final List<Step> steps = new ArrayList<>();
    private int cursor;
    private Map<BlockVector3, Edits.Change> merged = Map.of();
    private Map<BlockVector3, Edits.Change> underlay;
    private int base;
    private long gesture;

    boolean drawing() {
        return underlay != null;
    }

    BaseBlock read(BlockVector3 point, BaseBlock original) {
        var change = drawing() ? underlay.get(point) : null;
        return change == null ? original : change.after();
    }

    public State draw(EditContext ctx, WorldAccess.Task<Edits.Preview> task) throws Exception {
        return drawBuild(ctx, 0, task);
    }

    /** Changing a build option reprojects the current gesture over the preceding strokes. */
    public State drawBuild(EditContext ctx, long buildGesture, WorldAccess.Task<Edits.Preview> task) throws Exception {
        boolean revise = buildGesture != 0 && cursor == steps.size() && cursor > 0
                && steps.get(cursor - 1).buildGesture == buildGesture;
        base = revise ? cursor - 1 : cursor;
        gesture = buildGesture;
        underlay = revise ? combine(steps.subList(0, base)) : merged;
        try {
            return new State(task.run(ctx), cursor, steps.size());
        } finally {
            underlay = null;
        }
    }

    Edits.Preview append(EditContext ctx, String name, String note, Map<BlockVector3, Edits.Change> changes,
                         Map<BlockVector3, BaseBlock> observed, Edits.Operation validate) {
        var active = new ArrayList<>(steps.subList(0, base));
        if (!changes.isEmpty()) {
            active.add(new Step(name, changes, observed, validate, gesture));
        }
        var result = publish(ctx, active, name, note);
        if (base != cursor || !changes.isEmpty()) {
            steps.clear();
            steps.addAll(active);
            cursor = steps.size();
        }
        return result;
    }

    public State move(EditContext ctx, boolean redo) {
        int next = cursor + (redo ? 1 : -1);
        Edits.check(next >= 0 && next <= steps.size());
        var preview = publish(ctx, steps.subList(0, next), steps.get(Math.max(0, next - 1)).name, "");
        cursor = next;
        return new State(preview, cursor, steps.size());
    }

    private static Map<BlockVector3, Edits.Change> combine(List<Step> active) {
        var result = new LinkedHashMap<BlockVector3, Edits.Change>();
        long count = 0;
        for (var step : active) {
            count += step.changes.size();
            if (count > Selections.MAX_CELLS * 2L) {
                throw new IllegalArgumentException("笔迹过多，请先确认或撤销部分笔迹");
            }
            step.changes.forEach((point, change) -> {
                var last = result.get(point);
                var original = last == null ? change.before() : last.before();
                if (BlockValues.same(original, change.after())) {
                    result.remove(point);
                } else {
                    result.put(point, new Edits.Change(original, change.after()));
                }
            });
        }
        return result;
    }

    private Edits.Preview publish(EditContext ctx, List<Step> active, String name, String note) {
        var result = combine(active);
        var frozen = List.copyOf(active);
        var observed = new LinkedHashMap<BlockVector3, BaseBlock>();
        for (var step : frozen) {
            step.observed.forEach((point, block) -> {
                var original = observed.putIfAbsent(point, block);
                Edits.check(original == null || original.equals(block));
            });
        }
        var preview = ctx.edits().offer(ctx, name, result.size(), result, observed, 0, active.size() + " 笔 " + note,
                (current, writer) -> {
                    for (var step : frozen) {
                        step.validate.perform(current, writer);
                    }
                    for (var entry : result.entrySet()) {
                        writer.setBlock(entry.getKey(), entry.getValue().after());
                    }
                });
        merged = result;
        return preview;
    }

    public void clear() {
        steps.clear();
        cursor = 0;
        merged = Map.of();
    }
}
