// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockTypes;
import top.aihmc.voxitect.protocol.BrushExpression;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.FluidSpread;

import java.util.ArrayList;
import java.util.List;

/** Two bounded selection tools. Their outputs go through the same preview, mask, limit and history checks. */
public final class AdvancedOps {
    public record Expression(String formula, int seed, int scale, int radius, String positive, String negative) {
        public Expression {
            if (radius < 0 || radius > 31) {
                throw new IllegalArgumentException("表达式笔刷半径为 0–31 格");
            }
        }
    }

    private static Cell cell(BlockVector3 p) {
        return new Cell(p.getX(), p.getY(), p.getZ());
    }

    private static BlockVector3 point(Cell p) {
        return BlockVector3.at(p.x(), p.y(), p.z());
    }

    private AdvancedOps() {}

    public static Edits.Preview expression(EditContext ctx, Selections.Snapshot selection, Expression formula,
                                            List<BlockVector3> points, ShapeOps.Filter filter) throws Exception {
        var expression = BrushExpression.compile(formula.formula);
        var field = new BrushField(formula.seed, formula.scale);
        var region = Selections.require(ctx, selection);
        var center = region.getCenter().toBlockPoint();
        var brush = points.isEmpty() ? null : BrushField.coverage(points, formula.radius, 1, 0, false);
        try (var edit = ctx.open()) {
            var plan = new BlockPlan(ctx, edit, selection, filter);
            plan.require("region.set");
            var positive = plan.pattern(formula.positive);
            var negative = plan.pattern(formula.negative);
            int a = 0;
            int b = 0;
            for (var p : region) {
                if (brush != null && !brush.containsKey(p)) {
                    continue;
                }
                var origin = brush == null ? center : brush.get(p).center();
                double value = expression.get(new BrushExpression.Input(cell(p), cell(origin),
                        formula.radius, field.noise(p)));
                if (value > 0) {
                    plan.put(p, positive.applyBlock(p));
                    a++;
                } else if (value < 0) {
                    plan.put(p, negative.applyBlock(p));
                    b++;
                }
            }
            return plan.offer("表达式笔刷", "选区内求值 · 正值 " + a + " 格 · 负值 " + b + " 格 · 零值保留");
        }
    }

    public static Edits.Preview fluid(EditContext ctx, Selections.Snapshot selection, FluidSpread.Options options,
                                      List<BlockVector3> points, ShapeOps.Filter filter) throws Exception {
        var region = Selections.require(ctx, selection);
        var type = options.lava() ? BlockTypes.LAVA : BlockTypes.WATER;
        var level = type.<Integer>getProperty("level");
        var sources = new ArrayList<BlockVector3>(points);
        try (var edit = ctx.open()) {
            var plan = new BlockPlan(ctx, edit, selection, filter);
            plan.require("region.set");
            if (points.isEmpty()) {
                for (var p : region) {
                    var block = plan.read(p);
                    if (block.getBlockType() == type && block.getState(level) == 0) {
                        sources.add(p);
                    }
                }
            }
            var simulation = FluidSpread.solve(sources.stream().map(AdvancedOps::cell).toList(), options, cell -> {
                var p = point(cell);
                if (!region.contains(p) || !plan.condition().test(p) || !Edits.allowed(edit, p)) {
                    return false;
                }
                var block = plan.read(p);
                return block.getBlockType().getMaterial().isAir() || block.getBlockType() == type;
            }, p -> plan.inHeight(point(p)) && plan.read(point(p)).getBlockType().getMaterial().isMovementBlocker());
            int full = 0;
            for (var item : simulation.levels().entrySet()) {
                var p = point(item.getKey());
                var previous = plan.read(p);
                int strength = item.getValue();
                if (previous.getBlockType() == type) {
                    strength = Math.min(strength, previous.getState(level));
                }
                if (strength == 0) {
                    full++;
                }
                plan.put(p, type.getDefaultState().with(level, strength).toBaseBlock());
            }
            return plan.offer(options.lava() ? "熔岩模拟" : "水流模拟", "有限扩散 " + simulation.steps() + " 步 · 源头 "
                    + full + " 格 · 仅写选区内。之后自然流动可越界，不计入本次撤销。");
        }
    }
}
