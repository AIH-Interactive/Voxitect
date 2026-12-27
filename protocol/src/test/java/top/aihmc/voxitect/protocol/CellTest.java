// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CellTest {
    @Test
    void boundsAreInclusiveNormalizedAndCheckedBeforeWalking() {
        var bounds = new Cell(4, 65, 5).to(new Cell(2, 64, 2));
        assertEquals(24, bounds.volume());
        assertEquals(new Cell(2, 64, 2), bounds.min());
        assertEquals(new Cell(4, 65, 5), bounds.max());
        assertEquals(new Cell(3, 64, 0), Cell.parse("3,64,0"));
        for (String invalid : List.of("1,2", "1,2,3,4", "30000000,0,0", "-2147483648,0,0", "0,999999,0")) {
            assertThrows(IllegalArgumentException.class, () -> Cell.parse(invalid));
        }
        var edge = new Cell(29999999, 10000, 29999999);
        assertEquals(Long.MAX_VALUE, edge.to(new Cell(-29999999, -10000, -29999999)).volume());
    }

    @Test
    void previewSamplesFitOneFrameAndRejectTruncation() {
        var changes = new LinkedHashMap<Cell, String>();
        for (int i = 0; i < 3000; i++) changes.put(new Cell(i, 50, 0), "minecraft:stone");
        var wire = Samples.encode(changes);
        assertTrue(wire.length < Message.LIMIT - 4096);
        var sample = Samples.decode(wire);
        assertEquals(Samples.MAX, sample.size());
        assertEquals("minecraft:stone", sample.get(new Cell(0, 50, 0)));
        assertThrows(IllegalArgumentException.class, () -> Samples.decode(java.util.Arrays.copyOf(wire, wire.length - 1)));
        assertThrows(IllegalArgumentException.class, () -> Samples.decode(new byte[]{-1, -1, -1, -1}));
    }
}
