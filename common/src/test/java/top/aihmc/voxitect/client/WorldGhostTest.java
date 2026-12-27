// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import top.aihmc.voxitect.world.Placement;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorldGhostTest {
    @Test
    void everyMirroredRotationMapsCentersToThePasteCellsEvenFarFromSpawn() {
        var origin = BlockVector3.at(-45, -2, 100);
        var source = origin.add(-3, 2, 7);
        var target = BlockVector3.at(29_900_000, 64, -29_000_000);
        for (int i = 0; i < 16; i++) {
            var place = new Placement(target, i % 4, (i & 4) != 0, (i & 8) != 0);
            var delta = source.subtract(origin);
            var center = new Vector3f(delta.getX(), delta.getY(), delta.getZ());
            var transform = WorldGhost.rotation(place);
            transform.transform(center);
            var expected = place.project(source, origin).subtract(target);
            assertEquals(expected.getX(), center.x, 0.0001f);
            assertEquals(expected.getY(), center.y, 0.0001f);
            assertEquals(expected.getZ(), center.z, 0.0001f);
            assertEquals(place.mirrorX() != place.mirrorZ(), transform.determinant() < 0);
        }
    }
}
