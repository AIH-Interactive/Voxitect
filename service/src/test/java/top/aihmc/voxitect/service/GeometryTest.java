// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import org.junit.jupiter.api.Test;
import top.aihmc.voxitect.protocol.Cell;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GeometryTest {
    private static final Cell START = new Cell(-4, 63, -4);

    @Test
    void continuousStrokeIncludesBothEndsAndEnforcesTravelBudget() {
        var end = START.offset(10, 3, 0);
        var points = Geometry.stroke(List.of(START, end));
        assertEquals(11, points.size());
        assertTrue(points.containsAll(List.of(START, end)));
        assertThrows(IllegalArgumentException.class, () -> Geometry.stroke(List.of(START, START.offset(20000, 0, 0))));
    }

    @Test
    void straightRoadHasWhiteCenterAndFourCellsOnEachSide() {
        var road = Geometry.road(List.of(START, START.offset(0, 0, 15)), "line", 9);
        assertEquals(9 * 16, road.size());
        for (int z = 0; z < 16; z++) {
            for (int x = -4; x <= 4; x++) {
                var column = road.get(START.offset(x, 0, z));
                assertEquals(4 + x, column.across());
                assertEquals(z, column.along());
            }
        }
    }

    @Test
    void bezierRoadConnectsItsEndsWithoutAHoleInTheCenter() {
        var end = START.offset(18, 0, 18);
        var road = Geometry.road(List.of(START, START.offset(0, 0, 17), end), "bezier", 9);
        var line = new HashSet<Cell>();
        road.forEach((point, column) -> {
            if (column.across() == 4) line.add(point);
        });
        assertTrue(line.containsAll(List.of(START, end)));
        assertTrue(line.size() >= 19);
        Set<Cell> reached = new HashSet<>(Set.of(START));
        for (int i = 0; i < line.size(); i++) {
            for (var p : line) {
                if (reached.stream().anyMatch(q -> Math.abs(p.x() - q.x()) <= 1 && Math.abs(p.z() - q.z()) <= 1)) {
                    reached.add(p);
                }
            }
        }
        assertEquals(line, reached);
    }

    @Test
    void bezierTerminatesAtFlatFullWidthJoints() {
        var end = START.offset(18, 0, 18);
        var road = Geometry.road(List.of(START, START.offset(0, 0, 17), START.offset(4, 0, 18), end), "bezier", 9);
        assertFalse(road.keySet().stream().anyMatch(p -> p.z() < START.z() || p.x() > end.x()));
        for (int across = -4; across <= 4; across++) {
            assertEquals(4 + across, road.get(START.offset(across, 0, 0)).across());
            assertEquals(4 + across, road.get(end.offset(0, 0, -across)).across());
        }
    }

    @Test
    void combiningASelectionNeverFillsMissingInteriorCells() {
        var set = Selection.exact(Set.of(START, START.offset(2, 0, 0)));
        assertEquals(2, set.size());
        assertFalse(set.contains(START.offset(1, 0, 0)));
        var reduced = set.combine(Set.of(START), "subtract");
        assertEquals(Set.of(START.offset(2, 0, 0)), reduced.members());
    }
}
