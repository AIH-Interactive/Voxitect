// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.convolution.GaussianKernel;
import com.sk89q.worldedit.math.convolution.HeightMapFilter;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockTypes;

import java.util.LinkedHashMap;
import java.util.Map;

/** Terrain tools operate on column tops. They never rewrite the space underneath a supported surface. */
final class TerrainBrush {
    private static final HeightMapFilter SMOOTH = smoothingFilter();

    private static HeightMapFilter smoothingFilter() {
        // WE 7.2's finite kernel sums to ~0.779. Normalize it so level ground stays at its world Y.
        float[] weights = new GaussianKernel(1, 1).getKernelData(new float[9]);
        double total = 0;
        for (float weight : weights) total += weight;
        for (int i = 0; i < weights.length; i++) {
            weights[i] /= total;
        }
        return new HeightMapFilter(3, 3, weights);
    }

    private TerrainBrush() {}

    static String apply(BlockPlan plan, Region region, BrushOps.Request request,
                        Map<BlockVector3, BrushField.Touch> coverage) {
        var stroke = request.stroke();
        var shape = request.shape();
        var a = stroke.first();
        var b = stroke.last();
        if (request.mode() == BrushOps.Mode.SLOPE && !shape.cone() && a.withY(0).equals(b.withY(0))) {
            throw new IllegalArgumentException("请拖出斜坡的水平朝向");
        }
        var surfaces = new LinkedHashMap<BlockVector3, BlockVector3>();
        int range = Math.max(2, stroke.radius());
        for (var e : coverage.entrySet()) {
            var center = e.getValue().center();
            for (int y = center.getY() + range; y >= center.getY() - range; y--) {
                var p = e.getKey().withY(y);
                if (plan.inHeight(p) && terrain(plan.read(p))) {
                    if ((region == null || region.contains(p)) && plan.read(p).getNbtData() == null) {
                        surfaces.put(e.getKey(), p);
                    }
                    break;
                }
            }
        }
        int protectedColumns = 0;
        for (var e : surfaces.entrySet()) {
            var p = e.getValue();
            var touch = coverage.get(e.getKey());
            int target = switch (request.mode()) {
                case RAISE -> p.getY() + shape.height();
                case LEVEL -> a.getY() + shape.height();
                case SLOPE -> {
                    double t = shape.cone() ? Math.max(0, 1 - touch.distance() / Math.max(1, stroke.radius()))
                            : BrushField.along(e.getKey(), a.withY(0), b.withY(0));
                    int end = shape.cone() ? a.getY() : b.getY();
                    yield a.getY() + (int) Math.round(t * (end + shape.height() - a.getY()));
                }
                case HEIGHT_SMOOTH -> smoothed(e.getKey(), surfaces);
                default -> throw new IllegalArgumentException("请使用地表笔刷");
            };
            double influence = touch.weight() * stroke.strength() / 100;
            int change = (int) Math.round((target - p.getY()) * influence);
            if (change != 0 && !column(plan, region, p, change, shape.protect())) {
                protectedColumns++;
            }
        }
        return "地表 " + surfaces.size() + " 列 · 无地面 " + (coverage.size() - surfaces.size())
                + " 列 · 薄顶、边界或障碍保护 " + protectedColumns + " 列";
    }

    private static boolean terrain(BaseBlock block) {
        var material = block.getBlockType().getMaterial();
        return !material.isAir() && !material.isLiquid() && !material.isReplacedDuringPlacement();
    }

    static int smoothed(BlockVector3 key, Map<BlockVector3, BlockVector3> tops) {
        int[] heights = new int[9];
        var current = tops.get(key);
        for (int z = -1; z <= 1; z++) {
            for (int x = -1; x <= 1; x++) {
                heights[(z + 1) * 3 + x + 1] = tops.getOrDefault(key.add(x, 0, z), current).getY();
            }
        }
        return SMOOTH.filter(heights, 3, 3)[4];
    }

    private static boolean column(BlockPlan plan, Region region, BlockVector3 p, int change, boolean protect) {
        var cap = plan.read(p);
        var lower = p.add(0, -1, 0);
        if (!plan.inHeight(lower)) {
            return false;
        }
        var below = plan.read(lower);
        if (protect && !terrain(below)) {
            return false;
        }
        var target = p.add(0, change, 0);
        for (int y = Math.min(p.getY(), target.getY()); y <= Math.max(p.getY(), target.getY()); y++) {
            var q = p.withY(y);
            if (!plan.inHeight(q) || region != null && !region.contains(q)) {
                return false;
            }
            var block = plan.read(q);
            if (block.getNbtData() != null || change < 0 && !terrain(block)
                    || change > 0 && y > p.getY() && !block.getBlockType().getMaterial().isAir()) {
                return false;
            }
        }
        if (change > 0) {
            var fill = terrain(below) && below.getNbtData() == null ? below : cap;
            for (int y = p.getY(); y < target.getY(); y++) {
                plan.put(p.withY(y), fill);
            }
        } else {
            if (protect && (!plan.inHeight(target.add(0, -1, 0)) || !terrain(plan.read(target.add(0, -1, 0))))) {
                return false;
            }
            for (int y = p.getY(); y > target.getY(); y--) {
                plan.put(p.withY(y), BlockTypes.AIR.getDefaultState().toBaseBlock());
            }
        }
        plan.put(target, cap);
        return true;
    }
}
