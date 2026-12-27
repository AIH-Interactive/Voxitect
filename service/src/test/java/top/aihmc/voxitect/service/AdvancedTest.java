// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import org.junit.jupiter.api.Test;
import top.aihmc.voxitect.protocol.Cell;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AdvancedTest {
    @Test
    void expressionFollowsTheClosestStrokeCenterAndRespectsSelectionHoles() {
        var a = new Cell(-3, 64, 3);
        var b = a.offset(2, 0, 0);
        var end = b.offset(0, 1, 0);
        var hole = a.offset(1, 0, 0);
        var selection = Selection.exact(Set.of(a, b, end));
        var centers = Advanced.centers(selection, List.of(a, b), 2);
        assertEquals(selection.members(), centers.keySet());
        assertFalse(centers.containsKey(hole));
        assertEquals(b, centers.get(end));
        assertEquals(a, centers.get(a));
        assertThrows(IllegalArgumentException.class,
                () -> Advanced.centers(selection, List.of(a, a.offset(20, 0, 0)), 31));
    }

    @Test
    void seekingRequiresTheOriginalOrderAndIdentitiesAtEveryPosition() {
        var first = new String("one");
        var second = new String("two");
        var stack = new HistoryStack(new Object[]{first, second}, 2, true);
        stack.verify(new HistoryStack(new Object[]{first, second}, 1, true), 1);
        assertThrows(IllegalStateException.class, () -> stack.verify(stack, 1));
        assertThrows(IllegalStateException.class, () -> stack.verify(
                new HistoryStack(new Object[]{second, first}, 2, true), 2));
        assertThrows(IllegalStateException.class, () -> stack.verify(
                new HistoryStack(new Object[]{new String("one"), second}, 2, true), 2));
        var disk = new HistoryStack(new Object[]{12, 13}, 2, true);
        assertFalse(disk.canReach(0, null));
    }
}
