package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FluidSpreadTest {
    private static final BlockVector3 A = BlockVector3.at(-4, 1, 5);

    @Test
    void eachStepTraversesOneCellAndRespectsHoles() {
        var options = new AdvancedOps.Fluid(false, 2, 7, true, false, true);
        var spread = FluidSpread.solve(List.of(A), options, p -> p.y() == 1, p -> p.y() == 0);
        assertEquals(13, spread.levels().size());
        assertEquals(2, spread.steps());
        assertEquals(2, spread.levels().get(A.add(0, 0, 2)));
        var clipped = FluidSpread.solve(List.of(A), options,
                p -> p.y() == 1 && p.x() != A.x() + 1, p -> p.y() == 0);
        assertFalse(clipped.levels().containsKey(A.add(2, 0, 0)));
        assertFalse(clipped.levels().containsKey(A.add(1, 0, 0)));
    }

    @Test
    void fallsBeforeSpreadingAndWillNotUseSelectionBoundaryAsFloor() {
        var options = new AdvancedOps.Fluid(false, 2, 7, true, false, true);
        var spread = FluidSpread.solve(List.of(A.add(0, 1, 0)), options, p -> p.y() >= 1, p -> p.y() == 0);
        assertEquals(6, spread.levels().size());
        assertEquals(8, spread.levels().get(A));
        assertEquals(1, spread.levels().get(A.add(-1, 0, 0)));
        var hanging = FluidSpread.solve(List.of(A), options, p -> p.y() == 1, p -> false);
        assertEquals(1, hanging.levels().size());
        assertEquals(0, hanging.steps());
    }

    @Test
    void lavaHasDifferentDropOffAndWaterCanRenewSources() {
        var nearby = List.of(A, A.add(2, 0, 0));
        var water = new AdvancedOps.Fluid(false, 3, 3, true, true, true);
        var lava = new AdvancedOps.Fluid(true, 3, 3, true, false, true);
        var middle = A.add(1, 0, 0);
        assertEquals(0, FluidSpread.solve(nearby, water, p -> p.y() == 1, p -> p.y() == 0).levels().get(middle));
        var flow = FluidSpread.solve(nearby, lava, p -> p.y() == 1, p -> p.y() == 0);
        assertEquals(2, flow.levels().get(middle));
        assertFalse(flow.levels().containsKey(A.add(0, 0, -2)));
        assertThrows(IllegalArgumentException.class, () -> FluidSpread.solve(nearby, lava, p -> false, p -> false));
        assertThrows(IllegalArgumentException.class, () -> new AdvancedOps.Fluid(false, 65, 3, true, true, true));
    }
}
