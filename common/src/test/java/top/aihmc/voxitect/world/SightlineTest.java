// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

class SightlineTest {
    private static BlockVector3 p(int z) {
        return BlockVector3.at(-4, 20, z);
    }

    private static final Sightline.View VIEW = new Sightline.View(-3.5, 20.5, -7.5, BlockVector3.at(0, 0, -1));
    private static final List<BlockVector3> OUTLINE = List.of(p(0), p(0).add(2, 0, 0),
            p(0).add(2, 2, 0), p(0).add(0, 2, 0));

    @Test
    void nearestWallOccludesTheSecondOneAndNegativeDepthFacesTheEye() {
        Predicate<BlockVector3> wall = block -> block.getZ() == 0 || block.getZ() == 3;
        var front = new Sightline(VIEW, 1, false).collect(OUTLINE, wall);
        assertEquals(9, front.size());
        assertTrue(front.stream().allMatch(block -> block.getZ() == 0));
        var inward = new Sightline(VIEW, 2, false).collect(OUTLINE, wall);
        assertTrue(inward.containsAll(Set.of(p(0), p(1))));
        assertFalse(inward.contains(p(3)));
        var outward = new Sightline(VIEW, -2, false).collect(OUTLINE, wall);
        assertTrue(outward.containsAll(Set.of(p(-1), p(-2))));
        assertFalse(outward.contains(p(0)));
        assertThrows(IllegalArgumentException.class, () -> new Sightline(VIEW, 0, false));
        assertTrue(new Sightline(VIEW, 1, false).collect(OUTLINE, point -> false).isEmpty());
    }

    @Test
    void projectOntoTheFirstFaceAcrossHolesWithoutFollowingTheRearWall() {
        assertEquals(p(0).add(2, 2, 0), VIEW.project(p(0), new Vec3(2, 2, 8).normalize()));
        assertNull(VIEW.project(p(0), new Vec3(1, 0, 0)));
        assertNull(VIEW.project(p(0), new Vec3(0, 0, -1)));
        var holes = new Sightline(VIEW, 1, false).collect(OUTLINE, block -> block.equals(p(3)));
        assertEquals(Set.of(p(3)), holes);
    }

    @Test
    void horizontalWandBridgesEachGapWithoutIncludingItOrClimbing() {
        var source = Set.of(p(0), p(2), p(4), p(0).add(0, 1, 0));
        assertEquals(Set.of(p(0)), Cells.connected(p(0), 0, 10, true, source::contains).members());
        assertEquals(Set.of(p(0), p(2), p(4)), Cells.connected(p(0), 1, 10, true, source::contains).members());
        assertEquals(source, Cells.connected(p(0), 1, 10, false, source::contains).members());
    }
}
