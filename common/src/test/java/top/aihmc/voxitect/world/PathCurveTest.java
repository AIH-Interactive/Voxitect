// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.Vector3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static top.aihmc.voxitect.world.PathCurve.Kind;

class PathCurveTest {
    private static PathCurve.Node node(int x, int y, int z, int radius, int roll) {
        return new PathCurve.Node(BlockVector3.at(x, y, z), radius, roll, "");
    }

    @Test
    void allCurvesKeepOrderedEndpointsAndOrthonormalFrames() {
        var a = node(-8, 40, -5, 2, 0);
        var b = node(-1, 41, 2, 3, 36);
        var c = node(12, 43, 14, 5, 90);
        for (var kind : Kind.values()) {
            var line = PathCurve.sample(List.of(a, b, c), kind, false, 20);
            assertEquals(a.position(), line.get(0).block());
            assertEquals(c.position(), line.get(line.size() - 1).block());
            assertEquals(2, line.get(0).radius(), 1e-8);
            assertEquals(5, line.get(line.size() - 1).radius(), 1e-8);
            double last = -1;
            for (var sample : line) {
                var f = sample.frame();
                assertTrue(sample.distance() > last);
                assertEquals(1, f.side().length(), 1e-8);
                assertEquals(1, f.up().length(), 1e-8);
                assertEquals(0, f.forward().dot(f.side()), 1e-8);
                assertEquals(1, f.side().cross(f.up()).dot(f.forward()), 1e-8);
                last = sample.distance();
            }
        }
    }

    @Test
    void straightNineBySixteenRoadHasExactlyOneStripeAndNoExtraRows() {
        var nodes = List.of(node(-6, 42, 0, 4, 0), node(-6, 42, 15, 4, 0));
        var deck = PathMesh.deck(PathCurve.sample(nodes, Kind.BEZIER, false, 12));
        assertEquals(144, deck.size());
        assertEquals(16, deck.values().stream().filter(PathMesh.Cell::stripe).count());
        for (int z = 0; z <= 15; z++) {
            for (int x = -10; x <= -2; x++) {
                var cell = deck.get(BlockVector3.at(x, 42, z));
                assertEquals(x == -6, cell.stripe());
                assertEquals(z % 3, cell.row(3));
                assertEquals(x + 10, cell.column(9));
            }
        }
    }

    @Test
    void bothRoadProfilesJoinExistingNineCellDeckAndRiseThreeBlocks() {
        var first = node(0, 34, 0, 4, 0);
        var last = node(14, 37, 28, 4, 0);
        for (var kind : List.of(Kind.BEZIER, Kind.CATMULL)) {
            var nodes = kind == Kind.BEZIER
                    ? List.of(first, node(0, 34, 11, 4, 0), node(14, 34, 15, 4, 0), last)
                    : List.of(first, node(0, 34, 5, 4, 0), node(3, 34, 10, 4, 0),
                    node(9, 34, 15, 4, 0), node(14, 34, 20, 4, 0), last);
            var deck = PathMesh.deck(PathCurve.sample(nodes, kind, false, 15));
            var rows = new java.util.TreeMap<Integer, java.util.TreeSet<Integer>>();
            for (var p : deck.keySet()) {
                assertTrue(rows.computeIfAbsent(p.getZ(), z -> new java.util.TreeSet<>()).add(p.getX()));
            }
            assertEquals(29, rows.size(), kind.toString());
            for (var row : rows.values()) {
                assertEquals(row.last() - row.first() + 1, row.size());
            }
            for (var point : List.of(first, last)) {
                assertEquals(9, rows.get(point.position().getZ()).size());
                for (int x = -4; x <= 4; x++) {
                    var cell = deck.get(point.position().add(x, 0, 0));
                    assertNotNull(cell, kind + " " + point + " " + x);
                    assertEquals(x == 0, cell.stripe());
                }
            }
        }
    }

    @Test
    void bankedWideningBendHasOneSurfaceAndAContinuousCenter() {
        var nodes = List.of(node(-8, 20, 0, 3, 0), node(-8, 21, 14, 4, -9),
                node(8, 23, 14, 5, 12), node(8, 24, 29, 4, 0));
        var samples = PathCurve.sample(nodes, Kind.BEZIER, false, 15);
        var deck = PathMesh.deck(samples);
        var rows = new java.util.TreeMap<Integer, java.util.Set<Integer>>();
        var white = new java.util.HashSet<BlockVector3>();
        deck.forEach((p, cell) -> {
            assertTrue(rows.computeIfAbsent(p.getZ(), z -> new java.util.TreeSet<>()).add(p.getX()), "stacked " + p);
            if (cell.stripe()) {
                white.add(p);
            }
        });
        assertEquals(30, rows.size());
        for (var row : rows.values()) {
            assertEquals(java.util.Collections.max(row) - java.util.Collections.min(row) + 1, row.size());
        }
        assertEquals(7, rows.get(0).size());
        assertEquals(9, rows.get(29).size());
        assertTrue(white.contains(nodes.get(0).position()) && white.contains(nodes.get(nodes.size() - 1).position()));
        var previous = nodes.get(0).position();
        for (var sample : samples) {
            var p = sample.block();
            assertTrue(white.stream().anyMatch(mark -> mark.getX() == p.getX() && mark.getZ() == p.getZ()
                    && Math.abs(mark.getY() - p.getY()) <= 1), "missing white " + p);
            assertTrue(previous.distanceSq(p) <= 3);
            previous = p;
        }
    }

    @Test
    void exactCubicMidpointAndTangentHaveLocalSideAndRoll() {
        var nodes = List.of(node(0, 0, 0, 3, 0), node(0, 0, 8, 3, 0),
                node(8, 0, 8, 5, 0), node(8, 0, 0, 5, 0));
        var curve = PathCurve.sample(nodes, Kind.BEZIER, false, 15);
        var mid = curve.get(curve.size() / 2);
        assertEquals(0, mid.center().distance(Vector3.at(4, 0, 6)), 1e-7);
        assertEquals(4, mid.radius(), 1e-7);
        assertEquals(1, mid.frame().forward().getX(), 1e-6);
        assertEquals(-1, mid.frame().side().getZ(), 1e-6);
        var vertical = PathCurve.frame(Vector3.UNIT_Y, 45);
        assertEquals(1, vertical.side().cross(vertical.up()).getY(), 1e-7);
    }

    @Test
    void closedPathAndHangingCableKeepExpectedShapeAndRejectUnboundedTravel() {
        var nodes = List.of(node(-6, 0, 0, 1, 0), node(6, 0, 0, 1, 0));
        var cable = PathCurve.sample(nodes, Kind.CATENARY, false, 20);
        assertTrue(cable.get(cable.size() / 2).center().getY() < -2);
        var closed = PathCurve.sample(List.of(nodes.get(0), nodes.get(nodes.size() - 1), node(0, 4, 8, 1, 0)),
                Kind.CATMULL, true, 20);
        assertEquals(closed.get(0).block(), closed.get(closed.size() - 1).block());
        assertThrows(IllegalArgumentException.class, () -> PathCurve.sample(
                List.of(nodes.get(0), node(29999990, 20, 0, 1, 0)), Kind.DDA, false, 20));
    }
}
