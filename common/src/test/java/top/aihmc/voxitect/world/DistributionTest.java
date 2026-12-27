// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import org.junit.jupiter.api.Test;
import top.aihmc.voxitect.world.Selections.Distribution;
import top.aihmc.voxitect.world.Selections.Row;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DistributionTest {
    @Test
    void keepsAirAndStateVariantsDistinct() {
        var east = new Row("minecraft:oak_stairs[facing=east,waterlogged=false]", 4);
        var west = new Row("minecraft:oak_stairs[facing=west,waterlogged=false]", 6);
        var air = new Row("minecraft:air", 14);
        var result = Distribution.group(List.of(west, east, air));
        assertEquals(List.of(air, new Row("minecraft:oak_stairs", 10)), result.types());
        assertEquals(List.of(air, east, west), result.states());
    }
}
