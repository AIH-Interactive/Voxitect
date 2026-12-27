// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ViewportTest {
    @Test
    void rayMatchesInvertedCameraAndScreenY() {
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(90), 2, .05f, 128);
        Vec3 center = Viewport.direction(projection, 500, 250, 1000, 500);
        assertEquals(-1, center.z, 1e-6);
        Vec3 corner = Viewport.direction(projection, 1000, 0, 1000, 500);
        assertEquals(2, corner.x / -corner.z, 1e-5);
        assertEquals(1, corner.y / -corner.z, 1e-5);
        Vec3 turned = Viewport.direction(projection.rotateY((float) Math.PI / 2), 500, 250, 1000, 500);
        assertEquals(1, turned.x, 1e-5);
    }

    @Test
    void gridIncludesBothEndBlocksAtNegativeCoordinates() {
        var first = BlockVector3.at(-40, 65, -15);
        var last = BlockVector3.at(-42, 64, -18);
        var box = Viewport.bounds(first, last);
        assertEquals(-42, box.minX);
        assertEquals(-39, box.maxX);
        assertEquals(24, box.getXsize() * box.getYsize() * box.getZsize());
        assertEquals(1, Viewport.bounds(first, first).getYsize());
    }
}
