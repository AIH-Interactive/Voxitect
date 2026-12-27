// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BuildGeometryTest {
    private final BlockVector3 pivot = BlockVector3.at(-8, 64, 10);
    private final BlockVector3 east = BlockVector3.at(1, 0, 0);

    @Test
    void adjacentAndSteppedCopiesUseDifferentOrigins() {
        Box reversed = new Box(pivot, pivot.add(-2, 0, 0));
        assertEquals(List.of(east.multiply(3), east.multiply(6)),
                BuildGeometry.offsets(reversed, east, 0, 2));
        assertEquals(List.of(east.multiply(-5), east.multiply(-10)),
                BuildGeometry.offsets(reversed, east.multiply(-1), 5, 2));
        assertThrows(IllegalArgumentException.class,
                () -> BuildGeometry.offsets(reversed, east.add(0, 1, 0), 5, 2));
    }

    @Test
    void symmetryKeepsAxisOnceAndUsesSignedPivot() {
        var transforms = BuildGeometry.symmetries(true, true, false, 2);
        var axis = BuildGeometry.copies(pivot, pivot, transforms);
        assertEquals(Set.of(pivot), axis.keySet());
        var pair = BuildGeometry.copies(pivot.add(east), pivot, transforms);
        assertEquals(Set.of(pivot.add(east), pivot.subtract(east)), pair.keySet());
        assertEquals(8, BuildGeometry.copies(pivot.add(2, 3, 4), pivot, transforms).size());
    }

    @Test
    void faceRingStaysInPlaneAndInteriorRespectsHoles() {
        var source = Set.of(pivot);
        var grown = BuildGeometry.contour(source, east, 1);
        assertEquals(5, grown.size());
        assertFalse(grown.contains(pivot.add(east)));
        assertEquals(source, BuildGeometry.contour(grown, east, -1));
        var volume = new java.util.HashSet<>(grown);
        volume.add(pivot.add(east));
        volume.add(pivot.subtract(east));
        assertEquals(source, BuildGeometry.interior(volume, 1));
        volume.remove(pivot.add(east));
        assertTrue(BuildGeometry.interior(volume, 1).isEmpty());
    }
}
