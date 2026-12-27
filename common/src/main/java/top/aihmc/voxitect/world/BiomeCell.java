// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;

import java.util.function.Predicate;

/** A biome edit on this version always writes a whole 4 × 4 × 4 storage cell. */
final class BiomeCell {
    private BiomeCell() {}

    static BlockVector3 origin(BlockVector3 p) {
        return BlockVector3.at(p.x() & ~3, p.y() & ~3, p.z() & ~3);
    }

    // 7.3.8 reads quart coordinates but indexes writes with the low two block bits.
    // Choose a block inside the same cell for which both interpretations agree, including undo.
    static BlockVector3 writePoint(BlockVector3 cell) {
        var start = origin(cell);
        return start.add((start.x() >> 2) & 3, (start.y() >> 2) & 3, (start.z() >> 2) & 3);
    }

    static boolean allMatch(BlockVector3 origin, Predicate<BlockVector3> included) {
        for (int y = 0; y < 4; y++) {
            for (int z = 0; z < 4; z++) {
                for (int x = 0; x < 4; x++) {
                    if (!included.test(origin.add(x, y, z))) return false;
                }
            }
        }
        return true;
    }
}
