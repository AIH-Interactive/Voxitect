// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.api.tool.SelectionSnapshot.Point;

import java.util.List;

record ToolHandle(int index, Point block, GizmoProjection.Point screen) {
    static ToolHandle nearest(List<ToolHandle> handles, GizmoProjection.Point mouse) {
        float distance = 10;
        ToolHandle result = null;
        for (var handle : handles) {
            float delta = handle.screen.minus(mouse).length();
            if (delta < distance) {
                result = handle;
                distance = delta;
            }
        }
        return result;
    }

    Point offset(int axis, int amount) {
        return new Point(block.x() + (axis == 0 ? amount : 0), block.y() + (axis == 1 ? amount : 0),
                block.z() + (axis == 2 ? amount : 0));
    }
}
