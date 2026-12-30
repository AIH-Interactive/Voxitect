// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import org.junit.jupiter.api.Test;
import top.aihmc.voxitect.api.tool.SelectionSnapshot.Point;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ToolHandleTest {
    @Test
    void nearestVisibleGripWinsAndDraggingUsesTheInitialBlock() {
        var mouse = new GizmoProjection.Point(20, 42);
        var handles = List.of(new ToolHandle(1, new Point(2, 8, -9), new GizmoProjection.Point(16, 40)),
                new ToolHandle(2, new Point(-2, 4, -7), new GizmoProjection.Point(20, 43)));
        var hit = ToolHandle.nearest(handles, mouse);
        assertEquals(2, hit.index());
        assertEquals(new Point(-2, -1, -7), hit.offset(1, -5));
        assertEquals(new Point(0, 4, -7), hit.offset(0, 2));
        assertNull(ToolHandle.nearest(handles, new GizmoProjection.Point(100, 100)));
    }
}
