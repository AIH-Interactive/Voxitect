// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlacementTest {
    @Test
    void anchorIsIndependentOfBounds() {
        var origin = BlockVector3.at(12, 64, -3);
        var point = BlockVector3.at(10, 64, -3);
        var target = BlockVector3.at(100, 70, 6);
        var transform = new Placement(target, 0, false, false);
        assertEquals(BlockVector3.at(98, 70, 6), transform.project(point, origin));
        assertEquals(target, transform.project(origin, origin));
    }

    @Test
    void rotateAndMirrorFollowWorldEditAxes() {
        var p = BlockVector3.at(2, 1, 0);
        var zero = BlockVector3.ZERO;
        assertEquals(BlockVector3.at(0, 1, 2), new Placement(zero, 1, false, false).project(p, zero));
        assertEquals(BlockVector3.at(0, 1, -2), new Placement(zero, 1, true, false).project(p, zero));
        assertEquals(p, new Placement(zero, -4, false, false).project(p, zero));
    }
}
