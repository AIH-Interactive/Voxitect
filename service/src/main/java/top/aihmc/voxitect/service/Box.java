// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.math.BlockVector3;

/** Two ordered, inclusive block positions. The direction of the selection is significant. */
record Box(BlockVector3 first, BlockVector3 second) {
    public Box {
        checkCoordinates(first);
        checkCoordinates(second);
    }

    public static void checkCoordinates(BlockVector3 p) {
        if (p.getX() < -30_000_000 || p.getX() >= 30_000_000 || p.getZ() < -30_000_000 || p.getZ() >= 30_000_000
                || p.getY() < -2048 || p.getY() > 2047) {
            throw new IllegalArgumentException("坐标超出方块范围");
        }
    }

    public BlockVector3 min() {
        return first.getMinimum(second);
    }

    public BlockVector3 max() {
        return first.getMaximum(second);
    }

    public BlockVector3 size() {
        return max().subtract(min()).add(1, 1, 1);
    }

    public long volume() {
        var size = size();
        return Math.multiplyExact((long) size.getX() * size.getY(), size.getZ());
    }
}
