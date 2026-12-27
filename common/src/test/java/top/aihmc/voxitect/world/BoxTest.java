// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BoxTest {
    @Test
    void inclusiveDimensionsAndReversedEndpoints() {
        var a = BlockVector3.at(-42, 64, -18);
        var b = BlockVector3.at(-40, 65, -15);
        assertEquals(1, new Box(a, a).volume());
        var box = new Box(b, a);
        assertEquals(24, box.volume());
        assertEquals(new Box(a, b).min(), box.min());
        assertEquals(BlockVector3.at(3, 2, 4), box.size());
        assertEquals(BlockVector3.at(-41, 65, -14), box.shift(BlockVector3.at(1, 1, 4)).min());
        assertEquals(a, box.resize(BlockVector3.at(1, 1, 1)).max());
        assertThrows(IllegalArgumentException.class, () -> box.resize(BlockVector3.at(0, 2, 1)));
    }

    @Test
    void boundsCannotWrapAtExtremeUserInputs() {
        var a = BlockVector3.at(-29_999_999, -64, -29_999_999);
        var b = BlockVector3.at(29_999_999, 319, 29_999_999);
        assertTrue(new Box(a, b).volume() > Integer.MAX_VALUE);
        assertThrows(IllegalArgumentException.class, () -> new Box(a, BlockVector3.at(Integer.MAX_VALUE, 1, 1)));
    }
}
