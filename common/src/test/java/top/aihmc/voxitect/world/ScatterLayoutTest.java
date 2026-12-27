// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ScatterLayoutTest {
    private static final BlockVector3 ORIGIN = BlockVector3.at(-21, -2, -11);

    @Test
    void drawUsesRelativeWeightsAfterTheChanceGate() {
        int[] weights = {3, 0, 2, 1};
        assertEquals(6, ScatterLayout.total(weights));
        assertEquals(List.of(0, 0, 0, 2, 2, 3),
                java.util.stream.IntStream.range(0, 6).map(i -> ScatterLayout.select(weights, i)).boxed().toList());
        assertThrows(IllegalArgumentException.class, () -> ScatterLayout.total(new int[]{0, 0}));
        assertThrows(IllegalArgumentException.class, () -> ScatterLayout.total(new int[]{-1}));
        assertNull(ScatterLayout.choose(ORIGIN, 87, 0, weights, 6, 0));
        var a = ScatterLayout.choose(ORIGIN, 87, 100, weights, 6, -1);
        assertNotNull(a);
        assertNotEquals(1, a.source());
        assertEquals(a, ScatterLayout.choose(ORIGIN, 87, 100, weights, 6, -1));
        assertEquals(3, ScatterLayout.choose(ORIGIN, 87, 100, weights, 6, 3).turns());
    }

    @Test
    void projectedFootprintsIncludeOriginOffsetAndClearanceOnBothAxes() {
        var land = new Placement(ORIGIN, 1, true, false);
        var source = new Box(BlockVector3.at(5, 0, 4), BlockVector3.at(7, 2, 10));
        var a = land.project(source, BlockVector3.at(5, 0, 4));
        assertEquals(BlockVector3.at(7, 3, 3), a.size());
        var at = a.max().add(3, 5, 0);
        var b = new Box(at, at.add(2, 0, 2));
        assertTrue(ScatterLayout.separated(a, b, 2, 40));
        assertFalse(ScatterLayout.separated(a, b, 3, 40));
        assertFalse(ScatterLayout.separated(a, b, 2, 41));
        assertTrue(ScatterLayout.separated(b.shift(BlockVector3.at(3, 0, 0)), a, 2, 100));
        assertFalse(ScatterLayout.separated(a, a.shift(BlockVector3.at(6, 100, 0)), 0, 0));
    }

    @Test
    void everyColumnInTheFootprintMustBelongToTheSelection() {
        var columns = new java.util.ArrayList<BlockVector3>();
        for (int z = 0; z < 5; z++) {
            for (int x = 0; x < 7; x++) {
                if (x != 3 || z != 2) {
                    columns.add(ORIGIN.add(x, 0, z));
                }
            }
        }
        var area = new ScatterLayout.Area(new Box(ORIGIN.add(6, 5, 4), ORIGIN), columns);
        assertFalse(area.contains(new Box(ORIGIN, ORIGIN.add(6, 0, 4))));
        assertFalse(area.contains(new Box(ORIGIN.add(4, 0, 3), ORIGIN.add(2, 0, 1))));
        assertTrue(area.contains(new Box(ORIGIN.add(4, 0, 0), ORIGIN.add(6, 0, 4))));
        assertTrue(area.contains(new Box(ORIGIN.add(0, 0, 1), ORIGIN.add(6, 0, 0))));
        assertFalse(area.contains(new Box(ORIGIN, ORIGIN.add(7, 0, 0))));
        assertFalse(area.contains(new Box(ORIGIN.add(-1, 0, 0), ORIGIN)));
    }

    @Test
    void missesNeverBecomeWorldFloorAndGravityStopsAtFirstContact() {
        assertTrue(ScatterLayout.ground(ORIGIN, 3, -4, p -> false).isEmpty());
        assertEquals(-4, ScatterLayout.ground(ORIGIN, 3, -4, p -> p.getY() == -4).orElseThrow());
        assertTrue(ScatterLayout.ground(ORIGIN, 2, -4, p -> p.getY() == -4).isEmpty());
        var base = List.of(BlockVector3.ZERO, BlockVector3.at(1, 1, 0));
        var falling = ScatterLayout.fall(base, ORIGIN, 5, -64,
                p -> p.getX() == -21 ? p.getY() == -7 : p.getY() == -4);
        assertEquals(2, falling.orElseThrow());
        assertTrue(ScatterLayout.fall(base, ORIGIN, 1, -64, p -> p.getY() == -7).isEmpty());
    }
}
