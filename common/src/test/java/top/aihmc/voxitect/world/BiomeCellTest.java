// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

final class BiomeCellTest {
    @Test
    void storageBoundariesUseFloorDivisionOnEveryAxis() {
        assertEquals(BlockVector3.at(-4, -64, -8), BiomeCell.origin(BlockVector3.at(-1, -61, -5)));
        assertEquals(BlockVector3.at(4, 0, 0), BiomeCell.origin(BlockVector3.at(4, 2, 3)));
    }

    @Test
    void writingAndReadingAddressTheSameQuartInEverySection() {
        for (int axis = -32; axis <= 32; axis++) {
            var source = BlockVector3.at(axis, axis - 59, 11 - axis);
            var point = BiomeCell.writePoint(source);
            assertEquals(BiomeCell.origin(source), BiomeCell.origin(point));
            assertEquals((source.x() >> 2) & 3, point.x() & 3);
            assertEquals((source.y() >> 2) & 3, point.y() & 3);
            assertEquals((source.z() >> 2) & 3, point.z() & 3);
        }
    }

    @Test
    void selectionAndMaskMustIncludeAllSixtyFourPositions() {
        var origin = BlockVector3.at(-4, -64, 12);
        var points = new HashSet<BlockVector3>();
        assertTrue(BiomeCell.allMatch(origin, points::add));
        assertEquals(64, points.size());
        assertTrue(points.contains(origin.add(3, 3, 3)));
        assertFalse(BiomeCell.allMatch(origin, p -> !p.equals(origin.add(1, 2, 3))));
        assertFalse(BiomeCell.allMatch(origin, p -> p.y() < -61));
    }
}
