// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Synchronous finite propagation. The solver reads a floor under the domain but never outputs outside it. */
public final class FluidSpread {
    private static final List<Cell> HORIZONTAL = List.of(new Cell(1, 0, 0),
            new Cell(-1, 0, 0), new Cell(0, 0, 1), new Cell(0, 0, -1));
    private static final int FALLING = 8;

    public record Options(boolean lava, int steps, int reach, boolean source, boolean renew, boolean supported) {
        public Options {
            if (steps < 1 || steps > 64 || reach < 1 || reach > 7) {
                throw new IllegalArgumentException("流体步数 1–64，横向衰减上限 1–7");
            }
        }
    }

    public record Result(Map<Cell, Integer> levels, int steps) {}

    private FluidSpread() {}

    public static Result solve(List<Cell> sources, Options options,
                               Predicate<Cell> open, Predicate<Cell> solid) {
        var levels = new LinkedHashMap<Cell, Integer>();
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
                var below = p.offset(0, -1, 0);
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
                    var q = p.offset(direction.x(), 0, direction.z());
                    if (open.test(q)) {
                        next.merge(q, spread, Math::min);
                    }
                }
            }
            if (next.size() > 262_144) {
                throw new IllegalArgumentException("流体模拟覆盖范围过大");
            }
            if (levels.equals(next)) {
                break;
            }
            levels = next;
            steps++;
        }
        return new Result(levels, steps);
    }

    private static int neighbours(Cell point, Map<Cell, Integer> levels) {
        int count = 0;
        for (var delta : HORIZONTAL) {
            if (levels.getOrDefault(point.offset(delta.x(), 0, delta.z()), -1) == 0) {
                count++;
            }
        }
        return count;
    }
}
