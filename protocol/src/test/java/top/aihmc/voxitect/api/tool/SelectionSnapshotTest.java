// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.api.tool;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static top.aihmc.voxitect.api.tool.SelectionSnapshot.*;

class SelectionSnapshotTest {
    @Test
    void reversedInclusiveCornersRoundTripAcrossFloorsAndKeepDraftDataPrivate() {
        var low = new Point(-9, -2, -4);
        var high = new Point(1, 12, -4);
        var source = new ArrayList<>(List.of(high, low));
        var snapshot = new SelectionSnapshot("minecraft:overworld", 7, Kind.CUBOID, source, source, 45, -30);
        source.clear();
        assertEquals(List.of(high, low), snapshot.corners());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.controls().clear());
        var bounds = snapshot.bounds().orElseThrow();
        assertEquals(low, bounds.min());
        assertEquals(new Point(2, 13, -3), bounds.end());
        assertEquals(high, bounds.maxInclusive());
        assertEquals(new Point(-8, -1, -3), Bounds.inclusive(low, low).end());
        assertFalse(new SelectionSnapshot("minecraft:overworld", 8, Kind.NONE, List.of(), List.of(), 0, 0)
                .bounds().isPresent());
        snapshot.requireCurrent("minecraft:overworld", 7);
        assertThrows(IllegalStateException.class, () -> snapshot.requireCurrent("minecraft:overworld", 8));
        assertThrows(IllegalStateException.class, () -> snapshot.requireCurrent("minecraft:the_nether", 7));
    }
}
