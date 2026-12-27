// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FluidSpreadTest {
    private static final Cell A = new Cell(-4, 1, 5);

    @Test
    void eachStepTraversesOneCellAndRespectsHoles() {
        var options = new FluidSpread.Options(false, 2, 7, true, false, true);
        var spread = FluidSpread.solve(List.of(A), options, p -> p.y() == 1, p -> p.y() == 0);
        assertEquals(13, spread.levels().size());
        assertEquals(2, spread.steps());
        assertEquals(2, spread.levels().get(A.offset(0, 0, 2)));
        var clipped = FluidSpread.solve(List.of(A), options,
                p -> p.y() == 1 && p.x() != A.x() + 1, p -> p.y() == 0);
        assertFalse(clipped.levels().containsKey(A.offset(2, 0, 0)));
        assertFalse(clipped.levels().containsKey(A.offset(1, 0, 0)));
    }

    @Test
    void fallsBeforeSpreadingAndWillNotUseSelectionBoundaryAsFloor() {
        var options = new FluidSpread.Options(false, 2, 7, true, false, true);
        var spread = FluidSpread.solve(List.of(A.offset(0, 1, 0)), options, p -> p.y() >= 1, p -> p.y() == 0);
        assertEquals(6, spread.levels().size());
        assertEquals(8, spread.levels().get(A));
        assertEquals(1, spread.levels().get(A.offset(-1, 0, 0)));
        var hanging = FluidSpread.solve(List.of(A), options, p -> p.y() == 1, p -> false);
        assertEquals(1, hanging.levels().size());
        assertEquals(0, hanging.steps());
    }

    @Test
    void lavaHasDifferentDropOffAndWaterCanRenewSources() {
        var nearby = List.of(A, A.offset(2, 0, 0));
        var water = new FluidSpread.Options(false, 3, 3, true, true, true);
        var lava = new FluidSpread.Options(true, 3, 3, true, false, true);
        var middle = A.offset(1, 0, 0);
        assertEquals(0, FluidSpread.solve(nearby, water, p -> p.y() == 1, p -> p.y() == 0).levels().get(middle));
        var flow = FluidSpread.solve(nearby, lava, p -> p.y() == 1, p -> p.y() == 0);
        assertEquals(2, flow.levels().get(middle));
        assertFalse(flow.levels().containsKey(A.offset(0, 0, -2)));
        assertThrows(IllegalArgumentException.class, () -> FluidSpread.solve(nearby, lava, p -> false, p -> false));
        assertThrows(IllegalArgumentException.class, () -> new FluidSpread.Options(false, 65, 3, true, true, true));
    }
}
