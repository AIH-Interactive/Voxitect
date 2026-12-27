// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import top.aihmc.voxitect.protocol.Conflicts;

/** Draw at block coordinates through the same world pass as selection and preview guides. */
final class ConflictGuides {
    private ConflictGuides() {}

    static void draw(Conflicts conflicts) {
        for (var cell : conflicts.points()) {
            if (!FloorSlice.visible(cell.y())) continue;
            var center = new Vec3(cell.x() + 0.5, cell.y() + 0.5, cell.z() + 0.5);
            Gizmos.cuboid(AABB.ofSize(center, 1.026, 1.026, 1.026),
                    GizmoStyle.stroke(0xFFFF334D, 2.25f)).setAlwaysOnTop();
            // Four body diagonals keep the cross visible from above and from the side.
            for (int y = -1; y <= 1; y += 2) {
                for (int z = -1; z <= 1; z += 2) {
                    var delta = new Vec3(0.36, 0.36 * y, 0.36 * z);
                    Gizmos.line(center.subtract(delta), center.add(delta), 0xFFFFBF47, 2.5f).setAlwaysOnTop();
                }
            }
        }
    }
}
