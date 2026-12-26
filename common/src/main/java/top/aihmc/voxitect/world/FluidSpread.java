package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Synchronous finite propagation. The solver reads a floor under the domain but never outputs outside it. */
final class FluidSpread {
    private static final List<BlockVector3> HORIZONTAL = List.of(BlockVector3.at(1, 0, 0),
            BlockVector3.at(-1, 0, 0), BlockVector3.at(0, 0, 1), BlockVector3.at(0, 0, -1));
    private static final int FALLING = 8;

    record Result(Map<BlockVector3, Integer> levels, int steps) {}

    private FluidSpread() {}

    static Result solve(List<BlockVector3> sources, AdvancedOps.Fluid options,
                        Predicate<BlockVector3> open, Predicate<BlockVector3> solid) {
        var levels = new LinkedHashMap<BlockVector3, Integer>();
        for (var source : sources) {
            if (open.test(source)) {
                levels.put(source, options.source() ? 0 : 1);
            }
        }
        if (levels.isEmpty()) {
            throw new IllegalArgumentException("选区内没有可用起点，请在空气中布点或读取已有源头");
        }
        int work = 0;
        int steps = 0;
        for (int i = 0; i < options.steps(); i++) {
            work += levels.size();
            if (work > 4_194_304) {
                throw new IllegalArgumentException("流体计算量超限，请缩小选区或减少步数");
            }
            var next = new LinkedHashMap<>(levels);
            for (var e : levels.entrySet()) {
                var p = e.getKey();
                int level = e.getValue();
                var below = p.add(0, -1, 0);
                boolean floor = solid.test(below) || levels.getOrDefault(below, -1) == 0;
                if (open.test(below)) {
                    next.merge(below, FALLING, Math::min);
                }
                if (options.supported() && !floor) {
                    continue;
                }
                if (level != 0 && options.renew() && !options.lava() && floor && neighbours(p, levels) >= 2) {
                    next.put(p, 0);
                }
                int spread = (level >= FALLING ? 0 : level) + (options.lava() ? 2 : 1);
                if (spread > options.reach()) {
                    continue;
                }
                for (var direction : HORIZONTAL) {
                    var q = p.add(direction);
                    if (open.test(q)) {
                        next.merge(q, spread, Math::min);
                    }
                }
            }
            Edits.checkLimit(-1, next.size());
            if (levels.equals(next)) {
                break;
            }
            levels = next;
            steps++;
        }
        return new Result(levels, steps);
    }

    private static int neighbours(BlockVector3 point, Map<BlockVector3, Integer> levels) {
        int count = 0;
        for (var delta : HORIZONTAL) {
            if (levels.getOrDefault(point.add(delta), -1) == 0) {
                count++;
            }
        }
        return count;
    }
}
