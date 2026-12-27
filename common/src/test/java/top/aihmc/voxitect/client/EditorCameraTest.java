// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EditorCameraTest {
    private static final Vec3 EYE = new Vec3(-4, 72, 19);
    private static final Vec3 CURSOR = new Vec3(1.5, 64, 21.5);

    @Test
    void zoomKeepsOffCenterHitOnSameRay() {
        var camera = new EditorCamera();
        camera.pose(EYE, 10, 35);
        camera.zoom(CURSOR, 2);
        var close = camera.pose(EYE, 10, 35).eye();
        assertTrue(close.distanceTo(CURSOR) < EYE.distanceTo(CURSOR));
        assertEquals(0, CURSOR.subtract(close).normalize().distanceTo(CURSOR.subtract(EYE).normalize()), 1e-6);
        camera.zoom(CURSOR, -2);
        assertEquals(0, camera.pose(EYE, 10, 35).eye().distanceTo(EYE), 1e-6);
    }

    @Test
    void overheadCentersTargetAndResetTracksTheRealView() {
        var camera = new EditorCamera();
        camera.pose(EYE, 10, 35);
        camera.overhead(CURSOR, 30);
        var top = camera.pose(EYE, 10, 35);
        assertEquals(CURSOR.add(0, 30, 0), top.eye());
        assertEquals(90, top.pitch());
        camera.look(20, 20);
        assertEquals(90, camera.pose(EYE, 10, 35).pitch());
        camera.reset();
        assertEquals(new EditorCamera.Pose(EYE, 10, 35), camera.pose(EYE, 10, 35));
    }
}
