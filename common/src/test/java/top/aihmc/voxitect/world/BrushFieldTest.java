// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BrushFieldTest {
    private final BlockVector3 a = BlockVector3.at(-12, -1, -5);
    private final BlockVector3 b = a.add(8, 0, 0);

    @Test
    void strokeSpacingRetainsBothEndsAndRepeatedSamplesCannotCompoundStrength() {
        assertEquals(List.of(a, a.add(3, 0, 0), a.add(6, 0, 0), b),
                BrushField.stamps(List.of(a, b), 3));
        var field = BrushField.coverage(List.of(a, b, a), 2, 1, 100, false);
        assertEquals(1, field.get(a).weight(), 1e-8);
        assertTrue(field.get(a.add(0, 2, 0)).weight() < 0.3);
        assertFalse(field.containsKey(a.add(0, 1, 2)));
    }

    @Test
    void deterministicNoiseIsSpatialAndVoronoiHasCellBoundaries() {
        var noise = new BrushField(41, 13);
        var duplicate = new BrushField(41, 13);
        int cracks = 0;
        for (int x = -20; x < 20; x++) {
            for (int z = -10; z < 10; z++) {
                var p = BlockVector3.at(x, 72, z);
                assertEquals(noise.noise(p), duplicate.noise(p));
                assertEquals(noise.roll(p), duplicate.roll(p));
                assertTrue(Math.abs(noise.noise(p) - noise.noise(p.add(1, 0, 0))) < 0.5);
                if (noise.edge(p, true) < 0.1) {
                    cracks++;
                }
            }
        }
        assertTrue(cracks > 0 && cracks < 400);
        assertNotEquals(noise.noise(a), new BrushField(42, 13).noise(a));
    }

    @Test
    void gradientRespectsNegativePositionsAndReverseEndpoints() {
        assertEquals(0, BrushField.along(a, a, b));
        assertEquals(1, BrushField.along(b, a, b));
        assertEquals(0.25, BrushField.along(a.add(2, 9, 0), a, b));
        assertEquals(0.75, BrushField.along(a.add(2, 0, 0), b, a));
    }
}
