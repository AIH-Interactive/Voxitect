// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.math.BlockVector3;

import java.util.List;
import java.util.OptionalInt;
import java.util.SplittableRandom;
import java.util.function.Predicate;

/** Positions, weights and spacing can be evaluated without a live WorldEdit session. */
final class ScatterLayout {
    record Choice(int source, int turns) {}

    private ScatterLayout() {}

    /** Count occupied columns once so a large rotated footprint can be checked in constant time. */
    static final class Area {
        private final BlockVector3 min;
        private final int stride;
        private final int[] sums;

        Area(Box bounds, Iterable<BlockVector3> columns) {
            min = bounds.min();
            stride = bounds.size().getX() + 1;
            sums = new int[stride * (bounds.size().getZ() + 1)];
            for (var p : columns) {
                sums[(p.getZ() - min.getZ() + 1) * stride + p.getX() - min.getX() + 1] = 1;
            }
            for (int row = stride; row < sums.length; row += stride) {
                for (int i = row + 1; i < row + stride; i++) {
                    sums[i] += sums[i - 1] + sums[i - stride] - sums[i - stride - 1];
                }
            }
        }

        boolean contains(Box footprint) {
            var low = footprint.min().subtract(min);
            var high = footprint.max().subtract(min).add(1, 0, 1);
            if (low.getX() < 0 || low.getZ() < 0 || high.getX() >= stride || high.getZ() >= sums.length / stride) {
                return false;
            }
            int count = sums[high.getZ() * stride + high.getX()] - sums[low.getZ() * stride + high.getX()]
                    - sums[high.getZ() * stride + low.getX()] + sums[low.getZ() * stride + low.getX()];
            return count == (high.getX() - low.getX()) * (high.getZ() - low.getZ());
        }
    }

    static int total(int[] weights) {
        int amount = 0;
        for (var weight : weights) {
            if (weight < 0 || weight > 1000) {
                throw new IllegalArgumentException("每个蓝图的相对权重应在 0–1000 之间");
            }
            amount += weight;
        }
        if (amount == 0) {
            throw new IllegalArgumentException("至少一个蓝图的相对权重应大于零");
        }
        return amount;
    }

    static int select(int[] weights, int draw) {
        for (int i = 0; i < weights.length; i++) {
            if (draw < weights[i]) {
                return i;
            }
            draw -= weights[i];
        }
        throw new IllegalArgumentException("权重超出范围");
    }

    static Choice choose(BlockVector3 site, int seed, int chance, int[] weights, int total, int turns) {
        long location = ((long) site.getX() << 32) ^ Integer.toUnsignedLong(site.getZ());
        var random = new SplittableRandom(location + 31L * site.getY() + 4_294_967_311L * seed);
        if (random.nextInt(100) >= chance) {
            return null;
        }
        int index = select(weights, random.nextInt(total));
        return new Choice(index, turns < 0 ? random.nextInt(4) : turns);
    }

    static boolean separated(Box a, Box b, int gap, int percent) {
        return separated(a.min().getX(), a.max().getX(), b.min().getX(), b.max().getX(), gap, percent)
                || separated(a.min().getZ(), a.max().getZ(), b.min().getZ(), b.max().getZ(), gap, percent);
    }

    private static boolean separated(int minA, int maxA, int minB, int maxB, int gap, int percent) {
        int space = Math.max(minA, minB) - Math.min(maxA, maxB) - 1;
        long totalWidth = (long) maxA - minA + maxB - minB + 2;
        // Clearance is the greater of the absolute gap and a percentage of mean rotated width.
        return space >= gap && 200L * space >= totalWidth * percent;
    }

    static OptionalInt ground(BlockVector3 origin, int depth, int minY, Predicate<BlockVector3> floor) {
        for (int i = 0; i < depth && origin.getY() - i >= minY; i++) {
            var p = origin.add(0, -i, 0);
            if (floor.test(p)) {
                return OptionalInt.of(p.getY());
            }
        }
        return OptionalInt.empty();
    }

    static OptionalInt fall(List<BlockVector3> base, BlockVector3 target, int maxDrop, int minY,
                            Predicate<BlockVector3> floor) {
        int nearest = maxDrop + 1;
        for (var point : base) {
            if (nearest == 0) {
                break;
            }
            var below = target.add(point).add(0, -1, 0);
            var hit = ground(below, nearest, minY, floor);
            if (hit.isPresent()) {
                nearest = below.getY() - hit.getAsInt();
            }
        }
        return nearest > maxDrop ? OptionalInt.empty() : OptionalInt.of(nearest);
    }
}
