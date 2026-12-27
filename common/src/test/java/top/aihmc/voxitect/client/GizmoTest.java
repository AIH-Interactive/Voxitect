// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import top.aihmc.voxitect.world.Box;

import static org.junit.jupiter.api.Assertions.*;

class GizmoTest {
    private static final Box REVERSED = new Box(BlockVector3.at(-1, 1, 5), BlockVector3.at(-5, 0, 3));

    @Test
    void resizeStopsAtOneCellAndRetainsCornerOrder() {
        assertEquals(new Box(BlockVector3.at(-1, 1, 5), BlockVector3.at(-7, 0, 3)),
                Gizmo.resize(REVERSED, Gizmo.Part.LOW_X, -2));
        assertEquals(1, Gizmo.resize(REVERSED, Gizmo.Part.LOW_Y, 200).size().getY());
        assertEquals(1, Gizmo.resize(REVERSED, Gizmo.Part.HIGH_Z, -200).size().getZ());
        var point = new Box(BlockVector3.ZERO, BlockVector3.ZERO);
        assertEquals(3, Gizmo.resize(point, Gizmo.Part.HIGH_X, 2).size().getX());
    }

    @Test
    void overheadHasDistinctAxesAndNonzeroHeightDrag() {
        var camera = new Vec3(0, 20, 0);
        var view = new Matrix4f().perspective((float) Math.toRadians(70), 16f / 9, .1f, 1024)
                .rotateX((float) Math.PI / 2);
        var layout = Gizmo.project(view, camera, 1280, 720, Vec3.ZERO, null, true);
        assertNotNull(layout);
        for (var axis : layout.axes()) {
            var tip = axis.end();
            assertEquals(axis.part(), layout.pick(tip));
            assertEquals(3, axis.motion(axis.offset(3)));
            assertEquals(-1, axis.motion(axis.offset(-1)));
        }
        var ring = layout.ring();
        assertEquals(1, layout.turns(ring.get(6), ring.get(22)));
        assertEquals(-1, layout.turns(ring.get(2), ring.get(50)));
        assertEquals(Gizmo.Part.TURN, layout.pick(ring.get(7)));
        assertNull(layout.pick(layout.center()));
    }

    @Test
    void horizontalDiagonalViewKeepsBothOverlappingDirectionsClickable() {
        var view = new Matrix4f().perspective(1, 1.6f, .1f, 1024).rotateY((float) Math.PI / 4);
        var layout = Gizmo.project(view, new Vec3(-10, 0, 10), 800, 500, Vec3.ZERO, null, false);
        for (var axis : layout.axes()) {
            assertEquals(axis.part(), layout.pick(axis.end()));
        }
    }

    @Test
    void ringAtTheEdgeOfAnArrowRemainsSelectableAfterPixelRounding() {
        var view = new Matrix4f().perspective(1, 1.6f, .1f, 1024).rotateX(0.72f);
        var layout = Gizmo.project(view, new Vec3(0, 10, 12), 800, 500, Vec3.ZERO, null, true);
        var p = layout.ring().get(2);
        assertEquals(Gizmo.Part.TURN, layout.pick(new Gizmo.Point((int) p.x(), (int) p.y() - 1)));
        var selection = Gizmo.project(view, new Vec3(0, 10, 12), 800, 500, Vec3.ZERO, REVERSED, false);
        for (var grip : selection.grips()) {
            assertEquals(grip.part(), selection.pick(grip.point()));
            for (var axis : selection.axes()) {
                assertTrue(grip.point().distance(axis.start(), axis.end()) > 11);
            }
        }
    }

    @Test
    void behindCameraCannotCapturePointer() {
        var view = new Matrix4f().perspective(1f, 1.6f, .1f, 1024);
        assertNull(Gizmo.project(view, Vec3.ZERO, 800, 500, new Vec3(0, 0, 8), null, true));
    }
}
