// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import org.junit.jupiter.api.Test;

import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TerrainBrushTest {
    @Test
    void smoothsOneBlockBumpsWithoutShiftingTheUnderlyingFloor() {
        var center = BlockVector3.at(-14, 0, 20);
        var tops = new HashMap<BlockVector3, BlockVector3>();
        for (int y : new int[]{-60, 0, 64, 318}) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    var column = center.add(x, 0, z);
                    tops.put(column, column.withY(y));
                }
            }
            assertEquals(y, TerrainBrush.smoothed(center, tops));
            tops.put(center, center.withY(y + 1));
            assertEquals(y, TerrainBrush.smoothed(center, tops));
        }
    }
}
