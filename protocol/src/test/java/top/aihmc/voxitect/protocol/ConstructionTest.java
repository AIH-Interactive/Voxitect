// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConstructionTest {
    private static final Construction.Plane Y = Construction.Plane.Y;
    private static final Construction.Cap FLAT = Construction.Cap.FLAT;
    private static final List<Cell> ROOM = List.of(new Cell(-9, 64, -7), new Cell(0, 64, -7),
            new Cell(0, 64, 0), new Cell(-9, 64, 0));

    @Test
    void floorAndClosedWallIncludeEachCornerOnce() {
        var floor = new Construction(false, Y, ROOM, 1, 1, true, 0, FLAT, false);
        var walls = new Construction(true, Y, ROOM, 4, 1, true, 0, FLAT, false);
        assertEquals(80, floor.blocks().size());
        assertEquals(128, walls.blocks().size());
        assertFalse(walls.blocks().contains(new Cell(-4, 64, -4)));
        assertTrue(walls.blocks().contains(new Cell(0, 67, -7)));
        var request = new Message(Message.Op.PREVIEW, 1, 2, 3, walls.fields("minecraft:stone"), PathPoints.encode(ROOM));
        assertEquals(walls, Construction.decode(Message.decode(request.encode())));
    }

    @Test
    void concaveSideElevationExtendsBackwards() {
        for (var plane : List.of(Construction.Plane.X, Construction.Plane.Z)) {
            var outline = List.of(plane.cell(0, 0, 2), plane.cell(3, 0, 2), plane.cell(3, 1, 2),
                    plane.cell(1, 1, 2), plane.cell(1, 3, 2), plane.cell(0, 3, 2));
            var blocks = new Construction(false, plane, outline, -2, 1, true, 0, FLAT, false).blocks();
            assertEquals(24, blocks.size());
            assertTrue(blocks.contains(plane.cell(1, 3, 1)));
            assertFalse(blocks.contains(plane.cell(2, 2, 1)));
        }
    }

    @Test
    void thicknessCapsAndCurvesUseTheSameWorldCoordinates() {
        var line = ROOM.subList(0, 2);
        var flat = new Construction(true, Y, line, 3, 2, false, 1, FLAT, false).blocks();
        assertEquals(60, flat.size());
        assertTrue(flat.contains(new Cell(-1, 66, -6)));
        assertFalse(flat.contains(new Cell(-1, 66, -8)));
        var curve = new Construction(true, Y, ROOM.subList(0, 3), 1, 1, false, 0, FLAT, true).blocks();
        assertTrue(curve.contains(ROOM.get(0)) && curve.contains(ROOM.get(2)));
        assertFalse(curve.contains(ROOM.get(1)));
    }

    @Test
    void flatDiagonalWallIncludesBothPickedEndpoints() {
        var a = new Cell(0, 64, 0);
        var b = new Cell(3, 64, 2);
        var line = new Construction(true, Y, List.of(a, b), 1, 1, false, 0, FLAT, false).blocks();
        assertTrue(line.contains(a));
        assertTrue(line.contains(b), "The last picked block belongs to a flat wall");
        assertEquals(line, new Construction(true, Y, List.of(b, a), 1, 1, false, 0, FLAT, false).blocks());
    }

    @Test
    void rejectsCrossingsOffPlanePointsAndUnboundedWork() {
        var crossing = List.of(ROOM.get(0), ROOM.get(2), ROOM.get(1), ROOM.get(3));
        assertThrows(IllegalArgumentException.class,
                () -> new Construction(false, Y, crossing, 2, 1, true, 0, FLAT, false).blocks());
        assertThrows(IllegalArgumentException.class,
                () -> new Construction(true, Y, ROOM, Integer.MIN_VALUE, 2, false, 0, FLAT, false));
        assertThrows(IllegalArgumentException.class, () -> new Construction(true, Y,
                List.of(ROOM.get(0), new Cell(1, 65, 2)), 1, 1, false, 0, FLAT, false));
        assertThrows(IllegalArgumentException.class, () -> new Construction(true, Y,
                List.of(ROOM.get(0), new Cell(512, 64, 512)), 1, 1, false, 0, FLAT, false));
    }
}
