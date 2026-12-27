// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;

/** Two ordered, inclusive block positions. The direction of the selection is significant. */
public record Box(BlockVector3 first, BlockVector3 second) {
    public Box {
        checkCoordinates(first);
        checkCoordinates(second);
    }

    public static void checkCoordinates(BlockVector3 p) {
        if (p.x() < -30_000_000 || p.x() >= 30_000_000 || p.z() < -30_000_000 || p.z() >= 30_000_000
                || p.y() < -2048 || p.y() > 2047) {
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
        return Math.multiplyExact((long) size.x() * size.y(), size.z());
    }

    public Box shift(BlockVector3 offset) {
        return new Box(first.add(offset), second.add(offset));
    }

    public Box resize(BlockVector3 size) {
        if (size.x() <= 0 || size.y() <= 0 || size.z() <= 0) {
            throw new IllegalArgumentException("三个方向的尺寸均须大于零");
        }
        return new Box(min(), min().add(size).subtract(1, 1, 1));
    }
}
