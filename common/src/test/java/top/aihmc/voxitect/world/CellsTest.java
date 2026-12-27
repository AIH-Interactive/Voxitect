// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CellsTest {
    private static BlockVector3 at(int x, int z) {
        return BlockVector3.at(x, 12, z);
    }

    @Test
    void combineRetainsHolesAndConcavity() {
        var shape = Cells.of(List.of(at(-2, 0), at(-1, 0), at(0, 0), at(-2, 1), at(-2, 2)));
        var mask = Cells.of(List.of(at(-1, 0), at(0, 2)));
        var difference = shape.combine(mask, Cells.Combine.SUBTRACT);
        assertEquals(4, difference.members().size());
        assertFalse(difference.members().contains(at(-1, 0)));
        assertEquals(9, difference.bounds().volume());
        assertEquals(Set.of(at(-1, 0)), shape.combine(mask, Cells.Combine.INTERSECT).members());
        assertEquals(6, shape.combine(mask, Cells.Combine.ADD).members().size());
        assertEquals(mask, shape.combine(mask, Cells.Combine.REPLACE));
        assertNull(shape.combine(shape, Cells.Combine.SUBTRACT).bounds());
    }

    @Test
    void bridgeGapsWithoutSelectingTheGapAndFailClosedAtPropagationLimit() {
        var points = Set.of(at(-4, 2), at(-3, 2), at(-1, 2));
        assertEquals(2, Cells.connected(at(-4, 2), 0, 16, points::contains).members().size());
        assertEquals(points, Cells.connected(at(-4, 2), 1, 3, points::contains).members());
        assertThrows(IllegalArgumentException.class, () -> Cells.connected(at(-4, 2), 1, 2, points::contains));
        assertThrows(IllegalArgumentException.class, () -> Cells.of(List.of(at(0, 0), at(512, 512))));
    }

    @Test
    void strokesAndRegionCopiesHaveExactMembership() throws Exception {
        var cells = Cells.stroke(List.of(at(3, 4), at(-1, 4), at(-1, 5)));
        assertEquals(6, cells.members().size());
        var region = new CellRegion(null, cells);
        var copy = region.clone();
        region.shift(BlockVector3.at(0, 1, 0));
        assertTrue(copy.contains(at(0, 4)));
        assertFalse(region.contains(at(0, 4)));
        assertFalse(copy.contains(at(3, 5)));
        assertEquals(6, region.getVolume());
    }
}
